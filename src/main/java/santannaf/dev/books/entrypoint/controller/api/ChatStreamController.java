package santannaf.dev.books.entrypoint.controller.api;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import santannaf.dev.books.config.AnthropicProperties;
import santannaf.dev.books.entities.ChatAnswer;
import santannaf.dev.books.entrypoint.controller.api.ChatController.ChatRequest;
import santannaf.dev.books.entrypoint.controller.api.ChatController.CitationDto;
import santannaf.dev.books.usecases.AnswerQuestionUseCase;
import santannaf.dev.books.usecases.SaveChatTurnUseCase;

/**
 * Chat RAG por streaming (SSE). Protocolo: {@code token*} → {@code citations} → {@code done} no
 * sucesso; {@code error} terminal em falha após o início do stream. Pergunta em branco → 400 antes do
 * stream. O caminho não-streaming {@code POST /chat} ({@link ChatController}) permanece inalterado.
 * Ao concluir com sucesso, o turno é persistido de forma durável (apenas no {@code done}).
 */
@RestController
public class ChatStreamController {

    private static final Logger log = LoggerFactory.getLogger(ChatStreamController.class);
    private static final long HEARTBEAT_SECONDS = 15;

    private final AnswerQuestionUseCase answerQuestionUseCase;
    private final SaveChatTurnUseCase saveChatTurnUseCase;
    private final ExecutorService sseExecutor;
    private final ScheduledExecutorService sseHeartbeatScheduler;
    private final long timeoutMs;

    public ChatStreamController(
            AnswerQuestionUseCase answerQuestionUseCase,
            SaveChatTurnUseCase saveChatTurnUseCase,
            ExecutorService sseExecutor,
            ScheduledExecutorService sseHeartbeatScheduler,
            AnthropicProperties properties) {
        this.answerQuestionUseCase = answerQuestionUseCase;
        this.saveChatTurnUseCase = saveChatTurnUseCase;
        this.sseExecutor = sseExecutor;
        this.sseHeartbeatScheduler = sseHeartbeatScheduler;
        // Teto de vida do stream no servidor: cobre recuperação (embedding na GPU + rerank, que sob
        // contenção pode esperar) + geração completa até max_tokens. Bem acima do readTimeout do
        // provider; o heartbeat de 15s mantém a conexão viva nesse intervalo.
        this.timeoutMs = properties.readTimeoutMs() + 240_000L;
    }

    @PostMapping("/chat/stream")
    public SseEmitter chatStream(@RequestBody(required = false) ChatRequest request, HttpServletResponse response) {
        if (request == null || request.question() == null || request.question().isBlank()) {
            throw new IllegalArgumentException("question is required"); // 400 antes de abrir o stream
        }
        response.setHeader("Cache-Control", "no-cache, no-transform");
        response.setHeader("X-Accel-Buffering", "no");

        String question = request.question();
        String conversationId = request.conversationId();
        SseEmitter emitter = new SseEmitter(timeoutMs);

        ScheduledFuture<?> heartbeat = sseHeartbeatScheduler.scheduleAtFixedRate(
                () -> heartbeat(emitter), HEARTBEAT_SECONDS, HEARTBEAT_SECONDS, TimeUnit.SECONDS);
        emitter.onCompletion(() -> heartbeat.cancel(true));
        emitter.onError(error -> heartbeat.cancel(true));
        emitter.onTimeout(() -> {
            heartbeat.cancel(true);
            emitter.complete();
        });

        sseExecutor.execute(() -> {
            try {
                ChatAnswer answer = answerQuestionUseCase.answerStreaming(question, conversationId,
                        token -> send(emitter, "token", new TokenData(token)));
                send(emitter, "citations", new CitationsData(answer.citations().stream()
                        .map(c -> new CitationDto(c.marker(), c.book(), c.page(), c.score()))
                        .toList()));
                // Persiste o turno SÓ aqui (done bem-sucedido): texto completo + citações. Nunca em
                // error/abort (esses caminhos não chegam a esta linha).
                String resolvedId = persistTurnQuietly(conversationId, question, answer);
                send(emitter, "done", new DoneData(resolvedId, answer.insufficientContext(), answer.truncated()));
                emitter.complete();
            } catch (ClientGoneException gone) {
                emitter.complete(); // cliente desconectou — nada a enviar
            } catch (RuntimeException failure) {
                // Causa real fica no log do servidor (pode ser recuperação/embedding, não só geração);
                // ao cliente vai uma mensagem genérica, sem vazar a chave nem stack trace.
                log.warn("chat stream failed (questionLength={})", question.length(), failure);
                sendQuietly(emitter, "error", new ErrorData("chat completion request failed"));
                emitter.complete();
            } finally {
                heartbeat.cancel(true);
            }
        });

        return emitter;
    }

    /**
     * Grava o turno concluído e devolve o {@code conversationId} usado (novo quando ausente). É
     * best-effort: o stream já entregou a resposta completa, então uma falha tardia de persistência é
     * logada e degrada (ecoa um id estável) em vez de virar um frame {@code error} pós-resposta.
     */
    private String persistTurnQuietly(String conversationId, String question, ChatAnswer answer) {
        // Resolve o id UMA vez: o done ecoa exatamente este id, com ou sem falha de gravação (estável).
        String resolvedId = saveChatTurnUseCase.resolveConversationId(conversationId);
        try {
            saveChatTurnUseCase.saveWithId(resolvedId, question, answer.answer(),
                    answer.citations(), answer.insufficientContext());
        } catch (RuntimeException persistError) {
            log.warn("failed to persist streamed chat turn (questionLength={})", question.length(), persistError);
        }
        return resolvedId;
    }

    private void send(SseEmitter emitter, String name, Object data) {
        try {
            emitter.send(SseEmitter.event().name(name).data(data, MediaType.APPLICATION_JSON));
        } catch (IOException | IllegalStateException terminal) {
            // IOException = cliente desconectou; IllegalStateException = emitter já completou (timeout/erro).
            // Nos dois casos o stream acabou: encerra quieto (ClientGone), sem logar falha nem tentar
            // enviar mais frames num emitter morto.
            throw new ClientGoneException();
        }
    }

    private void sendQuietly(SseEmitter emitter, String name, Object data) {
        try {
            emitter.send(SseEmitter.event().name(name).data(data, MediaType.APPLICATION_JSON));
        } catch (IOException | RuntimeException ignored) {
            // best-effort terminal frame; client may already be gone
        }
    }

    private void heartbeat(SseEmitter emitter) {
        try {
            emitter.send(SseEmitter.event().comment("ping"));
        } catch (IOException | RuntimeException ignored) {
            // disconnect is handled on the next data send
        }
    }

    record TokenData(String text) {
    }

    record CitationsData(List<CitationDto> citations) {
    }

    record DoneData(String conversationId, boolean insufficientContext, boolean truncated) {
    }

    record ErrorData(String message) {
    }

    private static final class ClientGoneException extends RuntimeException {
    }
}
