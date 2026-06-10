// markdown.js — safe, library-free Markdown subset (+ KaTeX math).
//
// Security model (D6): XSS impossible by construction.
//   1. Extract fenced (```) and inline (`code`) spans to opaque placeholders
//      BEFORE any escaping or formatting, so their bytes never feed the formatter.
//   1b. Extract math ($$…$$, \[…\], \(…\), $…$) the same way; the TeX is rendered
//      by KaTeX (renderToString escapes everything; trust:false keeps \href etc.
//      disabled) or, without KaTeX, falls back to the escaped literal text.
//   2. escapeHtml() the entire remaining string FIRST.
//   3. Apply an ALLOWLISTED set of inline/block rules on the already-escaped text.
//   4. Validate [text](url) links to http(s)/mailto/relative only; rel="noopener noreferrer".
//   5. Restore code/math placeholders verbatim (always escaped/KaTeX-generated).
//
// During streaming a dangling unclosed fence is auto-closed so partial markdown
// renders as a valid <pre data-streaming>; unclosed math stays literal until its
// closing delimiter arrives. Markers like [n] are left literal here;
// linkification happens in citations.js after the final render.

import { escapeHtml } from './dom.js';

// Placeholders use U+E000/U+E001 (Private Use Area) delimiters: they cannot appear
// in normal model text, survive escapeHtml unchanged (not among & < > " '), and are
// untouched by every block/inline rule below. Built via fromCharCode so the source
// contains no literal control characters.
const PH_OPEN = String.fromCharCode(0xe000);
const PH_CLOSE = String.fromCharCode(0xe001);
const placeholderRe = new RegExp(PH_OPEN + '(\\d+)' + PH_CLOSE, 'g');
const soloPlaceholderRe = new RegExp('^' + PH_OPEN + '(\\d+)' + PH_CLOSE + '$');

function makePlaceholder(index) {
  return `${PH_OPEN}${index}${PH_CLOSE}`;
}

// A line holding nothing but a BLOCK-LEVEL placeholder (fenced code, display math)
// bypasses paragraph flow. Inline snippets (inline code/math) alone on a line stay
// inside the surrounding paragraph instead of splitting it into separate <p>s.
function isSoloBlockPlaceholder(line, blockIdx) {
  const m = soloPlaceholderRe.exec(line.trim());
  return m != null && blockIdx.has(Number(m[1]));
}

/**
 * Validate a link URL against the allowlist.
 * Allowed: http(s), mailto, and relative (no scheme, or fragment/query/path).
 * Everything else (javascript:, data:, vbscript:, file:, unknown schemes) -> null.
 * @param {string} raw  unescaped url text
 * @returns {string|null} a safe url, or null to drop the link
 */
export function sanitizeUrl(raw) {
  const url = String(raw).trim();
  if (url === '') return null;
  // A scheme is a letter then letters/digits/+/-/. up to ':' before any /, ?, #.
  const schemeMatch = /^([a-zA-Z][a-zA-Z0-9+.-]*):/.exec(url);
  if (schemeMatch) {
    const scheme = schemeMatch[1].toLowerCase();
    if (scheme !== 'http' && scheme !== 'https' && scheme !== 'mailto') return null;
    return url;
  }
  // No scheme -> relative, fragment, query, or protocol-relative.
  // Drop protocol-relative ("//host") which can switch origins; keep "/", "./", "#", "?".
  if (url.startsWith('//')) return null;
  return url;
}

// escapeHtml turns & into &amp;; for a url we re-decode that one entity so the link
// still points where the author intended before we re-escape it for the attribute.
function decodeAmp(s) {
  return s.replace(/&amp;/g, '&');
}

/**
 * Render inline-level allowlist rules on an ALREADY-ESCAPED string.
 * Order matters: links first (so their text can also be emphasized), then strong,
 * then emphasis. Code is already extracted to placeholders.
 * @param {string} escaped
 * @returns {string}
 */
function renderInline(escaped) {
  let out = escaped;

  // Links: [text](url). Brackets/parens are still literal here (escapeHtml leaves them).
  // The url is the RAW (escaped) match; decode &amp;, sanitize, then re-escape for attr.
  out = out.replace(/\[([^\]\n]+)\]\(([^)\s]+)\)/g, (whole, text, url) => {
    const safe = sanitizeUrl(decodeAmp(url));
    if (safe == null) return whole; // leave the literal text untouched
    const href = escapeHtml(safe);
    return `<a href="${href}" rel="noopener noreferrer" target="_blank">${text}</a>`;
  });

  // Bold: **text** or __text__ (non-greedy, no newlines).
  out = out.replace(/\*\*([^\n]+?)\*\*/g, '<strong>$1</strong>');
  out = out.replace(/__([^\n]+?)__/g, '<strong>$1</strong>');

  // Italic: *text* or _text_ (single delimiter, no newlines, not part of ** or __).
  out = out.replace(/(^|[^*])\*(?!\s)([^*\n]+?)\*(?!\*)/g, '$1<em>$2</em>');
  out = out.replace(/(^|[^_])_(?!\s)([^_\n]+?)_(?!_)/g, '$1<em>$2</em>');

  return out;
}

// GFM pipe-table delimiter row: cells of dashes with optional ':' alignment markers,
// e.g. "|---|---|" or "| :--- | ---: | :---: |". Pipes survive escapeHtml unchanged.
function isTableDelimiter(line) {
  const t = line.trim();
  if (!t.includes('-') || !t.includes('|')) return false;
  return /^\|?\s*:?-+:?\s*(\|\s*:?-+:?\s*)*\|?$/.test(t);
}

// Split a pipe-table row into trimmed cells. Honors escaped pipes (\|) as literals and
// strips one optional leading/trailing pipe (GFM allows bordered and unbordered rows).
// Pipes inside inline code never reach here — code was placeheld before block parsing.
function splitTableRow(row) {
  const sentinel = String.fromCharCode(0x0); // transient; never present in real text
  const inner = row.trim().replace(/^\|/, '').replace(/\|$/, '').replace(/\\\|/g, sentinel);
  return inner.split('|').map((cell) => cell.replace(new RegExp(sentinel, 'g'), '|').trim());
}

// Map a delimiter cell ("---", ":--", "--:", ":-:") to a CSS text-align value (or '').
function cellAlign(spec) {
  const s = spec.trim();
  const left = s.startsWith(':');
  const right = s.endsWith(':');
  if (left && right) return 'center';
  if (right) return 'right';
  if (left) return 'left';
  return '';
}

/**
 * Block-level renderer over escaped lines (code/math already placeheld).
 * Supports: #..### headings, - / * / 1. lists, > blockquote, GFM pipe tables,
 * paragraphs, <br>.
 * @param {string} escaped
 * @param {Set<number>} blockIdx indices of block-level placeholders
 * @returns {string}
 */
function renderBlocks(escaped, blockIdx) {
  const lines = escaped.split('\n');
  const html = [];
  const para = [];
  let i = 0;

  const flushParagraph = () => {
    if (para.length === 0) return;
    html.push(`<p>${renderInline(para.join('<br>'))}</p>`);
    para.length = 0;
  };

  while (i < lines.length) {
    const line = lines[i];

    // A line that is solely a block-level placeholder: emit standalone.
    if (isSoloBlockPlaceholder(line, blockIdx)) {
      flushParagraph();
      html.push(line.trim());
      i++;
      continue;
    }

    // Blank line -> paragraph break.
    if (line.trim() === '') {
      flushParagraph();
      i++;
      continue;
    }

    // GFM pipe table: a header row whose NEXT line is a delimiter (|---|---|), then
    // zero+ body rows (until a blank/non-pipe line). The delimiter requirement keeps
    // prose with a stray "|" from being mistaken for a table.
    if (line.includes('|') && i + 1 < lines.length && isTableDelimiter(lines[i + 1])) {
      flushParagraph();
      const headers = splitTableRow(line);
      const aligns = splitTableRow(lines[i + 1]).map(cellAlign);
      i += 2;
      const bodyRows = [];
      while (
        i < lines.length &&
        lines[i].trim() !== '' &&
        lines[i].includes('|') &&
        !isSoloBlockPlaceholder(lines[i], blockIdx)
      ) {
        bodyRows.push(splitTableRow(lines[i]));
        i++;
      }
      const cols = headers.length;
      const alignAttr = (c) => (aligns[c] ? ` style="text-align:${aligns[c]}"` : '');
      const thead = `<thead><tr>${headers
        .map((h, c) => `<th${alignAttr(c)}>${renderInline(h)}</th>`)
        .join('')}</tr></thead>`;
      const tbody = bodyRows.length
        ? `<tbody>${bodyRows
            .map(
              (row) =>
                `<tr>${Array.from(
                  { length: cols },
                  (_unused, c) => `<td${alignAttr(c)}>${renderInline(row[c] ?? '')}</td>`,
                ).join('')}</tr>`,
            )
            .join('')}</tbody>`
        : '';
      html.push(`<table>${thead}${tbody}</table>`);
      continue;
    }

    // Heading: # .. ###
    const heading = /^(#{1,3})\s+(.*)$/.exec(line);
    if (heading) {
      flushParagraph();
      const level = heading[1].length;
      html.push(`<h${level}>${renderInline(heading[2].trim())}</h${level}>`);
      i++;
      continue;
    }

    // Blockquote: one or more consecutive "> " lines (> is escaped to &gt; first).
    if (/^&gt;\s?/.test(line)) {
      flushParagraph();
      const quote = [];
      while (i < lines.length && /^&gt;\s?/.test(lines[i])) {
        quote.push(lines[i].replace(/^&gt;\s?/, ''));
        i++;
      }
      html.push(`<blockquote>${renderInline(quote.join('<br>'))}</blockquote>`);
      continue;
    }

    // Unordered list: - / * bullets.
    if (/^\s*[-*]\s+/.test(line)) {
      flushParagraph();
      const items = [];
      while (i < lines.length && /^\s*[-*]\s+/.test(lines[i])) {
        items.push(lines[i].replace(/^\s*[-*]\s+/, ''));
        i++;
      }
      html.push(`<ul>${items.map((it) => `<li>${renderInline(it)}</li>`).join('')}</ul>`);
      continue;
    }

    // Ordered list: 1. 2. ...
    if (/^\s*\d+\.\s+/.test(line)) {
      flushParagraph();
      const items = [];
      while (i < lines.length && /^\s*\d+\.\s+/.test(lines[i])) {
        items.push(lines[i].replace(/^\s*\d+\.\s+/, ''));
        i++;
      }
      html.push(`<ol>${items.map((it) => `<li>${renderInline(it)}</li>`).join('')}</ol>`);
      continue;
    }

    // Default: accumulate into the current paragraph.
    para.push(line);
    i++;
  }
  flushParagraph();
  return html.join('\n');
}

/**
 * Extract fenced and inline code into placeholders BEFORE escaping.
 * Returns the placeheld text plus a list of restorable HTML snippets.
 *
 * @param {string} text raw, untrusted markdown
 * @param {boolean} streaming if true, auto-close a dangling open fence
 * @param {Set<number>} blockIdx receives the indices of block-level snippets
 * @returns {{ text: string, codes: string[] }}
 */
function extractCode(text, streaming, blockIdx) {
  const codes = [];
  let work = text;

  // 1) Complete fenced code blocks: ```lang\n...\n``` . Capture optional language.
  work = work.replace(/```([^\n`]*)\n([\s\S]*?)```/g, (_whole, lang, body) => {
    const idx = codes.length;
    codes.push(fencedHtml(lang, body, false));
    blockIdx.add(idx);
    return makePlaceholder(idx);
  });

  // 2) A DANGLING open fence (no closing ```), meaningful mid-stream. Everything
  // after the opening fence to end-of-string becomes an open <pre data-streaming>.
  if (work.includes('```')) {
    const dangling = /```([^\n`]*)\n?([\s\S]*)$/.exec(work);
    if (dangling) {
      const before = work.slice(0, dangling.index);
      const idx = codes.length;
      codes.push(fencedHtml(dangling[1], dangling[2], streaming));
      blockIdx.add(idx);
      work = before + makePlaceholder(idx);
    }
  }

  // 3) Inline code: `code` (single backticks, no newline). After fences so a stray
  // backtick inside an extracted fence is already gone.
  work = work.replace(/`([^`\n]+)`/g, (_whole, body) => {
    const idx = codes.length;
    codes.push(`<code>${escapeHtml(body)}</code>`);
    return makePlaceholder(idx);
  });

  return { text: work, codes };
}

// Rendered-math cache: during streaming every typewriter frame re-renders the whole
// answer, so each completed formula would hit KaTeX once per frame. Keyed by
// mode+TeX; flushed wholesale at a size far above any single answer's formula count.
const mathCache = new Map();
const MATH_CACHE_MAX = 800;

/**
 * Render one TeX expression to safe HTML via KaTeX. Untrusted input is fine:
 * renderToString escapes all text and trust defaults to false (no \href/\html*).
 * Without KaTeX (or on an internal error) fall back to the escaped literal text,
 * which is exactly what the chat displayed before math support existed.
 * @param {string} tex raw TeX body (without delimiters)
 * @param {boolean} displayMode block ($$…$$ / bracket form) vs inline
 * @returns {string} safe HTML
 */
function mathHtml(tex, displayMode) {
  const katex = typeof window !== 'undefined' && window.katex ? window.katex : null;
  if (!katex) return escapeHtml(displayMode ? `$$${tex}$$` : `$${tex}$`);

  const key = (displayMode ? 'D' : 'I') + tex;
  const cached = mathCache.get(key);
  if (cached !== undefined) return cached;

  let html;
  try {
    html = katex.renderToString(tex, {
      displayMode,
      throwOnError: false, // bad TeX renders in red instead of breaking the answer
      strict: 'ignore',
    });
  } catch {
    html = escapeHtml(displayMode ? `$$${tex}$$` : `$${tex}$`);
  }
  if (mathCache.size >= MATH_CACHE_MAX) mathCache.clear();
  mathCache.set(key, html);
  return html;
}

// Math delimiter patterns, built via RegExp so the source carries no literal PUA
// characters (same convention as the placeholders themselves). Every body excludes
// the U+E000/U+E001 placeholder delimiters so a match can never swallow an
// extracted code span, and every body is length-bounded so an UNCLOSED opener
// fails fast instead of rescanning to end-of-string on each typewriter frame
// (worst case drops from O(N²) per render to O(N·K)).
//
// $$…$$: body forbids bare `$` (invalid inside TeX math anyway; `\$` stays
//   allowed), which also keeps a half-streamed `$$E=mc^2$` literal until closed.
// \[…\]: body may span lines (blank-line/blockquote handling in extractDisplay).
// \(…\): inline, single line; whitespace-edge guard applied in the callback.
// $…$: inline, single line, pandoc-style currency guards built into the pattern so
//   a failed candidate consumes nothing ("tem $ 5 de taxa e $x$" still renders $x$):
//   opener not preceded by letter/digit ("R$5 e R$ 10" stays prose) nor by `$`
//   (half-closed display math stays literal; the cost is the no-separator adjacency
//   "$a$$b$", unseen in real output); body can't start or end with whitespace; the
//   closing `$` can't be followed by a digit.
const NPH = PH_OPEN + PH_CLOSE;
const DISPLAY_DOLLAR_RE = new RegExp(String.raw`\$\$((?:\\\$|[^$${NPH}]){1,2000}?)\$\$`, 'g');
const DISPLAY_BRACKET_RE = new RegExp(String.raw`\\\[([^${NPH}]{1,2000}?)\\\]`, 'g');
const INLINE_PAREN_RE = new RegExp(String.raw`\\\(([^\n${NPH}]{1,500}?)\\\)`, 'g');
const INLINE_DOLLAR_RE = new RegExp(
  String.raw`(?<![\p{L}\p{N}$])\$([^$\n\s${NPH}](?:[^$\n${NPH}]{0,498}[^$\n\s${NPH}])?)\$(?!\d)`,
  'gu',
);

/**
 * Extract display math with a manual scan so a REJECTED candidate only consumes
 * its opening delimiter — a stray `$$` mid-prose must not eat the opener of a real
 * formula further down. Bodies spanning a blank line are rejected: display math
 * never contains paragraph breaks, but a stray delimiter pair around prose does.
 * When a multi-line body starts on a blockquote line, the `> ` prefixes of its
 * continuation lines are stripped before rendering.
 * @param {string} work placeheld, still-unescaped text
 * @param {RegExp} re DISPLAY_DOLLAR_RE or DISPLAY_BRACKET_RE (2-char openers)
 * @param {string[]} snippets shared restore list
 * @param {Set<number>} blockIdx receives the new placeholder indices
 * @returns {string}
 */
function extractDisplay(work, re, snippets, blockIdx) {
  re.lastIndex = 0;
  let out = '';
  let pos = 0;
  let m;
  while ((m = re.exec(work))) {
    let tex = m[1];
    if (/\n[ \t]*\n/.test(tex)) {
      out += work.slice(pos, m.index + 2); // keep the stray opener literal…
      pos = m.index + 2; // …and rescan right after it
      re.lastIndex = pos;
      continue;
    }
    if (tex.includes('\n')) {
      const lineStart = work.lastIndexOf('\n', m.index) + 1;
      if (/^[ \t]*>/.test(work.slice(lineStart, m.index))) {
        tex = tex.replace(/^[ \t]*>[ \t]?/gm, '');
      }
    }
    const idx = snippets.length;
    snippets.push(mathHtml(tex, true));
    blockIdx.add(idx);
    out += work.slice(pos, m.index) + makePlaceholder(idx);
    pos = m.index + m[0].length;
    re.lastIndex = pos;
  }
  return out + work.slice(pos);
}

/**
 * Extract math spans into placeholders (appending to the shared snippet list).
 * Runs AFTER extractCode — `$` inside code is already gone — and BEFORE escaping,
 * so `_`/`*`/`\` inside formulas never reach the markdown inline rules (this is
 * what used to mangle subscripts like $I_0$ into italics). Display math indices
 * go into blockIdx (rendered standalone); inline math stays in paragraph flow.
 * Unclosed delimiters don't match and remain literal text (streaming-friendly).
 *
 * @param {string} text placeheld, still-unescaped text
 * @param {string[]} snippets shared restore list from extractCode
 * @param {Set<number>} blockIdx receives display-math placeholder indices
 * @returns {string} text with math replaced by placeholders
 */
function extractMath(text, snippets, blockIdx) {
  const stashInline = (tex) => {
    const idx = snippets.length;
    snippets.push(mathHtml(tex, false));
    return makePlaceholder(idx);
  };

  let work = text;
  work = extractDisplay(work, DISPLAY_DOLLAR_RE, snippets, blockIdx);
  work = extractDisplay(work, DISPLAY_BRACKET_RE, snippets, blockIdx);
  // Prose mentioning the delimiters themselves ("use \( para abrir…") is filtered
  // by the whitespace-edge guard. Rejection here consumes the span, but a closing
  // paren-delimiter can never OPEN the next formula, so nothing downstream is lost.
  work = work.replace(INLINE_PAREN_RE, (whole, tex) => {
    if (/^\s/.test(tex) || /\s$/.test(tex)) return whole;
    return stashInline(tex);
  });
  work = work.replace(INLINE_DOLLAR_RE, (_w, tex) => stashInline(tex));
  return work;
}

function fencedHtml(lang, body, streaming) {
  const language = String(lang || '').trim();
  const langClass = language ? ` class="language-${escapeHtml(language)}"` : '';
  // Strip a single trailing newline so the closing fence adds no blank line.
  const content = escapeHtml(body.replace(/\n$/, ''));
  const streamingAttr = streaming ? ' data-streaming' : '';
  return `<pre${streamingAttr}><code${langClass}>${content}</code></pre>`;
}

/**
 * Render untrusted Markdown to a safe HTML string.
 * @param {string} text raw model/corpus text
 * @param {{streaming?: boolean}} [opts] streaming auto-closes a dangling fence
 * @returns {string} safe HTML (escaped + allowlisted)
 */
export function renderMarkdown(text, opts = {}) {
  const streaming = Boolean(opts.streaming);
  const input = String(text ?? '');

  // Block-level placeholder indices (fenced code, display math): these render
  // standalone in renderBlocks; everything else stays inside paragraph flow.
  const blockIdx = new Set();

  // Step 1: pull code out to placeholders (verbatim, already escaped inside).
  const { text: placeheld, codes } = extractCode(input, streaming, blockIdx);

  // Step 1b: pull math out the same way (KaTeX-rendered HTML, shares `codes`).
  const withMath = extractMath(placeheld, codes, blockIdx);

  // Step 2: escape EVERYTHING else first. Placeholders use PUA and survive.
  const escaped = escapeHtml(withMath);

  // Step 3+4: allowlisted block + inline rules (links scheme-validated).
  let html = renderBlocks(escaped, blockIdx);

  // Step 5: restore code/math placeholders verbatim.
  html = html.replace(placeholderRe, (_m, n) => codes[Number(n)] ?? '');

  return html;
}
