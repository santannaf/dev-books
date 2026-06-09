package santannaf.dev.books.providers;

import java.util.List;
import java.util.UUID;
import santannaf.dev.books.entities.Chunk;

/** Port: persiste chunks de um documento (substitui o conjunto) e atualiza embeddings. */
public interface SaveChunkProvider {

    /** Substitui todos os chunks do documento pelos fornecidos (delete + insert). */
    List<Chunk> replaceForDocument(UUID documentId, List<Chunk> chunks);

    /** Grava o vetor de embedding de um chunk (idempotente por chunk). */
    void updateEmbedding(UUID chunkId, float[] embedding);
}
