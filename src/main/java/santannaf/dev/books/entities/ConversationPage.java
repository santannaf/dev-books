package santannaf.dev.books.entities;

import java.util.List;

/**
 * Uma página de conversas pela paginação keyset (seek): os itens (mais recentes primeiro) e um
 * {@code nextCursor} opaco para a próxima página — {@code null} quando não há mais resultados. Nunca
 * usa OFFSET (regra do projeto: keyset-pagination).
 */
public record ConversationPage(List<ConversationSummary> conversations, String nextCursor) {

    public ConversationPage {
        conversations = conversations == null ? List.of() : List.copyOf(conversations);
    }
}
