package santannaf.dev.books.usecases;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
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
import santannaf.dev.books.providers.LexicalSearchProvider;
import santannaf.dev.books.providers.RerankProvider;
import santannaf.dev.books.providers.VectorSearchProvider;

class HybridSearchUseCaseTest {

    private final EmbeddingProvider embedding = mock(EmbeddingProvider.class);
    private final VectorSearchProvider vector = mock(VectorSearchProvider.class);
    private final LexicalSearchProvider lexical = mock(LexicalSearchProvider.class);
    private final RerankProvider rerank = mock(RerankProvider.class);

    private final UUID c1 = UUID.randomUUID();
    private final UUID c2 = UUID.randomUUID();

    private SearchCandidate candidate(UUID id) {
        return new SearchCandidate(id, "book", 1, "text", 0.5);
    }

    private HybridSearchUseCase useCase(boolean rerankEnabled) {
        SearchProperties props = new SearchProperties(50, 50, 60, 20, rerankEnabled, "gpt-4o-mini", 10, 50, false, 3, 0.6);
        return new HybridSearchUseCase(embedding, vector, lexical, rerank, props);
    }

    @Test
    void happyPathEmbedsSearchesFusesReranksTruncates() {
        when(embedding.embed(anyList())).thenReturn(List.of(new float[]{1, 0, 0}));
        when(vector.search(any(), anyInt(), any())).thenReturn(List.of(candidate(c1), candidate(c2)));
        when(lexical.search(eq("q"), anyInt(), any())).thenReturn(List.of(candidate(c2)));
        when(rerank.rerank(eq("q"), anyList())).thenReturn(List.of(candidate(c2), candidate(c1)));

        List<SearchCandidate> result = useCase(true).search("q", 1, SearchFilters.none());

        assertThat(result).hasSize(1);
        assertThat(result.get(0).chunkId()).isEqualTo(c2);
        verify(rerank).rerank(eq("q"), anyList());
    }

    @Test
    void skipsRerankWhenDisabled() {
        when(embedding.embed(anyList())).thenReturn(List.of(new float[]{1, 0, 0}));
        when(vector.search(any(), anyInt(), any())).thenReturn(List.of(candidate(c1), candidate(c2)));
        when(lexical.search(any(), anyInt(), any())).thenReturn(List.of());

        List<SearchCandidate> result = useCase(false).search("q", 10, SearchFilters.none());

        assertThat(result).isNotEmpty();
        verify(rerank, never()).rerank(any(), anyList());
    }

    @Test
    void fallsBackToRrfWhenRerankFails() {
        when(embedding.embed(anyList())).thenReturn(List.of(new float[]{1, 0, 0}));
        when(vector.search(any(), anyInt(), any())).thenReturn(List.of(candidate(c1), candidate(c2)));
        when(lexical.search(any(), anyInt(), any())).thenReturn(List.of(candidate(c2)));
        when(rerank.rerank(any(), anyList())).thenThrow(new RuntimeException("rerank down"));

        List<SearchCandidate> result = useCase(true).search("q", 10, SearchFilters.none());

        assertThat(result).isNotEmpty(); // não falha; usa a ordem do RRF
    }

    @Test
    void degradesToLexicalWhenQueryEmbeddingFails() {
        when(embedding.embed(anyList())).thenThrow(new RuntimeException("embedding service down"));
        when(lexical.search(any(), anyInt(), any())).thenReturn(List.of(candidate(c1)));

        List<SearchCandidate> result = useCase(false).search("q", 10, SearchFilters.none());

        assertThat(result).extracting(SearchCandidate::chunkId).contains(c1); // só lexical
        verify(vector, never()).search(any(), anyInt(), any()); // KNN não roda quando o embed falha
    }
}
