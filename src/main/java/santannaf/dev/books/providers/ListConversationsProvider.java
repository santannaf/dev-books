package santannaf.dev.books.providers;

import santannaf.dev.books.entities.ConversationPage;

/**
 * Port: listagem de conversas por paginação keyset (seek), mais recentes primeiro.
 *
 * O {@code cursor} é opaco (null/vazio = primeira página); a implementação faz o seek por
 * {@code (updated_at, id)} — nunca OFFSET — e devolve um {@code nextCursor} quando há mais resultados.
 */
public interface ListConversationsProvider {

    ConversationPage list(String cursor, int limit);
}
