package santannaf.dev.books.usecases;

import jakarta.inject.Named;
import java.util.List;
import java.util.UUID;
import santannaf.dev.books.entities.Citation;
import santannaf.dev.books.providers.ConversationStoreProvider;

/**
 * Persiste um turno de chat (pergunta + resposta + citações + flag de contexto insuficiente) de forma
 * durável. Cria a conversa quando o {@code conversationId} está ausente/ inválido e devolve o id
 * resultante para o controller ecoar. Idempotente quanto ao {@code conversationId}: o mesmo id apenas
 * anexa o novo turno (o upsert da conversa vive no dataprovider). Depende só do port.
 */
@Named
public class SaveChatTurnUseCase {

    private final ConversationStoreProvider conversationStore;

    public SaveChatTurnUseCase(ConversationStoreProvider conversationStore) {
        this.conversationStore = conversationStore;
    }

    /**
     * Anexa o turno à conversa, criando-a se necessário, e retorna o {@code conversationId} usado
     * (novo quando ausente/ inválido).
     */
    public String save(String conversationId, String question, String answer,
                       List<Citation> citations, boolean insufficientContext) {
        String resolvedId = resolveConversationId(conversationId);
        saveWithId(resolvedId, question, answer, citations, insufficientContext);
        return resolvedId;
    }

    /**
     * Persiste o turno num {@code conversationId} JÁ resolvido (UUID válido). Útil para o streaming
     * resolver o id UMA vez e ecoar o MESMO id no {@code done} mesmo se a gravação degradar — sem
     * re-cunhar um id diferente. Não re-resolve (o chamador garante um id válido).
     */
    public void saveWithId(String resolvedConversationId, String question, String answer,
                           List<Citation> citations, boolean insufficientContext) {
        conversationStore.append(resolvedConversationId, question, answer,
                citations == null ? List.of() : citations, insufficientContext);
    }

    /**
     * Garante um {@code conversationId} válido (UUID): reusa o do cliente quando válido, senão cunha um
     * novo. Útil para o streaming ecoar um id estável mesmo se a gravação degradar.
     */
    public String resolveConversationId(String conversationId) {
        if (conversationId == null || conversationId.isBlank()) {
            return UUID.randomUUID().toString();
        }
        try {
            return UUID.fromString(conversationId.trim()).toString();
        } catch (IllegalArgumentException notAUuid) {
            return UUID.randomUUID().toString(); // id legado/ não-UUID → cunha um novo (cliente adota no eco)
        }
    }
}
