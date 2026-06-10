package santannaf.dev.books.usecases;

import jakarta.inject.Named;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import santannaf.dev.books.entities.BookSummary;
import santannaf.dev.books.entities.ChapterKind;
import santannaf.dev.books.entities.ChapterSummary;
import santannaf.dev.books.entities.ChatAnswer;
import santannaf.dev.books.entities.Citation;
import santannaf.dev.books.entities.RetrievedChunk;
import santannaf.dev.books.providers.ChatCompletionProvider;
import santannaf.dev.books.providers.FindDocumentProvider;
import santannaf.dev.books.providers.RetrieveContextProvider;

/**
 * Cérebro do chat: a ÚNICA porta de entrada do usuário ({@code /chat} e {@code /chat/stream}) passa
 * por aqui. Dois caminhos a partir da mesma pergunta:
 * <ul>
 *   <li><b>Resumo de livro</b> — quando o usuário pede "resuma o livro/os capítulos de X": roteia
 *       para o {@link SummarizeBookUseCase} (map-reduce estrutural sobre {@code document_chapter},
 *       que cobre 100% dos capítulos). Sem endpoint nem UI dedicados: é só pedir no chat.</li>
 *   <li><b>RAG</b> — caso contrário: recupera contexto top-K → monta prompt numerado → gera →
 *       mapeia citações. Guardrail: sem contexto, responde "não sei" sem chamar o modelo.</li>
 * </ul>
 * Depende apenas de portas (e do use case de resumo); detecção de intenção, resolução do livro,
 * montagem de prompt e mapeamento de citações são lógica pura, unit-testável.
 */
@Named
public class AnswerQuestionUseCase {

    private static final Pattern MARKER = Pattern.compile("\\[(\\d+)]");

    private static final String NO_CONTEXT_ANSWER =
            "Não sei: não encontrei trechos relevantes nos livros para responder a essa pergunta.";

    private static final String SYSTEM_PROMPT =
            "Você é um assistente que responde perguntas sobre livros técnicos APENAS com base nos "
                    + "trechos numerados fornecidos. Cite as fontes que usar com os marcadores [n] "
                    + "(ex.: [1], [2]). Se os trechos não contiverem a resposta, diga honestamente que "
                    + "não sabe — nunca invente. Responda em português do Brasil. "
                    + "Escreva toda notação matemática em LaTeX (a interface renderiza): $...$ para "
                    + "expressões na linha e $$...$$ para equações em destaque — nunca em texto puro.";

    private final RetrieveContextProvider retrieveContextProvider;
    private final ChatCompletionProvider chatCompletionProvider;
    private final SummarizeBookUseCase summarizeBookUseCase;
    private final FindDocumentProvider findDocumentProvider;

    public AnswerQuestionUseCase(
            RetrieveContextProvider retrieveContextProvider,
            ChatCompletionProvider chatCompletionProvider,
            SummarizeBookUseCase summarizeBookUseCase,
            FindDocumentProvider findDocumentProvider) {
        this.retrieveContextProvider = retrieveContextProvider;
        this.chatCompletionProvider = chatCompletionProvider;
        this.summarizeBookUseCase = summarizeBookUseCase;
        this.findDocumentProvider = findDocumentProvider;
    }

    public ChatAnswer answer(String question, String conversationId) {
        if (isSummarizeBookIntent(question)) {
            return summarizeBook(question);
        }
        List<RetrievedChunk> chunks = retrieveContextProvider.retrieve(question);
        if (chunks.isEmpty()) {
            return new ChatAnswer(NO_CONTEXT_ANSWER, List.of(), true); // guardrail: não chama o modelo
        }

        String generated = chatCompletionProvider.complete(SYSTEM_PROMPT, buildPrompt(question, chunks));
        return new ChatAnswer(generated, mapCitations(generated, chunks), false);
    }

    /**
     * Variante streaming: repassa cada delta via {@code onToken}. No caminho de resumo, o texto
     * (visão geral + um bloco por capítulo, na ordem do livro) é emitido ao ficar pronto. No RAG,
     * mesmo guardrail (recuperação vazia emite o "não sei" como um token, sem chamar o modelo).
     */
    public ChatAnswer answerStreaming(String question, String conversationId, Consumer<String> onToken) {
        if (isSummarizeBookIntent(question)) {
            return summarizeBookStreaming(question, onToken);
        }
        List<RetrievedChunk> chunks = retrieveContextProvider.retrieve(question);
        if (chunks.isEmpty()) {
            onToken.accept(NO_CONTEXT_ANSWER); // guardrail: emite "não sei" como token, sem chamar o modelo
            return new ChatAnswer(NO_CONTEXT_ANSWER, List.of(), true);
        }

        ChatCompletionProvider.StreamResult result = chatCompletionProvider.completeStream(
                SYSTEM_PROMPT, buildPrompt(question, chunks), onToken);
        return new ChatAnswer(result.text(), mapCitations(result.text(), chunks), false, result.truncated());
    }

    // --- roteamento de resumo (entrada única: o chat) ---------------------------------------

    private ChatAnswer summarizeBook(String question) {
        List<String> books = findDocumentProvider.listBooks();
        Optional<String> book = resolveBook(question, books);
        if (book.isEmpty()) {
            return new ChatAnswer(whichBookMessage(books), List.of(), true); // pede o livro, sem alucinar
        }
        return new ChatAnswer(renderSummary(summarizeBookUseCase.execute(book.get(), false)), List.of(), false);
    }

    private ChatAnswer summarizeBookStreaming(String question, Consumer<String> onToken) {
        List<String> books = findDocumentProvider.listBooks();
        Optional<String> book = resolveBook(question, books);
        if (book.isEmpty()) {
            String message = whichBookMessage(books);
            onToken.accept(message);
            return new ChatAnswer(message, List.of(), true);
        }
        // Computa o resumo (ordenado) e emite na ordem do livro — o front revela com o typewriter.
        String text = renderSummary(summarizeBookUseCase.execute(book.get(), false));
        onToken.accept(text);
        return new ChatAnswer(text, List.of(), false);
    }

    /** Intenção de resumo do livro: verbo "resum*" + escopo de livro/capítulo (heurística pura). */
    static boolean isSummarizeBookIntent(String question) {
        String normalized = normalize(question);
        boolean summarize = normalized.contains("resum"); // resuma, resumir, resumo, resumao
        boolean wholeBookScope = normalized.contains("livro") || normalized.contains("capitul");
        return summarize && wholeBookScope;
    }

    /** Casa um livro ingerido cujo nome (normalizado) apareça na pergunta; o mais específico vence. */
    static Optional<String> resolveBook(String question, List<String> books) {
        String normalizedQuestion = normalize(question);
        String best = null;
        int bestLength = -1;
        for (String book : books) {
            String normalizedBook = normalize(book);
            if (!normalizedBook.isEmpty()
                    && normalizedQuestion.contains(normalizedBook)
                    && normalizedBook.length() > bestLength) {
                best = book;
                bestLength = normalizedBook.length();
            }
        }
        return Optional.ofNullable(best);
    }

    /** Minúsculas, sem acentos, não-alfanumérico vira espaço — casa "Domain Driven Design" com o slug. */
    private static String normalize(String text) {
        if (text == null) {
            return "";
        }
        String withoutAccents = Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        return withoutAccents.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim();
    }

    private static String whichBookMessage(List<String> books) {
        StringBuilder sb = new StringBuilder(
                "Para resumir, diga o nome do livro (igual ao do PDF, sem extensão).");
        if (!books.isEmpty()) {
            sb.append("\n\nLivros disponíveis:\n");
            for (String book : books) {
                sb.append("- ").append(book).append('\n');
            }
        }
        return sb.toString().strip();
    }

    private static String renderSummary(BookSummary summary) {
        StringBuilder sb = new StringBuilder("# Resumo de ").append(summary.book()).append("\n\n");
        sb.append("## Visão geral\n\n").append(summary.overview()).append("\n\n");
        for (ChapterSummary chapter : summary.chapters()) {
            sb.append("## ").append(chapterLabel(chapter)).append("\n\n");
            sb.append(chapter.insufficient()
                            ? "_Sem conteúdo suficiente para resumir este capítulo._"
                            : chapter.summary())
                    .append("\n\n");
        }
        return sb.toString().strip();
    }

    private static String chapterLabel(ChapterSummary chapter) {
        String prefix = chapter.kind() == ChapterKind.PREFACE ? "Prefácio"
                : chapter.number() != null ? "Capítulo " + chapter.number() : "Capítulo";
        return chapter.title() == null || chapter.title().isBlank() ? prefix : prefix + " — " + chapter.title();
    }

    // --- RAG (inalterado) --------------------------------------------------------------------

    private static String buildPrompt(String question, List<RetrievedChunk> chunks) {
        StringBuilder sb = new StringBuilder("Pergunta: ").append(question).append("\n\nTrechos:\n");
        for (int i = 0; i < chunks.size(); i++) {
            RetrievedChunk c = chunks.get(i);
            sb.append('[').append(i + 1).append("] (")
                    .append(c.book());
            if (c.page() != null) {
                sb.append(", p. ").append(c.page());
            }
            sb.append(")\n").append(c.text()).append("\n\n");
        }
        sb.append("Responda citando os marcadores [n] dos trechos que você usar.");
        return sb.toString();
    }

    /** Mapeia os marcadores [n] citados de volta aos chunks; ignora fora do intervalo; dedup por ordem. */
    private static List<Citation> mapCitations(String answer, List<RetrievedChunk> chunks) {
        Set<Integer> markers = new LinkedHashSet<>();
        Matcher matcher = MARKER.matcher(answer);
        while (matcher.find()) {
            int marker = Integer.parseInt(matcher.group(1));
            if (marker >= 1 && marker <= chunks.size()) {
                markers.add(marker);
            }
        }
        List<Citation> citations = new ArrayList<>(markers.size());
        for (int marker : markers) {
            RetrievedChunk c = chunks.get(marker - 1);
            citations.add(new Citation(marker, c.book(), c.page(), c.score()));
        }
        return citations;
    }
}
