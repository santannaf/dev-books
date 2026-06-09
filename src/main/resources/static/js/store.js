// store.js — server-backed conversation history (persist-chat-conversations).
//
// O SERVIDOR é a fonte de verdade: cada turno é persistido pelos endpoints de chat (/chat e o `done`
// do /chat/stream) e relido via `GET /conversations` (lista, keyset) e `GET /conversations/{id}`
// (mensagens). Este módulo é um cliente fino dessa API + um ponteiro DURÁVEL para a conversa ativa
// (localStorage), que sobrevive ao fechamento da janela/app — diferente do antigo `sessionStorage`,
// que era a fonte de verdade e se perdia ao fechar. As leituras lançam em rede/HTTP inválido; quem
// chama trata (a UI degrada com um aviso neutro).

const ACTIVE_KEY = 'devbooks.chat.active';

/**
 * Mint a fresh conversation id. crypto.randomUUID with a defensive fallback.
 * O servidor faz upsert por este id (UUID); um id não-UUID é substituído server-side e reecoado.
 * @returns {string}
 */
export function newConversationId() {
  try {
    if (window.crypto && typeof window.crypto.randomUUID === 'function') {
      return window.crypto.randomUUID();
    }
  } catch {
    /* fall through */
  }
  // Fallback: timestamp + random (o servidor troca por um UUID e devolve no eco).
  return `c-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 10)}`;
}

// ---- ponteiro durável da conversa ativa (localStorage) -------------------------

/** @returns {string|null} o id da conversa ativa persistido, ou null. */
export function getActiveId() {
  try {
    return window.localStorage.getItem(ACTIVE_KEY);
  } catch {
    return null; // storage sandboxed/desabilitado
  }
}

/** @param {string} id */
export function setActiveId(id) {
  try {
    window.localStorage.setItem(ACTIVE_KEY, id);
  } catch {
    /* ignore */
  }
}

export function clearActiveId() {
  try {
    window.localStorage.removeItem(ACTIVE_KEY);
  } catch {
    /* ignore */
  }
}

// ---- cliente da API ------------------------------------------------------------

/**
 * Lista conversas (mais recentes primeiro) por paginação keyset.
 * @param {{cursor?: string|null, limit?: number, signal?: AbortSignal}} [opts]
 * @returns {Promise<{conversations: Array<{conversationId:string, title:string, updatedAt:string}>, nextCursor: string|null}>}
 */
export async function listConversations({ cursor, limit, signal } = {}) {
  const params = new URLSearchParams();
  if (cursor) params.set('cursor', cursor);
  if (limit) params.set('limit', String(limit));
  const qs = params.toString();
  const res = await fetch('/conversations' + (qs ? `?${qs}` : ''), {
    headers: { Accept: 'application/json' },
    signal,
  });
  if (!res.ok) throw new Error(`GET /conversations failed: ${res.status}`);
  const data = await res.json();
  return {
    conversations: Array.isArray(data?.conversations) ? data.conversations : [],
    nextCursor: data?.nextCursor ?? null,
  };
}

/**
 * Carrega uma conversa e suas mensagens (ordem cronológica), normalizadas para o render.
 * 404 → null (conversa ainda não existe no servidor); rede/HTTP inválido → lança.
 * @param {string} id
 * @param {{signal?: AbortSignal}} [opts]
 * @returns {Promise<{conversationId:string, title:string, messages:Array}|null>}
 */
export async function getConversation(id, { signal } = {}) {
  if (!id) return null;
  const res = await fetch('/conversations/' + encodeURIComponent(id), {
    headers: { Accept: 'application/json' },
    signal,
  });
  if (res.status === 404) return null; // conversa nova (ainda sem turnos gravados)
  if (!res.ok) throw new Error(`GET /conversations/{id} failed: ${res.status}`);
  const data = await res.json();
  if (!data) return null;
  const messages = Array.isArray(data.messages) ? data.messages.map(normalizeMessage) : [];
  return { conversationId: data.conversationId || id, title: data.title || '', messages };
}

/**
 * Normaliza uma mensagem do servidor para o shape que o render usa
 * ({role, content, citations, insufficient, ts:epoch-ms}).
 */
function normalizeMessage(m) {
  return {
    role: m && m.role === 'assistant' ? 'assistant' : 'user',
    content: String(m && m.content != null ? m.content : ''),
    citations: Array.isArray(m && m.citations) ? m.citations : [],
    insufficient: Boolean(m && m.insufficientContext),
    ts: toEpochMs(m && m.createdAt),
  };
}

/** ISO-8601 → epoch ms; ausente/ inválido → agora (não quebra a hora exibida). */
function toEpochMs(iso) {
  if (!iso) return Date.now();
  const t = Date.parse(iso);
  return Number.isFinite(t) ? t : Date.now();
}

export const __test = { ACTIVE_KEY, normalizeMessage, toEpochMs };
