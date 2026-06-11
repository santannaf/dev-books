package santannaf.dev.books.entrypoint.controller.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import santannaf.dev.books.config.AnthropicProperties;
import santannaf.dev.books.entities.ChatAnswer;
import santannaf.dev.books.entities.Citation;
import santannaf.dev.books.exceptions.ChatCompletionException;
import santannaf.dev.books.usecases.AnswerQuestionUseCase;
import santannaf.dev.books.usecases.SaveChatTurnUseCase;

/**
 * Contrato SSE do chat: {@code token*} → {@code citations} → {@code done} no sucesso; {@code error}
 * terminal em falha; pergunta em branco → 400 antes do stream. O executor same-thread roda o pipeline
 * dentro do próprio request, tornando o teste determinístico (o {@code SseEmitter} bufferiza frames
 * enviados antes da inicialização e os descarrega na resposta).
 */
class ChatStreamControllerTest {

    private static final String CONVERSATION_ID = "11111111-1111-1111-1111-111111111111";

    private final AnswerQuestionUseCase useCase = mock(AnswerQuestionUseCase.class);
    private final SaveChatTurnUseCase saveChatTurnUseCase = mock(SaveChatTurnUseCase.class);
    private final ScheduledExecutorService heartbeatScheduler = mock(ScheduledExecutorService.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        when(heartbeatScheduler.scheduleAtFixedRate(any(), anyLong(), anyLong(), any()))
                .thenAnswer(invocation -> mock(ScheduledFuture.class));
        when(saveChatTurnUseCase.resolveConversationId(any())).thenReturn(CONVERSATION_ID);
        mvc = MockMvcBuilders
                .standaloneSetup(new ChatStreamController(useCase, saveChatTurnUseCase, directExecutor(),
                        heartbeatScheduler, new AnthropicProperties(null, null, null, null, null, null, null)))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    @Test
    void streamsTokensCitationsAndDoneAndPersistsTheTurn() throws Exception {
        when(useCase.answerStreaming(eq("o que é DDD?"), eq("abc"), any())).thenAnswer(invocation -> {
            Consumer<String> onToken = invocation.getArgument(2);
            onToken.accept("DDD é... ");
            onToken.accept("[1]");
            return new ChatAnswer("DDD é... [1]", List.of(new Citation(1, "Livro", 42, 0.9)), false);
        });

        String body = mvc.perform(post("/chat/stream").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"o que é DDD?\",\"conversationId\":\"abc\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        assertThat(body)
                .contains("event:token").contains("DDD é...")
                .contains("event:citations").contains("\"book\":\"Livro\"").contains("\"page\":42")
                .contains("event:done").contains("\"conversationId\":\"" + CONVERSATION_ID + "\"")
                .contains("\"insufficientContext\":false");
        // Persistência durável acontece SÓ no done, com o id resolvido uma única vez (eco estável).
        verify(saveChatTurnUseCase).saveWithId(eq(CONVERSATION_ID), eq("o que é DDD?"), eq("DDD é... [1]"),
                eq(List.of(new Citation(1, "Livro", 42, 0.9))), eq(false));
    }

    @Test
    void blankQuestionReturns400BeforeOpeningTheStream() throws Exception {
        mvc.perform(post("/chat/stream").contentType(MediaType.APPLICATION_JSON).content("{\"question\":\"  \"}"))
                .andExpect(status().isBadRequest());

        verify(saveChatTurnUseCase, never()).saveWithId(any(), any(), any(), any(), anyBoolean());
    }

    @Test
    void insufficientContextStreamsDoneWithFlagAndPersists() throws Exception {
        when(useCase.answerStreaming(eq("algo obscuro"), any(), any()))
                .thenReturn(new ChatAnswer("Não sei...", List.of(), true));

        String body = mvc.perform(post("/chat/stream").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"algo obscuro\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        assertThat(body).contains("event:done").contains("\"insufficientContext\":true");
        // O turno "não sei" também é persistido (o histórico reflete o que o usuário viu).
        verify(saveChatTurnUseCase).saveWithId(eq(CONVERSATION_ID), eq("algo obscuro"), eq("Não sei..."),
                eq(List.of()), eq(true));
    }

    @Test
    void providerFailureStreamsTerminalErrorAndDoesNotPersist() throws Exception {
        when(useCase.answerStreaming(any(), any(), any()))
                .thenThrow(new ChatCompletionException("chat completion request failed"));

        String body = mvc.perform(post("/chat/stream").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"q\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        assertThat(body).contains("event:error").contains("chat completion request failed")
                .doesNotContain("event:done");
        verify(saveChatTurnUseCase, never()).saveWithId(any(), any(), any(), any(), anyBoolean());
    }

    /** Executor same-thread: o trabalho submetido roda imediatamente no chamador. */
    private static ExecutorService directExecutor() {
        return new AbstractExecutorService() {
            @Override
            public void execute(Runnable command) {
                command.run();
            }

            @Override
            public void shutdown() {
            }

            @Override
            public List<Runnable> shutdownNow() {
                return List.of();
            }

            @Override
            public boolean isShutdown() {
                return false;
            }

            @Override
            public boolean isTerminated() {
                return false;
            }

            @Override
            public boolean awaitTermination(long timeout, TimeUnit unit) {
                return false;
            }
        };
    }
}
