package santannaf.dev.books.entrypoint.controller.api;

import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import santannaf.dev.books.entities.ChatMessage;
import santannaf.dev.books.entities.Conversation;
import santannaf.dev.books.entities.ConversationPage;
import santannaf.dev.books.entrypoint.controller.api.ChatController.CitationDto;
import santannaf.dev.books.usecases.GetConversationUseCase;
import santannaf.dev.books.usecases.ListConversationsUseCase;

/**
 * Leitura de conversas persistidas: lista (keyset) e carrega uma conversa com suas mensagens. Os
 * controllers são finos — só convertem request ↔ DTO e delegam aos use cases. Timestamps trafegam como
 * ISO-8601 (o frontend converte para hora local).
 */
@RestController
public class ConversationController {

    private final ListConversationsUseCase listConversationsUseCase;
    private final GetConversationUseCase getConversationUseCase;

    public ConversationController(ListConversationsUseCase listConversationsUseCase,
                                  GetConversationUseCase getConversationUseCase) {
        this.listConversationsUseCase = listConversationsUseCase;
        this.getConversationUseCase = getConversationUseCase;
    }

    /** Lista conversas (mais recentes primeiro) por keyset; {@code cursor} ausente = primeira página. */
    @GetMapping("/conversations")
    public ConversationsPage list(@RequestParam(required = false) String cursor,
                                  @RequestParam(required = false) Integer limit) {
        ConversationPage page = listConversationsUseCase.list(cursor, limit);
        List<ConversationSummaryDto> items = page.conversations().stream()
                .map(c -> new ConversationSummaryDto(c.id().toString(), c.title(), iso(c.updatedAt())))
                .toList();
        return new ConversationsPage(items, page.nextCursor());
    }

    /** Carrega uma conversa e suas mensagens (ordem cronológica); id inexistente → 404. */
    @GetMapping("/conversations/{id}")
    public ConversationDto get(@PathVariable String id) {
        Conversation conversation = getConversationUseCase.get(id);
        return new ConversationDto(
                conversation.id().toString(),
                conversation.title(),
                iso(conversation.createdAt()),
                iso(conversation.updatedAt()),
                conversation.messages().stream().map(ConversationController::toMessageDto).toList());
    }

    private static MessageDto toMessageDto(ChatMessage message) {
        List<CitationDto> citations = message.citations().stream()
                .map(c -> new CitationDto(c.marker(), c.book(), c.page(), c.score()))
                .toList();
        return new MessageDto(
                message.id().toString(),
                message.role().wire(),
                message.content(),
                citations,
                message.insufficientContext(),
                iso(message.createdAt()));
    }

    private static String iso(OffsetDateTime value) {
        return value == null ? null : value.toString();
    }

    public record ConversationsPage(List<ConversationSummaryDto> conversations, String nextCursor) {
    }

    public record ConversationSummaryDto(String conversationId, String title, String updatedAt) {
    }

    public record ConversationDto(String conversationId, String title, String createdAt, String updatedAt,
                                  List<MessageDto> messages) {
    }

    public record MessageDto(String id, String role, String content, List<CitationDto> citations,
                             boolean insufficientContext, String createdAt) {
    }
}
