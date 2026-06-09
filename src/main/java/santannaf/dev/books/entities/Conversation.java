package santannaf.dev.books.entities;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Conversa durável: identidade (o {@code conversationId} cunhado no cliente), título derivado da 1ª
 * pergunta, timestamps e — ao carregar — suas mensagens em ordem cronológica.
 */
public record Conversation(
        UUID id,
        String title,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        List<ChatMessage> messages) {

    public Conversation {
        messages = messages == null ? List.of() : List.copyOf(messages);
    }
}
