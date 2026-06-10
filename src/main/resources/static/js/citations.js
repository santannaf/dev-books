// citations.js — sources rail + two-way [n] <-> card linking.
//
// Panel: one card per citation in payload order, id="citation-<marker>", showing
// book, page ("sem página" when null), relevance in PT-BR with a decimal comma.
// Linkify: AFTER the final markdown render, [n] markers that exist in the payload
// become focusable <button>s ("Fonte n"); unknown markers stay inert; never inside
// <pre>/<code> nor KaTeX output. Clicking a chip focuses+highlights its card and
// vice-versa.

import { el, clear } from './dom.js';

const prefersReducedMotion = () =>
  window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches;

/**
 * Format a relevance score in PT-BR: two decimals, comma separator. null → ''.
 * @param {number|null|undefined} score
 * @returns {string}
 */
export function formatScore(score) {
  if (score == null || Number.isNaN(Number(score))) return '';
  return Number(score).toFixed(2).replace('.', ',');
}

/**
 * Render the citations panel. Empty/insufficient → honest empty notice.
 * @param {HTMLElement} listEl  the #citations-list container
 * @param {Array<{marker:number, book:string, page:number|null, score:number}>} citations
 * @param {{insufficient?: boolean}} [opts]
 */
export function renderCitations(listEl, citations, opts = {}) {
  clear(listEl);
  if (opts.insufficient || !citations || citations.length === 0) {
    listEl.append(
      el('p', { class: 'citations-empty', text: 'Sem fontes para esta resposta.' }),
    );
    return;
  }

  for (const c of citations) {
    const marker = c.marker;
    const pageText = c.page == null ? 'sem página' : `página ${c.page}`;
    const score = formatScore(c.score);

    const card = el('article', { class: 'citation-card', id: `citation-${marker}`, tabindex: '-1' }, [
      el('header', { class: 'citation-card__head' }, [
        el('span', { class: 'citation-card__marker', text: `[${marker}]` }),
        el('h3', { class: 'citation-card__book', text: c.book || 'Fonte desconhecida' }),
      ]),
      el('p', { class: 'citation-card__meta' }, [
        el('span', { class: 'citation-card__page', text: pageText }),
        score ? el('span', { class: 'citation-card__score', text: `relevância ${score}` }) : null,
      ]),
    ]);

    // Clicking a card jumps to the first matching marker chip in the answer.
    card.addEventListener('click', () => {
      const chip = document.querySelector(`[data-marker="${marker}"]`);
      if (chip) {
        scrollAndHighlight(chip);
        chip.focus();
      }
    });

    listEl.append(card);
  }
}

/**
 * Linkify [n] markers in a rendered message element. Only markers in `markerSet`
 * become <button>; others stay literal text. Never descends into <pre>/<code>.
 * @param {HTMLElement} root  the rendered .message__body
 * @param {Set<number>} markerSet  markers present in the citations payload
 */
export function linkifyMarkers(root, markerSet) {
  if (!markerSet || markerSet.size === 0) return;
  const markerRe = /\[(\d+)\]/g;

  // Collect candidate text nodes first (mutating during a tree walk is unsafe).
  const walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT, {
    acceptNode(node) {
      if (!node.nodeValue || !/\[\d+\]/.test(node.nodeValue)) return NodeFilter.FILTER_REJECT;
      // Skip anything inside code / preformatted regions, and inside KaTeX output
      // (math like "[0,1]" or its MathML/TeX annotation must never become a chip).
      // 'katex-error' is the hard-ParseError wrapper, which has NO .katex ancestor.
      let p = node.parentElement;
      while (p && p !== root) {
        const tag = p.tagName;
        if (tag === 'PRE' || tag === 'CODE' || tag === 'A') return NodeFilter.FILTER_REJECT;
        if (p.classList.contains('katex') || p.classList.contains('katex-error')) {
          return NodeFilter.FILTER_REJECT;
        }
        p = p.parentElement;
      }
      return NodeFilter.FILTER_ACCEPT;
    },
  });

  const targets = [];
  let n;
  while ((n = walker.nextNode())) targets.push(n);

  for (const textNode of targets) {
    const text = textNode.nodeValue;
    markerRe.lastIndex = 0;
    let lastIndex = 0;
    let match;
    const frag = document.createDocumentFragment();
    let replaced = false;

    while ((match = markerRe.exec(text))) {
      const marker = Number(match[1]);
      if (!markerSet.has(marker)) continue; // hallucinated/unknown → leave literal
      replaced = true;
      if (match.index > lastIndex) {
        frag.append(document.createTextNode(text.slice(lastIndex, match.index)));
      }
      frag.append(makeChip(marker));
      lastIndex = match.index + match[0].length;
    }

    if (!replaced) continue;
    if (lastIndex < text.length) frag.append(document.createTextNode(text.slice(lastIndex)));
    textNode.parentNode.replaceChild(frag, textNode);
  }
}

function makeChip(marker) {
  const chip = el('button', {
    type: 'button',
    class: 'cite-chip',
    'data-marker': String(marker),
    'aria-label': `Fonte ${marker}`,
    title: `Ir para a fonte ${marker}`,
    text: `[${marker}]`,
  });
  chip.addEventListener('click', () => {
    const card = document.getElementById(`citation-${marker}`);
    if (card) {
      scrollAndHighlight(card);
      card.focus();
    }
  });
  return chip;
}

/**
 * Scroll a target into view and pulse a highlight. Motion gated by prefers-reduced-motion.
 * @param {HTMLElement} target
 */
export function scrollAndHighlight(target) {
  const behavior = prefersReducedMotion() ? 'auto' : 'smooth';
  try {
    target.scrollIntoView({ behavior, block: 'center', inline: 'nearest' });
  } catch {
    target.scrollIntoView();
  }
  // Restart the CSS pulse animation.
  target.classList.remove('is-flared');
  // Force reflow so re-adding the class re-triggers the animation.
  void target.offsetWidth;
  target.classList.add('is-flared');
  const clearFlare = () => target.classList.remove('is-flared');
  target.addEventListener('animationend', clearFlare, { once: true });
  // Reduced-motion: no animation fires, so clear shortly.
  if (prefersReducedMotion()) {
    window.setTimeout(clearFlare, 1200);
  }
}
