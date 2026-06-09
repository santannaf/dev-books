package santannaf.dev.books.entities;

import java.util.UUID;

/**
 * Um pedaço recuperável de um {@link Document}, derivado de um capítulo.
 * {@code id} é nulo até persistir; {@code embedding} é nulo até a geração de embeddings.
 */
public record Chunk(
        UUID id,
        UUID documentId,
        int ordinal,
        String heading,
        String content,
        Integer pageFrom,
        Integer pageTo,
        int tokenCount,
        float[] embedding) {

    public Chunk withId(UUID newId) {
        return new Chunk(newId, documentId, ordinal, heading, content, pageFrom, pageTo, tokenCount, embedding);
    }

    public Chunk withEmbedding(float[] vector) {
        return new Chunk(id, documentId, ordinal, heading, content, pageFrom, pageTo, tokenCount, vector);
    }
}
