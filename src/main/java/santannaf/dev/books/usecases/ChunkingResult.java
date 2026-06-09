package santannaf.dev.books.usecases;

import java.util.UUID;

/** Resultado do chunking de um documento. */
public record ChunkingResult(UUID documentId, int chunkCount) {
}
