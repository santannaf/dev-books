// app.js — orchestration + state machine for the dev-books chat UI.
//
// States: idle (empty first-run) -> submitting -> awaiting-first-token -> streaming
//   -> done | insufficientContext | error (502 / error-frame / connection-drop)
//   -> aborted (user pressed Parar).
// Wires the composer, AbortController, aria-busy/aria-live, scroll-if-at-bottom,
// citations rail, server-backed history (load/list via API), and "Nova conversa".

import { el, clear } from './dom.js';
import { renderMarkdown } from './markdown.js';
import { streamChat } from './sse.js';
import { createTypewriter } from './typewriter.js';
import { renderCitations, linkifyMarkers, scrollAndHighlight } from './citations.js';
import * as store from './store.js';

const prefersReducedMotion = () =>
  window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches;

const STATE = Object.freeze({
  IDLE: 'idle',
  SUBMITTING: 'submitting',
  AWAITING: 'awaiting-first-token',
  STREAMING: 'streaming',
  DONE: 'done',
  INSUFFICIENT: 'insufficient',
  ERROR: 'error',
  ABORTED: 'aborted',
});

const dom = {};
let conversationId = null;
let controller = null;
let state = STATE.IDLE;
let lastQuestion = ''; // for "Tentar novamente"
let active = null; // the in-flight assistant turn: {assistant, getRaw}

// ---- bootstrap ----------------------------------------------------------------

function cacheDom() {
  dom.messages = document.getElementById('messages');
  dom.citationsPanel = document.getElementById('citations-panel');
  dom.citationsList = document.getElementById('citations-list');
  dom.composer = document.getElementById('composer');
  dom.question = document.getElementById('question');
  dom.send = document.getElementById('send');
  dom.stop = document.getElementById('stop');
  dom.newChat = document.getElementById('new-chat');
  dom.banner = document.getElementById('banner');
  dom.liveRegion = document.getElementById('live-region');
  dom.composerWarn = document.getElementById('composer-warn');
  dom.empty = document.getElementById('empty-state');
  dom.loadNotice = document.getElementById('load-notice');
  dom.historyToggle = document.getElementById('history-toggle');
  dom.historyOverlay = document.getElementById('history-overlay');
  dom.historyClose = document.getElementById('history-close');
  dom.historyList = document.getElementById('history-list');
}

export function init() {
  cacheDom();
  if (!dom.messages) return; // not on the app page (e.g. tests.html)

  conversationId = resolveConversationId();
  loadHistory(); // server é a fonte de verdade — carrega assíncrono, sem bloquear o boot
  bindEvents();
  setState(state); // initialize aria-busy etc.
  focusComposer();
}

function resolveConversationId() {
  // Ponteiro DURÁVEL da conversa ativa (localStorage): sobrevive ao fechamento da janela/app.
  let id = store.getActiveId();
  if (!id) {
    id = store.newConversationId();
    persistActiveId(id);
  }
  return id;
}

function persistActiveId(id) {
  store.setActiveId(id);
}

// ---- events -------------------------------------------------------------------

function bindEvents() {
  dom.composer.addEventListener('submit', onSubmit);
  dom.question.addEventListener('keydown', onComposerKeydown);
  dom.question.addEventListener('input', () => {
    clearComposerWarning();
    autoGrow();
  });
  dom.stop.addEventListener('click', onStop);
  dom.newChat.addEventListener('click', onNewChat);
  if (dom.historyToggle) dom.historyToggle.addEventListener('click', openHistory);
  if (dom.historyClose) dom.historyClose.addEventListener('click', closeHistory);
  if (dom.historyOverlay) {
    // Clique no backdrop (fora do drawer) fecha.
    dom.historyOverlay.addEventListener('click', (e) => {
      if (e.target === dom.historyOverlay) closeHistory();
    });
  }
  document.addEventListener('keydown', (e) => {
    if (e.key === 'Escape' && isHistoryOpen()) closeHistory();
  });
}

function onComposerKeydown(e) {
  if (e.key === 'Enter' && !e.shiftKey) {
    e.preventDefault();
    dom.composer.requestSubmit();
  }
  // Shift+Enter → newline (default behavior).
}

function autoGrow() {
  const ta = dom.question;
  ta.style.height = 'auto';
  ta.style.height = `${Math.min(ta.scrollHeight, 200)}px`;
}

// ---- submit / stream ----------------------------------------------------------

function onSubmit(e) {
  e.preventDefault();
  if (isBusy()) return;
  const question = dom.question.value.trim();
  if (question === '') {
    showComposerWarning('Digite uma pergunta antes de enviar.');
    return;
  }
  clearComposerWarning();
  lastQuestion = question;
  dom.question.value = '';
  autoGrow();
  send(question, /* isRetry */ false);
}

function send(question, isRetry) {
  hideEmptyState();

  if (!isRetry) {
    appendUserMessage(question, Date.now());
    // Sem persistência local: o servidor grava o turno completo (pergunta + resposta) no `done`.
  }

  const assistant = createAssistantMessage();
  controller = new AbortController();
  let raw = '';
  let citations = [];
  let firstTokenSeen = false;

  // Revelação suave (estilo ChatGPT/Claude): desacopla a chegada em rajadas da rede do
  // render, "digitando" o texto num ritmo estável. Em prefers-reduced-motion, sem animação.
  const typer = createTypewriter({
    reducedMotion: prefersReducedMotion(),
    onRender(text) {
      maybeAutoScroll(() => {
        assistant.body.innerHTML = renderMarkdown(text, { streaming: true });
      });
    },
    onComplete(info) {
      finalizeAssistant(assistant, raw, citations, {
        insufficient: info.insufficientContext,
        truncated: info.truncated,
      });
      setState(info.insufficientContext ? STATE.INSUFFICIENT : STATE.DONE);
    },
  });

  active = { assistant, getRaw: () => raw, typer };
  setState(STATE.AWAITING);

  streamChat({
    question,
    conversationId,
    signal: controller.signal,
    onToken(text) {
      if (!firstTokenSeen) {
        firstTokenSeen = true;
        setState(STATE.STREAMING);
      }
      raw += text;
      typer.push(text); // alimenta o buffer; o typewriter revela no próprio ritmo
    },
    onCitations(list) {
      citations = Array.isArray(list) ? list : [];
    },
    onDone(info) {
      controller = null;
      active = null;
      if (info.conversationId && info.conversationId !== conversationId) {
        conversationId = info.conversationId;
        persistActiveId(conversationId);
      }
      // Termina de revelar o texto que ainda não apareceu e SÓ ENTÃO finaliza (onComplete).
      typer.finish(info);
    },
    onError(message) {
      controller = null;
      active = null;
      typer.cancel();
      handleError(assistant, raw, message);
    },
  });
}

function handleError(assistant, raw, message) {
  // Keep the partial text; finalize what we have, then surface an alert + retry.
  if (raw) {
    assistant.body.innerHTML = renderMarkdown(raw, { streaming: false });
    assistant.setCopy?.(raw); // permite copiar a resposta parcial recebida
  } else {
    assistant.wrapper.remove();
  }
  assistant.setStatusRole('alert');
  setMessageNote(assistant, message, 'error');
  renderCitations(dom.citationsList, [], {});
  setState(STATE.ERROR);
  showRetry();
  focusNode(assistant.note || dom.banner);
}

function onStop() {
  if (controller) {
    controller.abort();
    controller = null;
  }
  // Keep whatever partial text the active assistant turn has; finalize it cleanly.
  if (active) {
    const { assistant, getRaw } = active;
    active.typer?.cancel(); // para a revelação suave; mostramos o parcial recebido como final
    const raw = getRaw();
    const stopTs = Date.now();
    assistant.wrapper.classList.remove('is-streaming');
    assistant.body.setAttribute('aria-busy', 'false');
    removeCaret(assistant.wrapper);
    assistant.setTime?.(stopTs); // hora da resposta (parcial)
    assistant.setCopy?.(raw); // permite copiar o parcial
    // Re-render the partial as final (non-streaming closes any open fence validly).
    assistant.body.innerHTML = renderMarkdown(raw, { streaming: false });
    setMessageNote(assistant, 'Geração interrompida.', 'neutral');
    // Abortado antes do `done`: o servidor NÃO grava o turno (regra: persistir só no done
    // bem-sucedido). O parcial fica visível agora, mas não sobrevive a um reload — aceitável.
    active = null;
  }
  setState(STATE.ABORTED);
  focusComposer();
}

function onNewChat() {
  if (controller) {
    controller.abort();
    controller = null;
  }
  active = null;
  // Não apaga nada no servidor: a conversa anterior fica acessível em "Conversas". Só troca de id.
  conversationId = store.newConversationId();
  persistActiveId(conversationId);
  clearMessages();
  renderCitations(dom.citationsList, [], {});
  hideLoadNotice();
  showEmptyState();
  clearComposerWarning();
  hideRetry();
  closeHistory();
  setState(STATE.IDLE);
  focusComposer();
}

// ---- message DOM --------------------------------------------------------------

// Cabeçalho "papel + hora" acima de cada mensagem (estilo ChatGPT): a hora do envio
// na pergunta e a hora da resposta na bolha do assistente.
function formatTime(ts) {
  const d = Number.isFinite(ts) ? new Date(ts) : new Date();
  try {
    return new Intl.DateTimeFormat('pt-BR', { hour: '2-digit', minute: '2-digit' }).format(d);
  } catch {
    return d.toTimeString().slice(0, 5); // fallback HH:MM
  }
}

function setMessageTime(timeNode, ts) {
  if (!timeNode) return;
  if (!Number.isFinite(ts)) {
    timeNode.textContent = ''; // mensagens antigas sem ts → não mostra hora enganosa
    timeNode.removeAttribute('datetime');
    return;
  }
  timeNode.setAttribute('datetime', new Date(ts).toISOString());
  timeNode.textContent = formatTime(ts);
}

function timeEl(ts) {
  const t = el('time', { class: 'message__time' });
  setMessageTime(t, ts);
  return t;
}

function messageHead(roleLabel, ts) {
  return el('header', { class: 'message__head' }, [
    el('span', { class: 'message__role', text: roleLabel }),
    timeEl(ts),
  ]);
}

// ---- copy answer --------------------------------------------------------------

// Ícones SVG (sem emoji, como o resto da UI). O `is-copied` troca copy → check via CSS.
const ICON_COPY =
  '<svg class="icon-copy" viewBox="0 0 24 24" width="15" height="15" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><rect x="9" y="9" width="11" height="11" rx="2"/><path d="M5 15V5a2 2 0 0 1 2-2h10"/></svg>';
const ICON_CHECK =
  '<svg class="icon-check" viewBox="0 0 24 24" width="15" height="15" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M20 6 9 17l-5-5"/></svg>';
// Falha: forma distinta (triângulo de alerta) — não comunicar erro só pela cor (WCAG 1.4.1).
const ICON_FAIL =
  '<svg class="icon-fail" viewBox="0 0 24 24" width="15" height="15" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M10.3 3.6 1.8 18a2 2 0 0 0 1.7 3h17a2 2 0 0 0 1.7-3L13.7 3.6a2 2 0 0 0-3.4 0z"/><path d="M12 9v4"/><path d="M12 17h.01"/></svg>';

// Fallback p/ quando navigator.clipboard não está disponível (contexto não seguro etc.).
function legacyCopy(text) {
  const prevActive = document.activeElement; // p/ devolver o foco ao botão depois
  try {
    const ta = document.createElement('textarea');
    ta.value = text;
    ta.setAttribute('readonly', '');
    ta.style.cssText = 'position:fixed;top:-9999px;left:-9999px;opacity:0;';
    document.body.append(ta);
    ta.select();
    ta.setSelectionRange(0, text.length);
    const ok = document.execCommand('copy');
    ta.remove();
    return ok;
  } catch {
    return false;
  } finally {
    // ta.select()/remove() jogam o foco no <body>; devolve a quem estava focado (o botão).
    if (prevActive && typeof prevActive.focus === 'function') {
      try { prevActive.focus(); } catch { /* ignore */ }
    }
  }
}

async function copyAnswer(btn, text) {
  if (!text) return;
  let ok = false;
  try {
    if (navigator.clipboard && navigator.clipboard.writeText) {
      await navigator.clipboard.writeText(text);
      ok = true;
    }
  } catch {
    /* permissão/contexto falhou → tenta o fallback abaixo */
  }
  if (!ok) ok = legacyCopy(text);
  btn.classList.toggle('is-copied', ok);
  btn.classList.toggle('is-copy-failed', !ok);
  btn.setAttribute('aria-label', ok ? 'Resposta copiada' : 'Falha ao copiar');
  announce(ok ? 'Resposta copiada.' : 'Não foi possível copiar a resposta.');
  window.clearTimeout(btn._copyTimer);
  btn._copyTimer = window.setTimeout(() => {
    btn.classList.remove('is-copied', 'is-copy-failed');
    btn.setAttribute('aria-label', 'Copiar resposta');
  }, 1600);
}

function appendUserMessage(text, ts = Date.now()) {
  const wrapper = el('article', { class: 'message message--user', 'aria-label': 'Sua pergunta' }, [
    messageHead('Você', ts),
    el('div', { class: 'message__body', text }),
  ]);
  dom.messages.append(wrapper);
  scrollToBottom();
}

function createAssistantMessage() {
  const body = el('div', { class: 'message__body', 'aria-busy': 'true' });
  const time = el('time', { class: 'message__time' }); // preenchido ao finalizar (hora da resposta)
  // Botão de copiar a resposta. Escondido até a resposta existir.
  const copyBtn = el('button', {
    class: 'message__copy',
    type: 'button',
    title: 'Copiar resposta',
    'aria-label': 'Copiar resposta',
    hidden: true,
    html: ICON_COPY + ICON_CHECK + ICON_FAIL,
  });
  // Copia só o TEXTO da resposta como aparece (renderizado, sem marcações de markdown
  // como ** e crases), estilo ChatGPT. innerText preserva quebras de parágrafo e o texto
  // dos blocos de código; lido no clique, sempre reflete a resposta final. Fórmulas
  // saem como TeX fonte ($…$/$$…$$) via answerText.
  copyBtn.addEventListener('click', () => {
    copyAnswer(copyBtn, answerText(body));
  });
  const wrapper = el('article', { class: 'message message--assistant is-streaming' }, [
    el('header', { class: 'message__head' }, [
      el('span', { class: 'message__role', text: 'Resposta' }),
      time,
      copyBtn,
    ]),
    body,
    el('span', { class: 'caret', 'aria-hidden': 'true' }),
  ]);
  dom.messages.append(wrapper);
  scrollToBottom();
  return {
    wrapper,
    body,
    note: null,
    setTime(ts) {
      setMessageTime(time, ts);
    },
    setCopy(text) {
      // `text` (markdown cru) serve só para decidir se há resposta a copiar; o conteúdo
      // copiado é o texto renderizado, lido do body no clique.
      copyBtn.hidden = String(text ?? '').trim() === '';
    },
    setStatusRole(role) {
      // role applied to the note element when created.
      wrapper.dataset.role = role;
    },
  };
}

function finalizeAssistant(assistant, raw, citations, { insufficient, truncated, ts = Date.now(), silent = false }) {
  assistant.wrapper.classList.remove('is-streaming');
  assistant.body.setAttribute('aria-busy', 'false');
  removeCaret(assistant.wrapper);
  assistant.setTime?.(ts); // hora da resposta
  assistant.setCopy?.(raw); // habilita o botão de copiar com a resposta completa

  // Final markdown render (no streaming auto-close needed; stream is complete).
  assistant.body.innerHTML = renderMarkdown(raw, { streaming: false });

  // Markers become interactive only for citations present in the payload.
  const markerSet = new Set(citations.map((c) => c.marker));
  linkifyMarkers(assistant.body, markerSet);

  renderCitations(dom.citationsList, citations, { insufficient });

  if (insufficient) {
    assistant.wrapper.classList.add('message--insufficient');
    setMessageNote(assistant, 'Resposta baseada apenas no que consta no acervo.', 'status');
  } else if (truncated) {
    setMessageNote(assistant, 'Resposta truncada.', 'status');
  }

  // Announce the final answer ONCE (not per token). No restore do histórico (silent), não anuncia
  // cada resposta antiga nem re-grava nada (o servidor já é a fonte de verdade).
  if (!silent) announce(answerText(assistant.body));
}

function setMessageNote(assistant, text, kind) {
  let note = assistant.note;
  if (!note) {
    note = el('p', { class: 'message__note' });
    assistant.wrapper.append(note);
    assistant.note = note;
  }
  note.className = `message__note message__note--${kind === 'error' ? 'error' : kind === 'status' ? 'status' : 'neutral'}`;
  note.textContent = text;
  note.setAttribute('role', kind === 'error' ? 'alert' : 'status');
}

function removeCaret(wrapper) {
  const caret = wrapper.querySelector('.caret');
  if (caret) caret.remove();
}

// Texto legível da resposta (copiar / aria-live). innerText preserva quebras de
// parágrafo, mas o KaTeX embute um ramo MathML clip-hidden (não display:none) e a
// anotação TeX — innerText/textContent leriam cada fórmula 2-3x. Durante a leitura,
// cada fórmula vira seu TeX fonte ($…$/$$…$$); a troca é síncrona e revertida no
// mesmo task, antes de qualquer paint.
function answerText(body) {
  const maths = [...body.querySelectorAll('.katex-display, .katex')].filter(
    (m) => !(m.parentElement && m.parentElement.closest('.katex-display, .katex')),
  );
  const swaps = [];
  for (const m of maths) {
    const ann = m.querySelector('annotation[encoding="application/x-tex"]');
    if (!ann) continue; // ex.: katex-error — o texto visível já é o TeX, uma vez só
    const tex = ann.textContent;
    const stub = document.createTextNode(
      m.classList.contains('katex-display') ? `$$${tex}$$` : `$${tex}$`,
    );
    m.replaceWith(stub);
    swaps.push([stub, m]);
  }
  try {
    return (body.innerText || body.textContent || '').trim();
  } finally {
    for (const [stub, m] of swaps) stub.replaceWith(m);
  }
}

// ---- scroll -------------------------------------------------------------------

function isNearBottom() {
  const m = dom.messages;
  return m.scrollHeight - m.scrollTop - m.clientHeight < 80;
}

function maybeAutoScroll(afterRender) {
  const wasAtBottom = isNearBottom();
  afterRender();
  if (wasAtBottom) scrollToBottom();
}

function scrollToBottom() {
  const behavior = prefersReducedMotion() ? 'auto' : 'smooth';
  try {
    dom.messages.scrollTo({ top: dom.messages.scrollHeight, behavior });
  } catch {
    dom.messages.scrollTop = dom.messages.scrollHeight;
  }
}

// ---- live region / a11y -------------------------------------------------------

function announce(text) {
  if (!dom.liveRegion) return;
  // Reset then set so screen readers re-announce even on identical text.
  dom.liveRegion.textContent = '';
  window.requestAnimationFrame(() => {
    dom.liveRegion.textContent = text;
  });
}

function focusComposer() {
  if (dom.question) dom.question.focus();
}

function focusNode(node) {
  if (!node) return;
  if (!node.hasAttribute('tabindex')) node.setAttribute('tabindex', '-1');
  try {
    node.focus({ preventScroll: false });
  } catch {
    node.focus();
  }
}

// ---- composer warnings / retry / empty ---------------------------------------

function showComposerWarning(message) {
  if (!dom.composerWarn) return;
  dom.composerWarn.textContent = message;
  dom.composerWarn.hidden = false;
  dom.question.setAttribute('aria-invalid', 'true');
  focusComposer();
}

function clearComposerWarning() {
  if (!dom.composerWarn) return;
  dom.composerWarn.textContent = '';
  dom.composerWarn.hidden = true;
  dom.question.removeAttribute('aria-invalid');
}

function showRetry() {
  if (dom.banner) {
    clear(dom.banner);
    dom.banner.append(
      el('span', { text: 'Não foi possível concluir a resposta.' }),
      el('button', {
        type: 'button',
        class: 'banner__action',
        text: 'Tentar novamente',
        onClick: () => {
          hideRetry();
          retryLast();
        },
      }),
    );
    dom.banner.hidden = false;
    dom.banner.setAttribute('role', 'alert');
  }
}

function hideRetry() {
  if (dom.banner) {
    dom.banner.hidden = true;
    clear(dom.banner);
  }
}

function retryLast() {
  if (!lastQuestion) return;
  send(lastQuestion, /* isRetry */ true);
}

function showEmptyState() {
  if (dom.empty) dom.empty.hidden = false;
}

function hideEmptyState() {
  if (dom.empty) dom.empty.hidden = true;
}

// ---- history (server is the source of truth) ----------------------------------

// Remove só os turnos renderizados, preservando o #empty-state (que mora dentro de #messages).
function clearMessages() {
  for (const node of [...dom.messages.querySelectorAll('.message')]) node.remove();
}

function showLoadNotice(text) {
  if (!dom.loadNotice) {
    announce(text);
    return;
  }
  dom.loadNotice.textContent = text;
  dom.loadNotice.hidden = false;
}

function hideLoadNotice() {
  if (dom.loadNotice) {
    dom.loadNotice.hidden = true;
    dom.loadNotice.textContent = '';
  }
}

// Carrega as mensagens da conversa ativa do servidor. Resiliente: rede indisponível ou JSON inválido
// vira um aviso neutro, sem lançar — a UI segue operando a conversa atual.
async function loadHistory() {
  hideLoadNotice();
  const requestedId = conversationId; // pode mudar enquanto o fetch corre (nova conversa / reabrir)
  let conversation = null;
  try {
    conversation = await store.getConversation(requestedId);
  } catch {
    if (conversationId !== requestedId) return; // já trocou de conversa — ignora este resultado
    showLoadNotice('Não foi possível carregar o histórico. Você pode seguir conversando.');
    showEmptyState();
    return;
  }
  // Se o usuário trocou de conversa OU começou um turno enquanto o fetch corria, NÃO sobrescreve a
  // visão — renderConversation faz clearMessages() e apagaria o turno em andamento (init() não
  // bloqueia o composer durante o load).
  if (conversationId !== requestedId || active || isBusy()) return;
  if (!conversation || !conversation.messages.length) {
    showEmptyState();
    return;
  }
  renderConversation(conversation.messages);
}

function renderConversation(messages) {
  hideEmptyState();
  clearMessages();
  let lastCitations = [];
  let lastInsufficient = false;
  for (const msg of messages) {
    if (msg.role === 'user') {
      appendUserMessage(msg.content, msg.ts);
    } else {
      const a = createAssistantMessage();
      finalizeAssistant(a, msg.content, msg.citations || [], {
        insufficient: msg.insufficient,
        truncated: false,
        ts: msg.ts,
        silent: true, // restore: não anuncia cada resposta antiga
      });
      lastCitations = msg.citations || [];
      lastInsufficient = Boolean(msg.insufficient);
    }
  }
  // Show the rail for the latest assistant turn.
  renderCitations(dom.citationsList, lastCitations, { insufficient: lastInsufficient });
  scrollToBottom();
}

// ---- previous conversations (drawer) ------------------------------------------

let historyCursor = null; // keyset: cursor da próxima página de conversas
let historyLoading = false;
let historyEpoch = 0; // incrementado a cada reabertura; descarta resultados de cargas antigas em voo

function isHistoryOpen() {
  return Boolean(dom.historyOverlay) && !dom.historyOverlay.hidden;
}

async function openHistory() {
  if (!dom.historyOverlay) return;
  // Alinha o topo do drawer com a base da topbar — assim não cobre os controles de janela do app
  // desktop (o "X" de fechar, fixo no canto superior direito) nem colide com a topbar.
  const topbar = document.querySelector('.topbar');
  dom.historyOverlay.style.setProperty('--drawer-top', `${topbar ? topbar.offsetHeight : 64}px`);
  dom.historyOverlay.hidden = false;
  historyEpoch += 1; // nova sessão do drawer
  historyLoading = false; // abandona qualquer carga anterior em voo (o epoch guard ignora o resultado)
  historyCursor = null;
  clear(dom.historyList);
  dom.historyList.append(el('p', { class: 'history-empty', text: 'Carregando…' }));
  if (dom.historyClose) dom.historyClose.focus();
  await loadConversationsPage(true);
}

function closeHistory() {
  if (dom.historyOverlay) dom.historyOverlay.hidden = true;
  if (dom.historyToggle) dom.historyToggle.focus();
}

async function loadConversationsPage(reset) {
  if (historyLoading) return;
  const epoch = historyEpoch;
  historyLoading = true;
  let page;
  try {
    page = await store.listConversations({ cursor: historyCursor, limit: 20 });
  } catch {
    if (epoch === historyEpoch) {
      clear(dom.historyList);
      dom.historyList.append(
        el('p', { class: 'history-empty', text: 'Não foi possível carregar as conversas.' }),
      );
      historyLoading = false;
    }
    return; // epoch antigo: o drawer foi reaberto — não toca no estado da sessão atual
  }
  if (epoch !== historyEpoch) return; // reaberto enquanto carregava — descarta este resultado
  removeLoadMore();
  if (reset) clear(dom.historyList);
  if (reset && page.conversations.length === 0) {
    dom.historyList.append(el('p', { class: 'history-empty', text: 'Nenhuma conversa ainda.' }));
  }
  for (const conv of page.conversations) dom.historyList.append(historyItem(conv));
  historyCursor = page.nextCursor;
  if (historyCursor) {
    dom.historyList.append(
      el('button', {
        type: 'button',
        class: 'history-more',
        text: 'Carregar mais',
        onClick: () => loadConversationsPage(false),
      }),
    );
  }
  historyLoading = false;
}

function removeLoadMore() {
  const more = dom.historyList.querySelector('.history-more');
  if (more) more.remove();
}

function historyItem(conv) {
  const isActive = conv.conversationId === conversationId;
  const item = el('button', { type: 'button', class: `history-item${isActive ? ' is-active' : ''}` }, [
    el('span', { class: 'history-item__title', text: conv.title || 'Conversa sem título' }),
    el('span', { class: 'history-item__time', text: formatHistoryTime(conv.updatedAt) }),
  ]);
  if (isActive) item.setAttribute('aria-current', 'true');
  item.addEventListener('click', () => openConversation(conv.conversationId));
  return item;
}

function formatHistoryTime(iso) {
  const t = Date.parse(iso);
  if (!Number.isFinite(t)) return '';
  const d = new Date(t);
  try {
    return new Intl.DateTimeFormat('pt-BR', {
      day: '2-digit',
      month: '2-digit',
      hour: '2-digit',
      minute: '2-digit',
    }).format(d);
  } catch {
    return d.toISOString().slice(0, 16).replace('T', ' ');
  }
}

// Reabre uma conversa anterior: carrega as mensagens do servidor (fonte de verdade).
async function openConversation(id) {
  if (id === conversationId) {
    closeHistory();
    return;
  }
  if (controller) {
    controller.abort();
    controller = null;
  }
  active = null;
  conversationId = id;
  persistActiveId(id);
  clearMessages();
  renderCitations(dom.citationsList, [], {});
  hideRetry();
  clearComposerWarning();
  closeHistory();
  setState(STATE.IDLE);
  await loadHistory();
}

// ---- state machine ------------------------------------------------------------

function isBusy() {
  return state === STATE.SUBMITTING || state === STATE.AWAITING || state === STATE.STREAMING;
}

function setState(next) {
  state = next;
  const busy = isBusy();
  // Composer is disabled while streaming; Parar shown only while busy.
  dom.question.disabled = busy;
  dom.send.disabled = busy;
  dom.stop.hidden = !busy;
  dom.newChat.disabled = false; // Nova conversa always available (aborts if busy)
  dom.messages.setAttribute('aria-busy', String(busy));

  if (!busy) {
    // Terminal/idle: return focus to composer except on error (focus is on banner).
    if (next !== STATE.ERROR) focusComposer();
  }
}

// ---- go -----------------------------------------------------------------------

if (document.readyState === 'loading') {
  document.addEventListener('DOMContentLoaded', init);
} else {
  init();
}
