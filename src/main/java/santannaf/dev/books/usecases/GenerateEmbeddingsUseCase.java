package santannaf.dev.books.usecases;

import jakarta.inject.Named;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import santannaf.dev.books.config.EmbeddingProperties;
import santannaf.dev.books.entities.Chunk;
import santannaf.dev.books.providers.EmbeddingProvider;
import santannaf.dev.books.providers.FindChunksByDocumentProvider;
import santannaf.dev.books.providers.SaveChunkProvider;

/**
 * Gera embeddings dos chunks de um documento via {@link EmbeddingProvider}, em lotes de
 * {@code batchSize}. Idempotente: processa apenas chunks sem vetor (reexecução após falha parcial
 * embeda só o que falta). Retorna quantos chunks foram embeddados nesta execução.
 */
@Named
public class GenerateEmbeddingsUseCase {

    private final FindChunksByDocumentProvider findChunksByDocumentProvider;
    private final SaveChunkProvider saveChunkProvider;
    private final EmbeddingProvider embeddingProvider;
    private final EmbeddingProperties properties;

    public GenerateEmbeddingsUseCase(
            FindChunksByDocumentProvider findChunksByDocumentProvider,
            SaveChunkProvider saveChunkProvider,
            EmbeddingProvider embeddingProvider,
            EmbeddingProperties properties) {
        this.findChunksByDocumentProvider = findChunksByDocumentProvider;
        this.saveChunkProvider = saveChunkProvider;
        this.embeddingProvider = embeddingProvider;
        this.properties = properties;
    }

    public int execute(UUID documentId) {
        List<Chunk> pending = new ArrayList<>();
        for (Chunk chunk : findChunksByDocumentProvider.findByDocument(documentId)) {
            if (chunk.embedding() == null) {
                pending.add(chunk);
            }
        }

        int embedded = 0;
        int batchSize = properties.batchSize();
        for (int start = 0; start < pending.size(); start += batchSize) {
            List<Chunk> batch = pending.subList(start, Math.min(start + batchSize, pending.size()));
            List<String> texts = new ArrayList<>(batch.size());
            for (Chunk chunk : batch) {
                texts.add(chunk.content());
            }
            List<float[]> vectors = embeddingProvider.embed(texts);
            for (int i = 0; i < batch.size(); i++) {
                saveChunkProvider.updateEmbedding(batch.get(i).id(), vectors.get(i));
                embedded++;
            }
        }
        return embedded;
    }
}
