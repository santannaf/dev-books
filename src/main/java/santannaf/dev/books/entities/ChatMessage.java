package santannaf.dev.books.entities;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Uma mensagem persistida de uma conversa: papel ({@code user}/{@code assistant}), conteúdo, as
 * citações da resposta (vazio na pergunta do usuário), a flag de contexto insuficiente (o "não sei")
 * e o instante de criação. Carregada em ordem cronológica ao reabrir a conversa.
 */
public record ChatMessage(
        UUID id,
        MessageRole role,
        String content,
        List<Citation> citations,
        boolean insufficientContext,
        OffsetDateTime createdAt) {

    public ChatMessage {
        citations = citations == null ? List.of() : List.copyOf(citations);
    }
}
