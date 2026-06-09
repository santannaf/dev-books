package santannaf.dev.books.providers;

import java.util.List;
import java.util.UUID;
import santannaf.dev.books.entities.Chunk;

/** Port: lê os chunks de um documento, ordenados por ordinal. */
public interface FindChunksByDocumentProvider {

    List<Chunk> findByDocument(UUID documentId);
}
