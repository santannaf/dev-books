package santannaf.dev.books.usecases;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import santannaf.dev.books.config.SearchProperties;
import santannaf.dev.books.entities.SearchCandidate;
import santannaf.dev.books.entities.SearchFilters;
import santannaf.dev.books.providers.EmbeddingProvider;
import santannaf.dev.books.providers.QueryDecompositionProvider;

class MultiIntentRetrievalUseCaseTest {

    private final HybridSearchUseCase hybrid = mock(HybridSearchUseCase.class);
    private final QueryDecompositionProvider decomposition = mock(QueryDecompositionProvider.class);
    private final EmbeddingProvider embedding = mock(EmbeddingProvider.class);

    private SearchCandidate candidate(String book) {
        return new SearchCandidate(UUID.randomUUID(), book, 1, book + " text", 0.5);
    }

    private MultiIntentRetrievalUseCase useCase(boolean enabled) {
        SearchProperties props =
                new SearchProperties(50, 50, 60, 20, true, "gpt-4o-mini", 10, 50, enabled, 3, 0.6);
        return new MultiIntentRetrievalUseCase(hybrid, decomposition, embedding, props);
    }

    @Test
    void disabledDelegatesToSingleQuery() {
        SearchCandidate c = candidate("spring");
        when(hybrid.search(eq("q"), anyInt(), any())).thenReturn(List.of(c));
        assertThat(useCase(false).search("q", 5, SearchFilters.none())).containsExactly(c);
        verify(decomposition, never()).decompose(any(), anyInt());
    }

    @Test
    void singleIntentDecompositionFallsBackToSingleQuery() {
        when(decomposition.decompose(eq("q"), anyInt())).thenReturn(List.of("q"));
        SearchCandidate c = candidate("spring");
        when(hybrid.search(eq("q"), anyInt(), any())).thenReturn(List.of(c));
        assertThat(useCase(true).search("q", 5, SearchFilters.none())).containsExactly(c);
    }

    @Test
    void multiIntentFusesBothSubQueries() {
        when(decomposition.decompose(any(), anyInt())).thenReturn(List.of("ddd", "ordens"));
        SearchCandidate ddd = candidate("Learning DDD");
        SearchCandidate spring = candidate("Reactive Spring");
        when(hybrid.search(eq("ddd"), anyInt(), any())).thenReturn(List.of(ddd));
        when(hybrid.search(eq("ordens"), anyInt(), any())).thenReturn(List.of(spring));
        // poucos candidatos (<= topK) → MMR não roda; retorna a fusão com ambos os intents
        List<SearchCandidate> out = useCase(true).search("q", 5, SearchFilters.none());
        assertThat(out).extracting(SearchCandidate::book).contains("Learning DDD", "Reactive Spring");
    }

    @Test
    void decompositionFailureFallsBackToSingleQuery() {
        when(decomposition.decompose(any(), anyInt())).thenThrow(new RuntimeException("llm down"));
        SearchCandidate c = candidate("spring");
        when(hybrid.search(eq("q"), anyInt(), any())).thenReturn(List.of(c));
        assertThat(useCase(true).search("q", 5, SearchFilters.none())).containsExactly(c);
    }
}
