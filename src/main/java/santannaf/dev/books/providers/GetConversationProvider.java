package santannaf.dev.books.providers;

import java.util.Optional;
import santannaf.dev.books.entities.Conversation;

/**
 * Port: carrega uma conversa e suas mensagens (ordem cronológica) por id.
 *
 * Retorna {@code Optional.empty()} quando o id não corresponde a nenhuma conversa (ou nem é um UUID),
 * deixando a decisão de 404 para a camada de use case/entrypoint.
 */
public interface GetConversationProvider {

    Optional<Conversation> find(String conversationId);
}
