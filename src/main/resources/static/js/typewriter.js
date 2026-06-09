// typewriter.js — revelação suave do texto em streaming (estilo ChatGPT/Claude).
//
// A rede entrega os deltas em rajadas (às vezes vários tokens de uma vez). Para dar a
// sensação de "digitando", separamos o que JÁ CHEGOU (`target`) do que está VISÍVEL
// (`shown`): um laço em requestAnimationFrame avança o visível em direção ao alvo num
// ritmo estável — mais rápido quando está muito atrás, suave quando está perto.
//
// Ajuste a sensação por estes dois números:
//   MIN_CHARS_PER_FRAME — piso de velocidade (chars/frame, ~60fps → ×60 = chars/s)
//   CATCHUP_DIVISOR     — quanto maior, mais lento/suave o "alcançar" das rajadas

const MIN_CHARS_PER_FRAME = 2;
const CATCHUP_DIVISOR = 8;

/**
 * @param {Object} opts
 * @param {(text: string) => void} opts.onRender  recebe o prefixo visível a cada frame
 * @param {(info: any) => void} opts.onComplete   chamado quando o texto é totalmente revelado após finish()
 * @param {boolean} [opts.reducedMotion]          true → sem animação (revela na hora)
 */
export function createTypewriter({ onRender, onComplete, reducedMotion = false }) {
  let target = '';
  let shown = 0;
  let rafId = null;
  let finishing = false;
  let finishInfo = null;

  function render() {
    onRender(target.slice(0, shown));
  }

  function tick() {
    rafId = null;
    if (shown < target.length) {
      const backlog = target.length - shown;
      let next = shown + Math.max(MIN_CHARS_PER_FRAME, Math.ceil(backlog / CATCHUP_DIVISOR));
      next = Math.min(target.length, next);
      // Não corta no meio de um par surrogate (emoji) — evita um caractere quebrado por 1 frame.
      if (next < target.length) {
        const code = target.charCodeAt(next - 1);
        if (code >= 0xd800 && code <= 0xdbff) next -= 1;
      }
      shown = next;
      render();
    }
    if (shown < target.length) {
      schedule();
    } else if (finishing) {
      onComplete(finishInfo);
    }
  }

  function schedule() {
    if (rafId == null) rafId = requestAnimationFrame(tick);
  }

  return {
    /** Texto novo que chegou da rede. */
    push(text) {
      if (!text) return;
      target += text;
      if (reducedMotion) {
        shown = target.length;
        render();
        return;
      }
      schedule();
    },
    /** Stream acabou: termina de revelar o que falta e então chama onComplete(info). */
    finish(info) {
      finishing = true;
      finishInfo = info;
      if (reducedMotion || shown >= target.length) {
        shown = target.length;
        render();
        onComplete(info);
        return;
      }
      schedule();
    },
    /** Para o laço sem finalizar (abort/erro). */
    cancel() {
      if (rafId != null) cancelAnimationFrame(rafId);
      rafId = null;
      finishing = false;
    },
  };
}
