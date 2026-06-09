package santannaf.dev.books.entrypoint.controller.api;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import santannaf.dev.books.entities.ChatMessage;
import santannaf.dev.books.entities.Citation;
import santannaf.dev.books.entities.Conversation;
import santannaf.dev.books.entities.ConversationPage;
import santannaf.dev.books.entities.ConversationSummary;
import santannaf.dev.books.entities.MessageRole;
import santannaf.dev.books.exceptions.ConversationNotFoundException;
import santannaf.dev.books.usecases.GetConversationUseCase;
import santannaf.dev.books.usecases.ListConversationsUseCase;

/**
 * Slice do {@link ConversationController}: listagem keyset (página + cursor) e load por id (200/404).
 * Usa {@code standaloneSetup} + {@link ApiExceptionHandler} (padrão de teste de controller do projeto).
 */
class ConversationControllerTest {

    private static final OffsetDateTime TS = OffsetDateTime.of(2026, 6, 8, 12, 0, 0, 0, ZoneOffset.UTC);

    private final ListConversationsUseCase listConversationsUseCase = mock(ListConversationsUseCase.class);
    private final GetConversationUseCase getConversationUseCase = mock(GetConversationUseCase.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders
                .standaloneSetup(new ConversationController(listConversationsUseCase, getConversationUseCase))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    @Test
    void listReturnsPageAndNextCursor() throws Exception {
        UUID id = UUID.randomUUID();
        when(listConversationsUseCase.list(isNull(), isNull())).thenReturn(new ConversationPage(
                List.of(new ConversationSummary(id, "O que é DDD?", TS)), "CURSOR-2"));

        mvc.perform(get("/conversations"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.conversations[0].conversationId").value(id.toString()))
                .andExpect(jsonPath("$.conversations[0].title").value("O que é DDD?"))
                .andExpect(jsonPath("$.conversations[0].updatedAt").value(TS.toString()))
                .andExpect(jsonPath("$.nextCursor").value("CURSOR-2"));
    }

    @Test
    void listForwardsCursorAndLimit() throws Exception {
        when(listConversationsUseCase.list(eq("CURSOR-2"), eq(5))).thenReturn(
                new ConversationPage(List.of(), null));

        mvc.perform(get("/conversations").param("cursor", "CURSOR-2").param("limit", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.conversations").isEmpty())
                .andExpect(jsonPath("$.nextCursor").doesNotExist());
    }

    @Test
    void getReturnsConversationWithMessages() throws Exception {
        UUID id = UUID.randomUUID();
        Conversation conversation = new Conversation(id, "O que é DDD?", TS, TS, List.of(
                new ChatMessage(UUID.randomUUID(), MessageRole.USER, "O que é DDD?", List.of(), false, TS),
                new ChatMessage(UUID.randomUUID(), MessageRole.ASSISTANT, "DDD é... [1]",
                        List.of(new Citation(1, "DDD", 42, 0.9)), false, TS)));
        when(getConversationUseCase.get(id.toString())).thenReturn(conversation);

        mvc.perform(get("/conversations/{id}", id.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.conversationId").value(id.toString()))
                .andExpect(jsonPath("$.messages[0].role").value("user"))
                .andExpect(jsonPath("$.messages[1].role").value("assistant"))
                .andExpect(jsonPath("$.messages[1].citations[0].book").value("DDD"))
                .andExpect(jsonPath("$.messages[1].insufficientContext").value(false));
    }

    @Test
    void getMissingConversationReturns404() throws Exception {
        when(getConversationUseCase.get("missing"))
                .thenThrow(new ConversationNotFoundException("conversation not found"));

        mvc.perform(get("/conversations/{id}", "missing"))
                .andExpect(status().isNotFound());
    }
}
