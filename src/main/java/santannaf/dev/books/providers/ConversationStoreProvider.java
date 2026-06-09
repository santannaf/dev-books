package santannaf.dev.books.providers;

import java.util.List;
import santannaf.dev.books.entities.ChatMessage;
import santannaf.dev.books.entities.Citation;

/**
 * Port: persistência durável de uma conversa por {@code conversationId}.
 *
 * Implementado em {@code dataproviders/repository/postgres} (Spring Data JDBC, sem JPA). O use case de
 * chat depende deste contrato, nunca da implementação concreta. {@code append} faz upsert da conversa
 * no 1º turno (derivando o título da pergunta) e grava as mensagens {@code user}+{@code assistant}.
 */
public interface ConversationStoreProvider {

    /**
     * Anexa um turno completo à conversa (criando-a no 1º turno). Grava a pergunta do usuário e a
     * resposta do assistente (com citações e a flag de contexto insuficiente) e toca {@code updated_at}.
     *
     * @param conversationId UUID (string) da conversa; o use case garante um id válido
     */
    void append(String conversationId, String userQuestion, String assistantAnswer,
                List<Citation> citations, boolean insufficientContext);

    /** Histórico da conversa em ordem cronológica de criação (vazio se a conversa não existir). */
    List<ChatMessage> history(String conversationId);
}
