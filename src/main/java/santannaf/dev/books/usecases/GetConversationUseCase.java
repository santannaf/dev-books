package santannaf.dev.books.usecases;

import jakarta.inject.Named;
import santannaf.dev.books.entities.Conversation;
import santannaf.dev.books.exceptions.ConversationNotFoundException;
import santannaf.dev.books.providers.GetConversationProvider;

/**
 * Carrega uma conversa com suas mensagens (ordem cronológica). Um id inexistente (ou nem UUID) lança
 * {@link ConversationNotFoundException}, mapeado a 404 no entrypoint. Depende só do port.
 */
@Named
public class GetConversationUseCase {

    private final GetConversationProvider getConversationProvider;

    public GetConversationUseCase(GetConversationProvider getConversationProvider) {
        this.getConversationProvider = getConversationProvider;
    }

    public Conversation get(String conversationId) {
        return getConversationProvider.find(conversationId)
                .orElseThrow(() -> new ConversationNotFoundException("conversation not found"));
    }
}
