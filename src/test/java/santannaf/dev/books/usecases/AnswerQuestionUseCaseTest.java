package santannaf.dev.books.usecases;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import santannaf.dev.books.entities.BookSummary;
import santannaf.dev.books.entities.ChapterKind;
import santannaf.dev.books.entities.ChapterSummary;
import santannaf.dev.books.entities.ChatAnswer;
import santannaf.dev.books.entities.Citation;
import santannaf.dev.books.entities.RetrievedChunk;
import santannaf.dev.books.providers.ChatCompletionProvider;
import santannaf.dev.books.providers.FindDocumentProvider;
import santannaf.dev.books.providers.RetrieveContextProvider;

class AnswerQuestionUseCaseTest {

    private final RetrieveContextProvider retrieve = mock(RetrieveContextProvider.class);
    private final ChatCompletionProvider chat = mock(ChatCompletionProvider.class);
    private final SummarizeBookUseCase summarize = mock(SummarizeBookUseCase.class);
    private final FindDocumentProvider findDocument = mock(FindDocumentProvider.class);
    private final AnswerQuestionUseCase useCase =
            new AnswerQuestionUseCase(retrieve, chat, summarize, findDocument);

    private List<RetrievedChunk> threeChunks() {
        return List.of(
                new RetrievedChunk("texto um", "Livro A", 10, 0.9),
                new RetrievedChunk("texto dois", "Livro B", 20, 0.8),
                new RetrievedChunk("texto três", "Livro C", 30, 0.7));
    }

    @Test
    void buildsNumberedPromptWithSources() {
        when(retrieve.retrieve("q")).thenReturn(threeChunks());
        when(chat.complete(any(), any())).thenReturn("resposta");

        useCase.answer("q", null);

        ArgumentCaptor<String> prompt = ArgumentCaptor.forClass(String.class);
        verify(chat).complete(any(), prompt.capture());
        assertThat(prompt.getValue()).contains("[1]").contains("[2]").contains("[3]")
                .contains("Livro A").contains("p. 10");
    }

    @Test
    void mapsCitedMarkersIgnoringOutOfRange() {
        when(retrieve.retrieve("q")).thenReturn(threeChunks());
        when(chat.complete(any(), any())).thenReturn("Conforme [1] e também [3]. (ver [9])");

        ChatAnswer answer = useCase.answer("q", null);

        assertThat(answer.insufficientContext()).isFalse();
        assertThat(answer.citations()).extracting(Citation::marker).containsExactly(1, 3);
        assertThat(answer.citations().get(0).book()).isEqualTo("Livro A");
        assertThat(answer.citations().get(1).page()).isEqualTo(30);
    }

    @Test
    void noMarkersYieldsEmptyCitations() {
        when(retrieve.retrieve("q")).thenReturn(threeChunks());
        when(chat.complete(any(), any())).thenReturn("resposta sem marcadores");

        assertThat(useCase.answer("q", null).citations()).isEmpty();
    }

    @Test
    void emptyContextAnswersDoNotKnowWithoutCallingModel() {
        when(retrieve.retrieve("q")).thenReturn(List.of());

        ChatAnswer answer = useCase.answer("q", null);

        assertThat(answer.insufficientContext()).isTrue();
        assertThat(answer.citations()).isEmpty();
        assertThat(answer.answer()).containsIgnoringCase("não sei");
        verify(chat, never()).complete(any(), any());
    }

    @Test
    void streamingEmptyContextEmitsDoNotKnowTokenWithoutModel() {
        when(retrieve.retrieve("q")).thenReturn(List.of());
        List<String> tokens = new ArrayList<>();

        ChatAnswer answer = useCase.answerStreaming("q", "conv-1", tokens::add);

        assertThat(answer.insufficientContext()).isTrue();
        assertThat(answer.citations()).isEmpty();
        assertThat(tokens).hasSize(1);
        assertThat(tokens.get(0)).containsIgnoringCase("não sei");
        verify(chat, never()).completeStream(any(), any(), any());
        verify(chat, never()).complete(any(), any());
    }

    @Test
    void streamingForwardsTokensAndMapsCitationsOnAccumulatedText() {
        when(retrieve.retrieve("q")).thenReturn(threeChunks());
        when(chat.completeStream(any(), any(), any())).thenAnswer(invocation -> {
            Consumer<String> onToken = invocation.getArgument(2);
            onToken.accept("Conforme [1] ");
            onToken.accept("e talvez [9]");
            return new ChatCompletionProvider.StreamResult("Conforme [1] e talvez [9]", false);
        });
        List<String> tokens = new ArrayList<>();

        ChatAnswer answer = useCase.answerStreaming("q", "conv-1", tokens::add);

        assertThat(tokens).containsExactly("Conforme [1] ", "e talvez [9]");
        assertThat(answer.insufficientContext()).isFalse();
        assertThat(answer.citations()).extracting(Citation::marker).containsExactly(1); // [9] fora do intervalo
    }

    @Test
    void streamingPropagatesTruncatedFlag() {
        when(retrieve.retrieve("q")).thenReturn(threeChunks());
        when(chat.completeStream(any(), any(), any())).thenAnswer(invocation -> {
            Consumer<String> onToken = invocation.getArgument(2);
            onToken.accept("resposta longa");
            return new ChatCompletionProvider.StreamResult("resposta longa", true);
        });

        ChatAnswer answer = useCase.answerStreaming("q", "conv-1", s -> { });

        assertThat(answer.truncated()).isTrue();
    }

    // --- roteamento de resumo de livro pela MESMA entrada (o chat) ---------------------------

    @Test
    void summarizeIntentRoutesToBookSummaryNotRag() {
        when(findDocument.listBooks()).thenReturn(List.of("domain-driven-design"));
        when(summarize.execute("domain-driven-design", false)).thenReturn(new BookSummary(
                "domain-driven-design", "uma visão geral coesa", List.of(
                new ChapterSummary(0, ChapterKind.CHAPTER, 1, "Contexto", "resumo do capítulo um", false),
                new ChapterSummary(1, ChapterKind.CHAPTER, 2, "Vazio", "x", true))));

        ChatAnswer answer = useCase.answer("resuma cada capítulo do livro Domain Driven Design", null);

        assertThat(answer.insufficientContext()).isFalse();
        assertThat(answer.citations()).isEmpty();
        assertThat(answer.answer())
                .contains("Visão geral").contains("uma visão geral coesa")
                .contains("Capítulo 1 — Contexto").contains("resumo do capítulo um")
                .contains("Sem conteúdo suficiente"); // capítulo vazio marcado honestamente
        verify(retrieve, never()).retrieve(any());     // não passou pelo RAG top-K
        verify(chat, never()).complete(any(), any());
    }

    @Test
    void summarizeIntentWithoutResolvableBookAsksWhichBook() {
        when(findDocument.listBooks()).thenReturn(List.of("domain-driven-design", "clean-architecture"));

        ChatAnswer answer = useCase.answer("resuma o livro que não existe no acervo", null);

        assertThat(answer.answer()).containsIgnoringCase("diga o nome do livro")
                .contains("domain-driven-design").contains("clean-architecture");
        verify(summarize, never()).execute(any(), anyBoolean());
        verify(chat, never()).complete(any(), any());
    }

    @Test
    void streamingSummarizeEmitsRenderedSummaryWithoutCallingRagModel() {
        when(findDocument.listBooks()).thenReturn(List.of("clean-architecture"));
        when(summarize.execute("clean-architecture", false)).thenReturn(new BookSummary(
                "clean-architecture", "visão geral do livro", List.of(
                new ChapterSummary(0, ChapterKind.CHAPTER, 1, "Cap 1", "resumo um", false))));
        List<String> tokens = new ArrayList<>();

        ChatAnswer answer = useCase.answerStreaming("resuma o livro Clean Architecture", "c1", tokens::add);

        assertThat(tokens).isNotEmpty();
        assertThat(String.join("", tokens)).contains("visão geral do livro").contains("Capítulo 1 — Cap 1");
        assertThat(answer.insufficientContext()).isFalse();
        verify(chat, never()).completeStream(any(), any(), any());
    }

    @Test
    void detectsSummarizeBookIntentHeuristically() {
        assertThat(AnswerQuestionUseCase.isSummarizeBookIntent("resuma o livro X")).isTrue();
        assertThat(AnswerQuestionUseCase.isSummarizeBookIntent("faça um resumo de cada capítulo de Y")).isTrue();
        assertThat(AnswerQuestionUseCase.isSummarizeBookIntent("o que é DDD?")).isFalse();
        assertThat(AnswerQuestionUseCase.isSummarizeBookIntent("quem inventou o agregado?")).isFalse();
    }

    @Test
    void resolvesMostSpecificBookNameAppearingInTheQuestion() {
        List<String> books = List.of("ddd", "domain-driven-design");
        assertThat(AnswerQuestionUseCase.resolveBook("resuma o Domain Driven Design", books))
                .contains("domain-driven-design"); // o nome mais específico vence
        assertThat(AnswerQuestionUseCase.resolveBook("resuma um livro qualquer", books)).isEmpty();
    }
}
