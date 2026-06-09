// sse.js — SSE consumed over fetch + ReadableStream reader (not EventSource,
// because we must POST a JSON body). Robust against arbitrary chunk boundaries
// and multibyte UTF-8 splits.
//
// Protocol (each frame: "event: <name>", "data: <json>", blank line):
//   event: token     data: {"text":"<delta>"}
//   event: citations data: {"citations":[...]}
//   event: done      data: {"conversationId":"<id>","insufficientContext":false}
//   event: error     data: {"message":"<safe message>"}
// Comment/heartbeat lines start with ':' and are ignored.

/**
 * Pure SSE frame parser. Feed it decoded text chunks; it buffers across calls,
 * splits on the blank-line frame boundary, keeps any trailing partial frame, and
 * yields {event, data} objects. Multibyte UTF-8 reassembly is the decoder's job
 * (TextDecoder stream mode) — this class only deals in already-decoded strings.
 */
export class SseFrameParser {
  constructor() {
    this.buffer = '';
  }

  /**
   * Feed a decoded chunk; return an array of parsed frames found so far.
   * A frame ends at a blank line. The trailing incomplete frame stays buffered.
   * @param {string} chunk
   * @returns {Array<{event: string, data: string}>}
   */
  push(chunk) {
    this.buffer += chunk;
    // Normalize CRLF so boundary detection is uniform.
    this.buffer = this.buffer.replace(/\r\n/g, '\n');

    const frames = [];
    let boundary;
    // Frames are separated by a blank line: "\n\n".
    while ((boundary = this.buffer.indexOf('\n\n')) !== -1) {
      const raw = this.buffer.slice(0, boundary);
      this.buffer = this.buffer.slice(boundary + 2);
      const frame = this.#parseFrame(raw);
      if (frame) frames.push(frame);
    }
    return frames;
  }

  /**
   * Parse one frame's raw text (lines between blank-line boundaries).
   * Supports multiple `data:` lines (joined with \n) and ignores `:` comments.
   * @param {string} raw
   * @returns {{event: string, data: string}|null}
   */
  #parseFrame(raw) {
    let event = 'message';
    const dataLines = [];
    for (const line of raw.split('\n')) {
      if (line === '' || line.startsWith(':')) continue; // blank or heartbeat/comment
      const colon = line.indexOf(':');
      const field = colon === -1 ? line : line.slice(0, colon);
      // Per spec, a single leading space after the colon is stripped.
      let value = colon === -1 ? '' : line.slice(colon + 1);
      if (value.startsWith(' ')) value = value.slice(1);
      if (field === 'event') event = value;
      else if (field === 'data') dataLines.push(value);
      // id/retry are ignored (we do not resume).
    }
    if (dataLines.length === 0) return null; // comment-only frame
    return { event, data: dataLines.join('\n') };
  }
}

function parseJson(data) {
  try {
    return JSON.parse(data);
  } catch {
    return null;
  }
}

/**
 * Open POST /chat/stream and drive callbacks as frames arrive.
 *
 * @param {Object} params
 * @param {string} params.question
 * @param {string} [params.conversationId]
 * @param {AbortSignal} [params.signal]
 * @param {(text: string) => void} [params.onToken]
 * @param {(citations: Array) => void} [params.onCitations]
 * @param {(info: {conversationId?: string, insufficientContext?: boolean, truncated?: boolean}) => void} [params.onDone]
 * @param {(message: string) => void} [params.onError]
 * @param {string} [params.url]
 * @returns {Promise<void>}
 */
export async function streamChat({
  question,
  conversationId,
  signal,
  onToken = () => {},
  onCitations = () => {},
  onDone = () => {},
  onError = () => {},
  url = '/chat/stream',
}) {
  let response;
  try {
    const body = conversationId ? { question, conversationId } : { question };
    response = await fetch(url, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Accept: 'text/event-stream' },
      body: JSON.stringify(body),
      signal,
    });
  } catch (err) {
    if (err && err.name === 'AbortError') return; // user-initiated, silent
    onError('Falha de conexão. Verifique sua rede e tente novamente.');
    return;
  }

  // Non-2xx before the stream begins (e.g. 400 blank, 502 provider down).
  if (!response.ok || !response.body) {
    const message = await safeErrorMessage(response);
    onError(message);
    return;
  }

  const reader = response.body.getReader();
  const decoder = new TextDecoder('utf-8', { fatal: false });
  const parser = new SseFrameParser();
  let terminated = false;

  const dispatch = (frame) => {
    if (terminated) return;
    switch (frame.event) {
      case 'token': {
        const payload = parseJson(frame.data);
        if (payload && typeof payload.text === 'string') onToken(payload.text);
        break;
      }
      case 'citations': {
        const payload = parseJson(frame.data);
        onCitations(Array.isArray(payload?.citations) ? payload.citations : []);
        break;
      }
      case 'done': {
        const payload = parseJson(frame.data) || {};
        terminated = true;
        onDone({
          conversationId: payload.conversationId,
          insufficientContext: Boolean(payload.insufficientContext),
          truncated: Boolean(payload.truncated),
        });
        break;
      }
      case 'error': {
        const payload = parseJson(frame.data) || {};
        terminated = true;
        onError(payload.message || 'O serviço está indisponível no momento.');
        break;
      }
      default:
        break; // unknown event names are ignored
    }
  };

  try {
    for (;;) {
      const { value, done } = await reader.read();
      if (done) {
        // Flush any buffered multibyte tail (stream:false drains the decoder).
        const tail = decoder.decode();
        if (tail) for (const frame of parser.push(tail)) dispatch(frame);
        break;
      }
      // stream:true keeps a half-read multibyte char in the decoder until complete.
      const text = decoder.decode(value, { stream: true });
      for (const frame of parser.push(text)) {
        dispatch(frame);
        if (terminated) return; // stop reading once a terminal frame arrived
      }
    }
  } catch (err) {
    if (err && err.name === 'AbortError') return; // user-initiated, silent
    if (!terminated) onError('A conexão foi interrompida durante a resposta.');
    return;
  }

  // Stream ended without a done/error frame → connection dropped mid-answer.
  if (!terminated) onError('A conexão foi interrompida durante a resposta.');
}

async function safeErrorMessage(response) {
  // The server returns {"error":"..."} for 400/502. Surface a friendly PT-BR
  // message keyed on status; never leak provider details or secrets.
  try {
    const text = await response.text();
    const body = parseJson(text);
    // We deliberately do NOT echo arbitrary server text to avoid leaking internals.
    if (response.status === 400) {
      return (body && body.error) || 'Pergunta inválida.';
    }
  } catch {
    /* ignore */
  }
  if (response.status === 502) {
    return 'O serviço de respostas está indisponível no momento. Tente novamente.';
  }
  if (response.status === 400) {
    return 'Pergunta inválida.';
  }
  return `Não foi possível iniciar a resposta (erro ${response.status}).`;
}
