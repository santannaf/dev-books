package santannaf.dev.books.usecases;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import santannaf.dev.books.config.EmbeddingProperties;
import santannaf.dev.books.entities.Chunk;
import santannaf.dev.books.providers.EmbeddingProvider;
import santannaf.dev.books.providers.FindChunksByDocumentProvider;
import santannaf.dev.books.providers.SaveChunkProvider;

class GenerateEmbeddingsUseCaseTest {

    private final FindChunksByDocumentProvider find = mock(FindChunksByDocumentProvider.class);
    private final SaveChunkProvider save = mock(SaveChunkProvider.class);
    private final EmbeddingProvider embed = mock(EmbeddingProvider.class);
    private final GenerateEmbeddingsUseCase useCase =
            new GenerateEmbeddingsUseCase(find, save, embed,
                    new EmbeddingProperties("local", "u", "u", "m", 3, 2));

    private Chunk chunk(UUID id, float[] embedding) {
        return new Chunk(id, UUID.randomUUID(), 0, "h", "content-" + id, null, null, 1, embedding);
    }

    @Test
    void embedsOnlyPendingInBatches() {
        UUID doc = UUID.randomUUID();
        UUID id0 = UUID.randomUUID();
        UUID id1 = UUID.randomUUID();
        UUID id2 = UUID.randomUUID();
        when(find.findByDocument(doc)).thenReturn(List.of(
                chunk(id0, null), chunk(id1, null), chunk(id2, new float[]{9, 9, 9})));
        when(embed.embed(anyList())).thenReturn(List.of(new float[]{1, 2, 3}, new float[]{4, 5, 6}));

        int embedded = useCase.execute(doc);

        assertThat(embedded).isEqualTo(2);
        verify(embed, times(1)).embed(anyList()); // 2 pendentes, batchSize 2 → 1 lote
        verify(save).updateEmbedding(eq(id0), any());
        verify(save).updateEmbedding(eq(id1), any());
        verify(save, never()).updateEmbedding(eq(id2), any());
    }
}
