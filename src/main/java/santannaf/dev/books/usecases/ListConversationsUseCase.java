package santannaf.dev.books.usecases;

import jakarta.inject.Named;
import santannaf.dev.books.entities.ConversationPage;
import santannaf.dev.books.providers.ListConversationsProvider;

/**
 * Lista conversas por paginação keyset (mais recentes primeiro). Normaliza o {@code limit} a uma
 * faixa segura (evita páginas vazias ou gigantes) e delega o seek ao port. Depende só do port.
 */
@Named
public class ListConversationsUseCase {

    static final int DEFAULT_LIMIT = 20;
    static final int MAX_LIMIT = 100;

    private final ListConversationsProvider listConversationsProvider;

    public ListConversationsUseCase(ListConversationsProvider listConversationsProvider) {
        this.listConversationsProvider = listConversationsProvider;
    }

    public ConversationPage list(String cursor, Integer limit) {
        int resolved = limit == null ? DEFAULT_LIMIT : Math.max(1, Math.min(limit, MAX_LIMIT));
        return listConversationsProvider.list(cursor, resolved);
    }
}
