// markdown.js — safe, library-free Markdown subset.
//
// Security model (D6): XSS impossible by construction.
//   1. Extract fenced (```) and inline (`code`) spans to opaque placeholders
//      BEFORE any escaping or formatting, so their bytes never feed the formatter.
//   2. escapeHtml() the entire remaining string FIRST.
//   3. Apply an ALLOWLISTED set of inline/block rules on the already-escaped text.
//   4. Validate [text](url) links to http(s)/mailto/relative only; rel="noopener noreferrer".
//   5. Restore code placeholders verbatim (always escaped).
//
// During streaming a dangling unclosed fence is auto-closed so partial markdown
// renders as a valid <pre data-streaming>. Markers like [n] are left literal here;
// linkification happens in citations.js after the final render.

import { escapeHtml } from './dom.js';

// Placeholders use U+E000/U+E001 (Private Use Area) delimiters: they cannot appear
// in normal model text, survive escapeHtml unchanged (not among & < > " '), and are
// untouched by every block/inline rule below. Built via fromCharCode so the source
// contains no literal control characters.
const PH_OPEN = String.fromCharCode(0xe000);
const PH_CLOSE = String.fromCharCode(0xe001);
const placeholderRe = new RegExp(PH_OPEN + '(\\d+)' + PH_CLOSE, 'g');
const soloPlaceholderRe = new RegExp('^' + PH_OPEN + '\\d+' + PH_CLOSE + '$');

function makePlaceholder(index) {
  return `${PH_OPEN}${index}${PH_CLOSE}`;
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
 * Block-level renderer over escaped lines (code already placeheld).
 * Supports: #..### headings, - / * / 1. lists, > blockquote, GFM pipe tables,
 * paragraphs, <br>.
 * @param {string} escaped
 * @returns {string}
 */
function renderBlocks(escaped) {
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

    // A line that is solely a fenced-code placeholder: emit standalone.
    if (soloPlaceholderRe.test(line.trim())) {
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
        !soloPlaceholderRe.test(lines[i].trim())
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
 * @returns {{ text: string, codes: string[] }}
 */
function extractCode(text, streaming) {
  const codes = [];
  let work = text;

  // 1) Complete fenced code blocks: ```lang\n...\n``` . Capture optional language.
  work = work.replace(/```([^\n`]*)\n([\s\S]*?)```/g, (_whole, lang, body) => {
    const idx = codes.length;
    codes.push(fencedHtml(lang, body, false));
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

  // Step 1: pull code out to placeholders (verbatim, already escaped inside).
  const { text: placeheld, codes } = extractCode(input, streaming);

  // Step 2: escape EVERYTHING else first. Placeholders use PUA and survive.
  const escaped = escapeHtml(placeheld);

  // Step 3+4: allowlisted block + inline rules (links scheme-validated).
  let html = renderBlocks(escaped);

  // Step 5: restore code placeholders verbatim.
  html = html.replace(placeholderRe, (_m, n) => codes[Number(n)] ?? '');

  return html;
}
