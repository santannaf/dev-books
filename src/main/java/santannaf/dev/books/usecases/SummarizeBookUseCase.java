package santannaf.dev.books.usecases;

import jakarta.inject.Named;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;
import santannaf.dev.books.config.SummarizationProperties;
import santannaf.dev.books.entities.BookSummary;
import santannaf.dev.books.entities.ChapterKind;
import santannaf.dev.books.entities.ChapterSummary;
import santannaf.dev.books.entities.Document;
import santannaf.dev.books.entities.DocumentChapter;
import santannaf.dev.books.exceptions.DocumentNotFoundException;
import santannaf.dev.books.providers.CachedChapterSummary;
import santannaf.dev.books.providers.ChatCompletionProvider;
import santannaf.dev.books.providers.FindDocumentProvider;
import santannaf.dev.books.providers.SummaryCacheProvider;

/**
 * Sumarização estrutural map-reduce sobre {@code document_chapter}: percorre os capítulos de um livro
 * ingerido (na ordem, via {@link FindDocumentProvider}), resume cada um a partir do seu próprio
 * conteúdo (map; capítulos grandes são resumidos por partes + re-síntese — fold) e sintetiza uma
 * visão geral (reduce). Recuperação estrutural, não top-K por similaridade: cobre 100% dos capítulos.
 *
 * <p>Idempotente: consulta o cache antes de gerar (chave por hash do conteúdo) e suporta {@code force}
 * para recomputar. Honesto: capítulo vazio/curto vira "sem conteúdo suficiente", sem alucinar nem
 * chamar o modelo. Concorrência limitada entre capítulos preserva a ordem do resultado. Depende
 * apenas de portas; montagem de prompt e fold são lógica pura, unit-testável.
 */
@Named
public class SummarizeBookUseCase {

    static final String INSUFFICIENT_CHAPTER =
            "Sem conteúdo suficiente para resumir este capítulo.";
    static final String INSUFFICIENT_BOOK =
            "Sem conteúdo suficiente para gerar uma visão geral deste livro.";

    private static final String MAP_SYSTEM =
            "Você resume capítulos de livros técnicos de forma fiel e objetiva, em português do Brasil. "
                    + "Resuma APENAS com base no conteúdo fornecido — nunca invente fatos, números ou "
                    + "conclusões que não estejam no texto. Produza um resumo conciso (1 a 3 parágrafos) "
                    + "com as ideias principais, conceitos e conclusões do capítulo. Quando houver "
                    + "matemática, escreva-a em LaTeX: $...$ na linha e $$...$$ em destaque.";

    private static final String FOLD_SYSTEM =
            "Você sintetiza resumos parciais de um MESMO capítulo num único resumo coeso e fiel, em "
                    + "português do Brasil, sem acrescentar nada além do que os resumos parciais trazem.";

    private static final String REDUCE_SYSTEM =
            "Você produz uma visão geral coesa de um livro técnico a partir dos resumos dos seus "
                    + "capítulos, em português do Brasil. Baseie-se APENAS nos resumos fornecidos — não "
                    + "invente. Descreva o tema central, como os capítulos se conectam e o que o leitor "
                    + "aprende ao longo do livro. Quando houver matemática, escreva-a em LaTeX: "
                    + "$...$ na linha e $$...$$ em destaque.";

    private final FindDocumentProvider findDocumentProvider;
    private final ChatCompletionProvider chatCompletionProvider;
    private final SummaryCacheProvider summaryCacheProvider;
    private final SummarizationProperties properties;
    private final TokenCounter tokenCounter = new TokenCounter();

    public SummarizeBookUseCase(
            FindDocumentProvider findDocumentProvider,
            ChatCompletionProvider chatCompletionProvider,
            SummaryCacheProvider summaryCacheProvider,
            SummarizationProperties properties) {
        this.findDocumentProvider = findDocumentProvider;
        this.chatCompletionProvider = chatCompletionProvider;
        this.summaryCacheProvider = summaryCacheProvider;
        this.properties = properties;
    }

    public BookSummary execute(String book, boolean force) {
        return run(book, force, summary -> {
        });
    }

    /**
     * Variante streaming: repassa cada {@link ChapterSummary} via {@code onChapter} assim que fica
     * pronto (em ordem de conclusão; a posição vem do {@code ordinal}). A visão geral volta no
     * {@link BookSummary} para o controller emitir ao final.
     */
    public BookSummary executeStreaming(String book, boolean force, Consumer<ChapterSummary> onChapter) {
        return run(book, force, onChapter);
    }

    private BookSummary run(String book, boolean force, Consumer<ChapterSummary> onChapter) {
        if (book == null || book.isBlank()) {
            throw new IllegalArgumentException("book is required");
        }
        Document document = findDocumentProvider.findByBook(book)
                .orElseThrow(() -> new DocumentNotFoundException("document not ingested for book: " + book));

        List<DocumentChapter> chapters = document.chapters();
        // Higiene de cache: re-ingerir um livro para MENOS capítulos deixaria os ordinais antigos
        // órfãos (a FK só cascateia no delete do document, não na troca de capítulos). Remove os
        // ordinais além do conjunto atual — espelha o "replace for document" do chunk.
        summaryCacheProvider.deleteChapterSummariesFrom(document.id(), chapters.size());
        Map<Integer, CachedChapterSummary> cached =
                force ? Map.of() : summaryCacheProvider.findChapterSummaries(document.id());

        List<ChapterSummary> ordered = mapChapters(document.id(), chapters, cached, force, onChapter);
        String overview = reduce(document, ordered, force);
        return new BookSummary(book, overview, ordered);
    }

    // --- map (concorrência limitada, ordem preservada) ---------------------------------------

    private List<ChapterSummary> mapChapters(
            UUID documentId,
            List<DocumentChapter> chapters,
            Map<Integer, CachedChapterSummary> cached,
            boolean force,
            Consumer<ChapterSummary> onChapter) {

        ChapterSummary[] results = new ChapterSummary[chapters.size()];
        int concurrency = Math.max(1, properties.concurrency());
        Object emitLock = new Object(); // serializa o callback POR requisição (não no consumer compartilhado)

        // Pool dimensionado à concorrência desejada: o nº de chamadas LLM simultâneas fica limitado
        // (sem estourar rate limits); a ordem do resultado vem do índice, não da ordem de conclusão.
        ExecutorService pool = Executors.newFixedThreadPool(concurrency);
        try {
            List<Future<ChapterSummary>> futures = new ArrayList<>(chapters.size());
            for (DocumentChapter chapter : chapters) {
                futures.add(pool.submit(() -> resolveChapter(documentId, chapter, cached, force, onChapter, emitLock)));
            }
            try {
                for (int i = 0; i < futures.size(); i++) {
                    results[i] = await(futures.get(i));
                }
            } catch (RuntimeException failure) {
                // Falha (ex.: provider 502) ou desconexão do cliente (ClientGone) num capítulo: cancela
                // os demais para não seguir gastando chamadas LLM por capítulos que ninguém vai ler.
                // (ExecutorService.close() só drena — não cancela — as tarefas pendentes.)
                for (Future<ChapterSummary> pending : futures) {
                    pending.cancel(true);
                }
                throw failure;
            }
        } finally {
            pool.shutdownNow();
        }
        return List.of(results);
    }

    private ChapterSummary resolveChapter(
            UUID documentId,
            DocumentChapter chapter,
            Map<Integer, CachedChapterSummary> cached,
            boolean force,
            Consumer<ChapterSummary> onChapter,
            Object emitLock) {

        String content = chapter.content() == null ? "" : chapter.content().strip();
        String hash = ContentHasher.sha256(content);

        ChapterSummary summary;
        CachedChapterSummary hit = force ? null : cached.get(chapter.ordinal());
        if (hit != null && hit.contentHash().equals(hash)) {
            summary = chapterSummary(chapter, hit.summary(), hit.insufficient());
        } else {
            summary = generate(chapter, content);
            summaryCacheProvider.saveChapterSummary(documentId, chapter.ordinal(),
                    new CachedChapterSummary(hash, summary.summary(), summary.insufficient()));
        }
        emit(emitLock, onChapter, summary);
        return summary;
    }

    private ChapterSummary generate(DocumentChapter chapter, String content) {
        if (tokenCounter.count(content) < properties.minChapterTokens()) {
            return chapterSummary(chapter, INSUFFICIENT_CHAPTER, true); // honesto: sem chamar o modelo
        }
        String summary = tokenCounter.count(content) <= properties.mapMaxTokens()
                ? chatCompletionProvider.complete(MAP_SYSTEM, mapPrompt(chapter, content)).strip()
                : fold(chapter, content);
        return chapterSummary(chapter, summary, false);
    }

    /** Capítulo grande: resume por partes (map) e re-sintetiza um resumo coeso (fold) — sem truncar. */
    private String fold(DocumentChapter chapter, String content) {
        List<String> parts = splitByTokenBudget(content, properties.foldPartTokens());
        List<String> partSummaries = new ArrayList<>(parts.size());
        for (int i = 0; i < parts.size(); i++) {
            partSummaries.add(chatCompletionProvider
                    .complete(MAP_SYSTEM, foldPartPrompt(chapter, parts.get(i), i + 1, parts.size()))
                    .strip());
        }
        return chatCompletionProvider.complete(FOLD_SYSTEM, foldPrompt(chapter, partSummaries)).strip();
    }

    // --- reduce ------------------------------------------------------------------------------

    private String reduce(Document document, List<ChapterSummary> chapters, boolean force) {
        String overviewHash = overviewHash(chapters);
        if (!force) {
            var cached = summaryCacheProvider.findBookOverview(document.id(), overviewHash);
            if (cached.isPresent()) {
                return cached.get();
            }
        }
        boolean anyContent = chapters.stream().anyMatch(c -> !c.insufficient());
        String overview = anyContent
                ? chatCompletionProvider.complete(REDUCE_SYSTEM, reducePrompt(document, chapters)).strip()
                : INSUFFICIENT_BOOK; // todos os capítulos vazios → honesto, sem chamar o modelo
        summaryCacheProvider.saveBookOverview(document.id(), overviewHash, overview);
        return overview;
    }

    /** Hash das saídas do map: muda quando qualquer resumo de capítulo muda → invalida a visão geral. */
    private static String overviewHash(List<ChapterSummary> chapters) {
        StringBuilder sb = new StringBuilder();
        for (ChapterSummary c : chapters) {
            sb.append(c.ordinal()).append(':').append(c.insufficient()).append(':').append(c.summary()).append('\n');
        }
        return ContentHasher.sha256(sb.toString());
    }

    // --- prompts (lógica pura) ---------------------------------------------------------------

    static String mapPrompt(DocumentChapter chapter, String content) {
        return chapterHeader(chapter) + "\n\nConteúdo:\n" + content
                + "\n\nResuma este capítulo fielmente.";
    }

    static String foldPartPrompt(DocumentChapter chapter, String part, int index, int total) {
        return chapterHeader(chapter) + " (parte " + index + " de " + total + ")\n\nConteúdo:\n" + part
                + "\n\nResuma fielmente esta parte do capítulo.";
    }

    static String foldPrompt(DocumentChapter chapter, List<String> partSummaries) {
        StringBuilder sb = new StringBuilder(chapterHeader(chapter)).append("\n\nResumos parciais (em ordem):\n");
        for (int i = 0; i < partSummaries.size(); i++) {
            sb.append(i + 1).append(". ").append(partSummaries.get(i)).append('\n');
        }
        sb.append("\nUna estes resumos parciais num único resumo coeso do capítulo.");
        return sb.toString();
    }

    static String reducePrompt(Document document, List<ChapterSummary> chapters) {
        StringBuilder sb = new StringBuilder("Livro: ").append(document.book())
                .append("\n\nResumos por capítulo (em ordem):\n");
        for (ChapterSummary c : chapters) {
            if (c.insufficient()) {
                continue; // capítulos sem conteúdo não entram na síntese
            }
            sb.append("- ").append(chapterLabel(c.kind(), c.number(), c.title())).append(": ")
                    .append(c.summary()).append('\n');
        }
        sb.append("\nProduza uma visão geral coesa do livro a partir desses resumos.");
        return sb.toString();
    }

    private static String chapterHeader(DocumentChapter chapter) {
        return "Capítulo: " + chapterLabel(chapter.kind(), chapter.number(), chapter.title());
    }

    private static String chapterLabel(ChapterKind kind, Integer number, String title) {
        String prefix = kind == ChapterKind.PREFACE ? "Prefácio"
                : number != null ? "Capítulo " + number : "Capítulo";
        return title == null || title.isBlank() ? prefix : prefix + " — " + title;
    }

    // --- helpers -----------------------------------------------------------------------------

    private static ChapterSummary chapterSummary(DocumentChapter chapter, String summary, boolean insufficient) {
        return new ChapterSummary(chapter.ordinal(), chapter.kind(), chapter.number(), chapter.title(),
                summary, insufficient);
    }

    /**
     * Divide o conteúdo em partes de até {@code budget} tokens (heurística por palavras), quebrando em
     * parágrafos quando possível e, se um único parágrafo exceder, em janelas de palavras. Nunca
     * descarta texto — o fold preserva o capítulo inteiro.
     */
    static List<String> splitByTokenBudget(String content, int budget) {
        List<String> parts = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        int currentTokens = 0;
        for (String paragraph : content.split("\n\n")) {
            String trimmed = paragraph.strip();
            if (trimmed.isEmpty()) {
                continue;
            }
            int paragraphTokens = wordCount(trimmed);
            if (paragraphTokens > budget) {
                flush(parts, current); // fecha o que houver antes de quebrar o parágrafo gigante
                currentTokens = 0;
                for (String window : splitWords(trimmed, budget)) {
                    parts.add(window);
                }
                continue;
            }
            if (currentTokens + paragraphTokens > budget && current.length() > 0) {
                flush(parts, current);
                currentTokens = 0;
            }
            if (current.length() > 0) {
                current.append("\n\n");
            }
            current.append(trimmed);
            currentTokens += paragraphTokens;
        }
        flush(parts, current);
        return parts.isEmpty() ? List.of(content) : parts;
    }

    private static List<String> splitWords(String text, int budget) {
        List<String> windows = new ArrayList<>();
        String[] words = text.split("\\s+");
        StringBuilder window = new StringBuilder();
        int count = 0;
        for (String word : words) {
            if (count == budget) {
                windows.add(window.toString());
                window.setLength(0);
                count = 0;
            }
            if (window.length() > 0) {
                window.append(' ');
            }
            window.append(word);
            count++;
        }
        if (window.length() > 0) {
            windows.add(window.toString());
        }
        return windows;
    }

    private static void flush(List<String> parts, StringBuilder current) {
        if (current.length() > 0) {
            parts.add(current.toString());
            current.setLength(0);
        }
    }

    private static int wordCount(String text) {
        if (text == null || text.isBlank()) {
            return 0;
        }
        return text.trim().split("\\s+").length;
    }

    private static void emit(Object emitLock, Consumer<ChapterSummary> onChapter, ChapterSummary summary) {
        synchronized (emitLock) { // workers concorrentes → emissão serializada (lock por requisição)
            onChapter.accept(summary);
        }
    }

    private static ChapterSummary await(Future<ChapterSummary> future) {
        try {
            return future.get();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("chapter summarization interrupted", interrupted);
        } catch (ExecutionException failed) {
            Throwable cause = failed.getCause();
            if (cause instanceof RuntimeException runtime) {
                throw runtime; // preserva ChatCompletionException (→ 502), DocumentNotFound, etc.
            }
            throw new IllegalStateException("chapter summarization failed", cause);
        }
    }
}
