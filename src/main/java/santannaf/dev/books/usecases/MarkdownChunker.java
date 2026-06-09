package santannaf.dev.books.usecases;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import santannaf.dev.books.entities.Chunk;
import santannaf.dev.books.entities.ChunkingOptions;
import santannaf.dev.books.entities.DocumentChapter;

/**
 * Chunking determinístico e consciente de estrutura, por capítulo (domínio puro).
 *
 * Para cada {@link DocumentChapter}: agrupa parágrafos até {@code maxTokens} com {@code overlapTokens}
 * de sobreposição; blocos de código cercados em ``` que cabem no limite ficam atômicos (nunca
 * cortados no meio), mas um bloco acima de {@code maxTokens} é dividido por linhas — nenhum chunk
 * pode exceder o limite, senão o embedder estoura (padding do batch ao maior texto → OOM). Cada
 * chunk herda {@code heading} (título do capítulo), {@code pageFrom}/{@code pageTo} (faixa do
 * capítulo) e um {@code ordinal} sequencial no documento.
 */
public final class MarkdownChunker {

    private static final Pattern CODE_BLOCK = Pattern.compile("(?ms)^```.*?^```[ \\t]*$");

    private final TokenCounter tokenCounter;

    public MarkdownChunker(TokenCounter tokenCounter) {
        this.tokenCounter = tokenCounter;
    }

    public List<Chunk> chunk(UUID documentId, List<DocumentChapter> chapters, ChunkingOptions options) {
        List<Chunk> chunks = new ArrayList<>();
        int[] ordinal = {0};
        for (DocumentChapter chapter : chapters) {
            chunkChapter(documentId, chapter, options, chunks, ordinal);
        }
        return chunks;
    }

    private void chunkChapter(UUID documentId, DocumentChapter chapter, ChunkingOptions options,
                             List<Chunk> out, int[] ordinal) {
        StringBuilder current = new StringBuilder();
        int currentTokens = 0;
        boolean hasContent = false;

        for (Segment segment : splitSegments(chapter.content(), options.maxTokens())) {
            int segTokens = tokenCounter.count(segment.text());

            if (segment.code() && segTokens > options.maxTokens()) {
                if (hasContent) {
                    out.add(make(documentId, chapter, current.toString(), ordinal));
                    current.setLength(0);
                    currentTokens = 0;
                    hasContent = false;
                }
                // Bloco de código acima do limite: divide por linhas (preserva a estrutura) em
                // pedaços <= maxTokens. Um chunk único gigante estoura o embedder — o padding do
                // batch ao maior texto infla a VRAM (OOM de bge-m3 a 8192 tokens) — e ainda é ruim
                // para recuperação. Blocos que cabem no limite continuam atômicos (caminho normal).
                for (String piece : splitOversized(segment.text(), options.maxTokens())) {
                    if (!piece.isBlank()) {
                        out.add(make(documentId, chapter, piece, ordinal));
                    }
                }
                continue;
            }

            if (hasContent && currentTokens + segTokens > options.maxTokens()) {
                String flushed = current.toString();
                out.add(make(documentId, chapter, flushed, ordinal));
                String overlap = tail(flushed, options.overlapTokens());
                current.setLength(0);
                current.append(overlap);
                currentTokens = tokenCounter.count(overlap);
                hasContent = false; // overlap sozinho não conta como conteúdo novo
            }

            if (current.length() > 0) {
                current.append("\n\n");
            }
            current.append(segment.text());
            currentTokens += segTokens;
            hasContent = true;
        }

        if (hasContent) {
            out.add(make(documentId, chapter, current.toString(), ordinal));
        }
    }

    private Chunk make(UUID documentId, DocumentChapter chapter, String content, int[] ordinal) {
        String text = content.strip();
        Chunk chunk = new Chunk(null, documentId, ordinal[0], chapter.title(), text,
                chapter.pageFrom(), chapter.pageTo(), tokenCounter.count(text), null);
        ordinal[0]++;
        return chunk;
    }

    /**
     * Divide um texto acima do limite em pedaços {@code <= maxTokens}, agrupando por linhas (mantém
     * a estrutura do código). Uma linha isolada maior que o limite é quebrada por palavras — último
     * recurso para nunca emitir um chunk acima do limite. Preserva a ordem.
     */
    private List<String> splitOversized(String text, int maxTokens) {
        List<String> pieces = new ArrayList<>();
        StringBuilder buf = new StringBuilder();
        int tokens = 0;
        for (String line : text.split("\n", -1)) {
            int lineTokens = tokenCounter.count(line);
            if (lineTokens > maxTokens) {
                if (buf.length() > 0) {
                    pieces.add(buf.toString());
                    buf.setLength(0);
                    tokens = 0;
                }
                String[] words = line.trim().split("\\s+");
                for (int i = 0; i < words.length; i += maxTokens) {
                    int end = Math.min(i + maxTokens, words.length);
                    pieces.add(String.join(" ", List.of(words).subList(i, end)));
                }
                continue;
            }
            if (tokens + lineTokens > maxTokens && buf.length() > 0) {
                pieces.add(buf.toString());
                buf.setLength(0);
                tokens = 0;
            }
            if (buf.length() > 0) {
                buf.append("\n");
            }
            buf.append(line);
            tokens += lineTokens;
        }
        if (buf.length() > 0) {
            pieces.add(buf.toString());
        }
        return pieces;
    }

    private String tail(String text, int overlapTokens) {
        if (overlapTokens <= 0) {
            return "";
        }
        String[] words = text.trim().split("\\s+");
        if (words.length <= overlapTokens) {
            return text.trim();
        }
        return String.join(" ", List.of(words).subList(words.length - overlapTokens, words.length));
    }

    private List<Segment> splitSegments(String content, int maxTokens) {
        List<Segment> segments = new ArrayList<>();
        Matcher matcher = CODE_BLOCK.matcher(content);
        int last = 0;
        while (matcher.find()) {
            addParagraphs(content.substring(last, matcher.start()), maxTokens, segments);
            segments.add(new Segment(content.substring(matcher.start(), matcher.end()).strip(), true));
            last = matcher.end();
        }
        addParagraphs(content.substring(last), maxTokens, segments);
        return segments;
    }

    private void addParagraphs(String text, int maxTokens, List<Segment> segments) {
        for (String paragraph : text.split("\\n\\s*\\n")) {
            String trimmed = paragraph.strip();
            if (trimmed.isEmpty()) {
                continue;
            }
            // Parágrafo de texto maior que o limite é dividido por palavras (código fica atômico).
            if (tokenCounter.count(trimmed) > maxTokens) {
                String[] words = trimmed.split("\\s+");
                for (int i = 0; i < words.length; i += maxTokens) {
                    int end = Math.min(i + maxTokens, words.length);
                    segments.add(new Segment(String.join(" ", List.of(words).subList(i, end)), false));
                }
            } else {
                segments.add(new Segment(trimmed, false));
            }
        }
    }

    private record Segment(String text, boolean code) {
    }
}
