package santannaf.dev.books.entities;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Item da listagem de conversas (keyset): o mínimo para a lista — id, título e última atualização. */
public record ConversationSummary(UUID id, String title, OffsetDateTime updatedAt) {
}
