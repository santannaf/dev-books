package santannaf.dev.books.usecases;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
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

class SummarizeBookUseCaseTest {

    private final FindDocumentProvider findDocument = mock(FindDocumentProvider.class);
    private final ChatCompletionProvider chat = mock(ChatCompletionProvider.class);
    private final SummaryCacheProvider cache = mock(SummaryCacheProvider.class);
    // concurrency 2, minChapterTokens 3, mapMaxTokens 10, foldPartTokens 5 → fold dispara > 10 palavras.
    private final SummarizationProperties properties = new SummarizationProperties(2, 3, 10, 5);
    private final SummarizeBookUseCase useCase =
            new SummarizeBookUseCase(findDocument, chat, cache, properties);

    @BeforeEach
    void defaults() {
        when(cache.findChapterSummaries(any())).thenReturn(Map.of());
        when(cache.findBookOverview(any(), any())).thenReturn(Optional.empty());
        // Respostas do modelo distinguidas pelo conteúdo do prompt (map / fold-parte / fold / reduce).
        when(chat.complete(any(), any())).thenAnswer(invocation -> {
            String userPrompt = (String) invocation.getArgument(1);
            if (userPrompt.contains("Resumos por capítulo")) {
                return "VISAO GERAL";
            }
            if (userPrompt.contains("Resumos parciais")) {
                return "FOLD";
            }
            if (userPrompt.contains("(parte")) {
                return "PART";
            }
            return "MAP";
        });
    }

    private Document book(String name, DocumentChapter... chapters) {
        return new Document(UUID.randomUUID(), name, null, null, "pt-BR", null, List.of(chapters));
    }

    private DocumentChapter chapter(int ordinal, ChapterKind kind, Integer number, String title, String content) {
        return new DocumentChapter(ordinal, kind, number, title, null, null, content);
    }

    @Test
    void coversAllChaptersInBookOrder() {
        Document doc = book("livro",
                chapter(0, ChapterKind.PREFACE, null, "Prefácio", "uma duas tres quatro"),
                chapter(1, ChapterKind.CHAPTER, 1, "Cap 1", "alpha beta gama delta"),
                chapter(2, ChapterKind.CHAPTER, 2, "Cap 2", "um dois tres quatro cinco"));
        when(findDocument.findByBook("livro")).thenReturn(Optional.of(doc));

        BookSummary result = useCase.execute("livro", false);

        assertThat(result.chapters()).extracting(ChapterSummary::ordinal).containsExactly(0, 1, 2);
        assertThat(result.chapters()).extracting(ChapterSummary::insufficient).containsExactly(false, false, false);
        assertThat(result.chapters()).extracting(ChapterSummary::summary).containsExactly("MAP", "MAP", "MAP");
        assertThat(result.overview()).isEqualTo("VISAO GERAL");
        verify(cache, times(3)).saveChapterSummary(eq(doc.id()), anyInt(), any());
        verify(cache).saveBookOverview(eq(doc.id()), any(), eq("VISAO GERAL"));
    }

    @Test
    void foldsAChapterThatExceedsTheTokenBudget() {
        String huge = String.join(" ", Collections.nCopies(24, "palavra")); // 24 > mapMaxTokens(10)
        Document doc = book("livro", chapter(0, ChapterKind.CHAPTER, 1, "Grande", huge));
        when(findDocument.findByBook("livro")).thenReturn(Optional.of(doc));

        BookSummary result = useCase.execute("livro", false);

        assertThat(result.chapters()).hasSize(1);
        assertThat(result.chapters().get(0).summary()).isEqualTo("FOLD"); // re-síntese das partes
        ArgumentCaptor<String> prompts = ArgumentCaptor.forClass(String.class);
        verify(chat, atLeast(2)).complete(any(), prompts.capture());
        assertThat(prompts.getAllValues()).anyMatch(p -> p.contains("(parte 1 de")); // foi por partes
        assertThat(prompts.getAllValues()).anyMatch(p -> p.contains("Resumos parciais")); // e re-sintetizou
    }

    @Test
    void emptyChapterIsHonestlyFlaggedWithoutCallingTheModel() {
        Document doc = book("livro",
                chapter(0, ChapterKind.CHAPTER, 1, "Cheio", "alpha beta gama delta"),
                chapter(1, ChapterKind.CHAPTER, 2, "Vazio", "   "));
        when(findDocument.findByBook("livro")).thenReturn(Optional.of(doc));

        BookSummary result = useCase.execute("livro", false);

        assertThat(result.chapters().get(0).insufficient()).isFalse();
        assertThat(result.chapters().get(1).insufficient()).isTrue();
        assertThat(result.chapters().get(1).summary()).isEqualTo(SummarizeBookUseCase.INSUFFICIENT_CHAPTER);
        // 1 chamada de map (capítulo cheio) + 1 de reduce — o capítulo vazio não chama o modelo.
        verify(chat, times(2)).complete(any(), any());
        verify(cache, times(2)).saveChapterSummary(any(), anyInt(), any()); // ambos cacheados
    }

    @Test
    void allEmptyChaptersYieldHonestOverviewWithoutCallingTheModel() {
        Document doc = book("livro", chapter(0, ChapterKind.CHAPTER, 1, "Vazio", ""));
        when(findDocument.findByBook("livro")).thenReturn(Optional.of(doc));

        BookSummary result = useCase.execute("livro", false);

        assertThat(result.chapters().get(0).insufficient()).isTrue();
        assertThat(result.overview()).isEqualTo(SummarizeBookUseCase.INSUFFICIENT_BOOK);
        verify(chat, never()).complete(any(), any());
        verify(cache).saveBookOverview(eq(doc.id()), any(), eq(SummarizeBookUseCase.INSUFFICIENT_BOOK));
    }

    @Test
    void secondRequestServedFromCacheWithoutCallingTheModel() {
        String content = "alpha beta gama delta";
        Document doc = book("livro", chapter(0, ChapterKind.CHAPTER, 1, "Cap 1", content));
        when(findDocument.findByBook("livro")).thenReturn(Optional.of(doc));
        String hash = ContentHasher.sha256(content);
        when(cache.findChapterSummaries(doc.id()))
                .thenReturn(Map.of(0, new CachedChapterSummary(hash, "CACHED", false)));
        when(cache.findBookOverview(eq(doc.id()), any())).thenReturn(Optional.of("CACHED OVERVIEW"));

        BookSummary result = useCase.execute("livro", false);

        assertThat(result.chapters().get(0).summary()).isEqualTo("CACHED");
        assertThat(result.overview()).isEqualTo("CACHED OVERVIEW");
        verify(chat, never()).complete(any(), any());
        verify(cache, never()).saveChapterSummary(any(), anyInt(), any());
        verify(cache, never()).saveBookOverview(any(), any(), any());
    }

    @Test
    void forceRecomputesIgnoringTheCache() {
        String content = "alpha beta gama delta";
        Document doc = book("livro", chapter(0, ChapterKind.CHAPTER, 1, "Cap 1", content));
        when(findDocument.findByBook("livro")).thenReturn(Optional.of(doc));
        // Mesmo com cache disponível, force ignora a leitura e recomputa.
        when(cache.findChapterSummaries(doc.id()))
                .thenReturn(Map.of(0, new CachedChapterSummary(ContentHasher.sha256(content), "CACHED", false)));

        BookSummary result = useCase.execute("livro", true);

        assertThat(result.chapters().get(0).summary()).isEqualTo("MAP"); // recomputado, não o cache
        verify(cache, never()).findChapterSummaries(any());
        verify(cache, never()).findBookOverview(any(), any());
        verify(cache).saveChapterSummary(eq(doc.id()), eq(0), any());
        verify(cache).saveBookOverview(eq(doc.id()), any(), any());
    }

    @Test
    void missingBookFailsFastWithoutCallingTheModel() {
        when(findDocument.findByBook("inexistente")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.execute("inexistente", false))
                .isInstanceOf(DocumentNotFoundException.class);

        verify(chat, never()).complete(any(), any());
        verify(cache, never()).saveChapterSummary(any(), anyInt(), any());
    }

    @Test
    void streamingEmitsEachChapterAsItIsReady() {
        Document doc = book("livro",
                chapter(0, ChapterKind.PREFACE, null, "Prefácio", "uma duas tres quatro"),
                chapter(1, ChapterKind.CHAPTER, 1, "Cap 1", "alpha beta gama delta"),
                chapter(2, ChapterKind.CHAPTER, 2, "Cap 2", "um dois tres quatro cinco"));
        when(findDocument.findByBook("livro")).thenReturn(Optional.of(doc));
        List<ChapterSummary> emitted = Collections.synchronizedList(new ArrayList<>());

        BookSummary result = useCase.executeStreaming("livro", false, emitted::add);

        assertThat(emitted).hasSize(3);
        assertThat(emitted).extracting(ChapterSummary::ordinal).containsExactlyInAnyOrder(0, 1, 2);
        assertThat(result.chapters()).extracting(ChapterSummary::ordinal).containsExactly(0, 1, 2);
    }

    @Test
    void staleCachedHashTriggersRecompute() {
        String content = "alpha beta gama delta";
        Document doc = book("livro", chapter(0, ChapterKind.CHAPTER, 1, "Cap 1", content));
        when(findDocument.findByBook("livro")).thenReturn(Optional.of(doc));
        // Hash do cache não bate com o conteúdo atual (livro re-ingerido) → recomputa.
        when(cache.findChapterSummaries(doc.id()))
                .thenReturn(Map.of(0, new CachedChapterSummary("hash-antigo", "CACHED", false)));

        BookSummary result = useCase.execute("livro", false);

        assertThat(result.chapters().get(0).summary()).isEqualTo("MAP");
        verify(chat, atLeast(1)).complete(any(), any());
        verify(cache).saveChapterSummary(eq(doc.id()), eq(0),
                org.mockito.ArgumentMatchers.argThat(saved -> saved.contentHash().equals(ContentHasher.sha256(content))));
    }
}
