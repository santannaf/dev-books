package santannaf.dev.books.entrypoint.controller.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import santannaf.dev.books.AbstractPostgresIT;
import santannaf.dev.books.entities.ChatAnswer;
import santannaf.dev.books.entities.Citation;
import santannaf.dev.books.exceptions.ChatCompletionException;
import santannaf.dev.books.usecases.AnswerQuestionUseCase;
import santannaf.dev.books.usecases.SaveChatTurnUseCase;

/** Integração do endpoint SSE contra um servidor real, com o use case mockado. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ChatStreamControllerIT extends AbstractPostgresIT {

    private static final String STUB_ID = "11111111-1111-1111-1111-111111111111";

    @MockitoBean
    AnswerQuestionUseCase answerQuestionUseCase;

    @MockitoBean
    SaveChatTurnUseCase saveChatTurnUseCase;

    @LocalServerPort
    int port;

    private final HttpClient http = HttpClient.newHttpClient();

    private HttpResponse<String> postStream(String json) throws Exception {
        return http.send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/chat/stream"))
                        .header("content-type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(json))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void streamsTokenThenCitationsThenDoneAndPersistsTurn() throws Exception {
        when(answerQuestionUseCase.answerStreaming(eq("q"), any(), any())).thenAnswer(invocation -> {
            Consumer<String> onToken = invocation.getArgument(2);
            onToken.accept("Olá");
            return new ChatAnswer("Olá [1]", List.of(new Citation(1, "Livro", 42, 0.9)), false);
        });
        when(saveChatTurnUseCase.resolveConversationId(any())).thenReturn(STUB_ID);

        HttpResponse<String> response = postStream("{\"question\":\"q\",\"conversationId\":\"" + STUB_ID + "\"}");
        String body = response.body();

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("content-type").orElse("")).contains("text/event-stream");
        assertThat(body).contains("\"text\":\"Olá\"").contains("\"citations\":[{\"marker\":1")
                .contains("\"book\":\"Livro\"").contains("\"conversationId\":\"" + STUB_ID + "\"")
                .contains("\"insufficientContext\":false");
        assertThat(body.indexOf("\"text\":\"Olá\"")).isLessThan(body.indexOf("\"citations\""));
        assertThat(body.indexOf("\"citations\"")).isLessThan(body.indexOf("\"conversationId\""));

        // Persistiu o turno no done bem-sucedido (texto acumulado + citações), com o id resolvido.
        verify(saveChatTurnUseCase).saveWithId(eq(STUB_ID), eq("q"), eq("Olá [1]"),
                eq(List.of(new Citation(1, "Livro", 42, 0.9))), eq(false));
    }

    @Test
    void blankQuestionReturns400BeforeStream() throws Exception {
        HttpResponse<String> response = postStream("{\"question\":\"   \"}");
        assertThat(response.statusCode()).isEqualTo(400);
        verify(saveChatTurnUseCase, never()).saveWithId(any(), any(), any(), any(), anyBoolean());
    }

    @Test
    void insufficientContextDoneCarriesFlag() throws Exception {
        when(answerQuestionUseCase.answerStreaming(any(), any(), any())).thenAnswer(invocation -> {
            Consumer<String> onToken = invocation.getArgument(2);
            onToken.accept("Não sei: sem trechos.");
            return new ChatAnswer("Não sei: sem trechos.", List.of(), true);
        });
        when(saveChatTurnUseCase.resolveConversationId(any())).thenReturn(STUB_ID);

        String body = postStream("{\"question\":\"algo obscuro\"}").body();

        assertThat(body).contains("\"insufficientContext\":true");
        // O turno "não sei" também é persistido.
        verify(saveChatTurnUseCase).saveWithId(eq(STUB_ID), eq("algo obscuro"), eq("Não sei: sem trechos."),
                anyList(), eq(true));
    }

    @Test
    void providerFailureEmitsErrorFrameWithoutLeakingKeyAndDoesNotPersist() throws Exception {
        when(answerQuestionUseCase.answerStreaming(any(), any(), any()))
                .thenThrow(new ChatCompletionException("chat completion request failed"));

        String body = postStream("{\"question\":\"q\"}").body();

        assertThat(body).contains("\"message\":\"chat completion request failed\"").doesNotContain("sk-");
        // Falha (event: error) NÃO persiste turno parcial — gravação só no done bem-sucedido.
        verify(saveChatTurnUseCase, never()).saveWithId(any(), any(), any(), any(), anyBoolean());
    }

    @Test
    void doneFrameCarriesTruncatedFlag() throws Exception {
        when(answerQuestionUseCase.answerStreaming(any(), any(), any())).thenAnswer(invocation -> {
            Consumer<String> onToken = invocation.getArgument(2);
            onToken.accept("resposta cortada");
            return new ChatAnswer("resposta cortada", List.of(), false, true);
        });
        when(saveChatTurnUseCase.resolveConversationId(any())).thenReturn(STUB_ID);

        String body = postStream("{\"question\":\"q\"}").body();

        assertThat(body).contains("\"truncated\":true");
    }
}
