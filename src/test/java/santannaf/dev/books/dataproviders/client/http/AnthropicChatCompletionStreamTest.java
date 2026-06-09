package santannaf.dev.books.dataproviders.client.http;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;
import santannaf.dev.books.config.AnthropicProperties;
import santannaf.dev.books.exceptions.ChatCompletionException;
import santannaf.dev.books.providers.ChatCompletionProvider;

/** Exercita o caminho de streaming (JDK HttpClient + SSE bruto) contra um servidor HTTP de stub. */
class AnthropicChatCompletionStreamTest {

    private HttpServer server;

    @AfterEach
    void stop() {
        if (server != null) {
            server.stop(0);
        }
    }

    private AnthropicChatCompletionDataProvider providerFor(int port) {
        AnthropicProperties props = new AnthropicProperties(
                "http://localhost:" + port, "claude-opus-4-8", 1024, "2023-06-01", 2000, 5000, 8);
        return new AnthropicChatCompletionDataProvider(RestClient.create(), props);
    }

    /** Server que devolve 200 text/event-stream com o corpo dado (escrito em dois flushes p/ split). */
    private int startStreaming(String sse) throws IOException {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/v1/messages", exchange -> {
            byte[] body = sse.getBytes(UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/event-stream");
            exchange.sendResponseHeaders(200, 0); // chunked
            try (OutputStream os = exchange.getResponseBody()) {
                int split = Math.min(13, body.length); // corta no meio de uma linha de propósito
                os.write(body, 0, split);
                os.flush();
                os.write(body, split, body.length - split);
                os.flush();
            }
        });
        server.start();
        return server.getAddress().getPort();
    }

    private int startStatus(int status) throws IOException {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/v1/messages", exchange -> {
            exchange.sendResponseHeaders(status, -1);
            exchange.close();
        });
        server.start();
        return server.getAddress().getPort();
    }

    private static String frame(String event, String data) {
        return "event: " + event + "\ndata: " + data + "\n\n";
    }

    @Test
    void streamsTextDeltasInOrderIgnoringThinkingAndReassemblingSplitBytes() throws IOException {
        String sse = frame("message_start", "{\"type\":\"message_start\"}")
                + frame("content_block_delta",
                        "{\"type\":\"content_block_delta\",\"delta\":{\"type\":\"text_delta\",\"text\":\"Olá \"}}")
                + frame("content_block_delta",
                        "{\"type\":\"content_block_delta\",\"delta\":{\"type\":\"thinking_delta\",\"thinking\":\"x\"}}")
                + frame("content_block_delta",
                        "{\"type\":\"content_block_delta\",\"delta\":{\"type\":\"text_delta\",\"text\":\"mundo\"}}")
                + frame("message_stop", "{\"type\":\"message_stop\"}");
        int port = startStreaming(sse);
        List<String> tokens = new ArrayList<>();

        String full = providerFor(port).completeStream("sys", "pergunta", tokens::add).text();

        assertThat(tokens).containsExactly("Olá ", "mundo"); // thinking_delta ignorado
        assertThat(full).isEqualTo("Olá mundo");
    }

    @Test
    void errorEventBecomesChatCompletionException() throws IOException {
        String sse = frame("message_start", "{\"type\":\"message_start\"}")
                + frame("error", "{\"type\":\"error\",\"error\":{\"type\":\"overloaded_error\",\"message\":\"x\"}}");
        int port = startStreaming(sse);

        assertThatThrownBy(() -> providerFor(port).completeStream("s", "p", t -> { }))
                .isInstanceOf(ChatCompletionException.class);
    }

    @Test
    void nonSuccessStatusBecomesChatCompletionException() throws IOException {
        int port = startStatus(500);

        assertThatThrownBy(() -> providerFor(port).completeStream("s", "p", t -> { }))
                .isInstanceOf(ChatCompletionException.class);
    }

    @Test
    void maxTokensStopReasonMarksTruncated() throws IOException {
        String sse = frame("content_block_delta",
                        "{\"type\":\"content_block_delta\",\"delta\":{\"type\":\"text_delta\",\"text\":\"corta\"}}")
                + frame("message_delta",
                        "{\"type\":\"message_delta\",\"delta\":{\"stop_reason\":\"max_tokens\",\"stop_sequence\":null}}")
                + frame("message_stop", "{\"type\":\"message_stop\"}");
        int port = startStreaming(sse);

        ChatCompletionProvider.StreamResult result = providerFor(port).completeStream("s", "p", t -> { });

        assertThat(result.text()).isEqualTo("corta");
        assertThat(result.truncated()).isTrue();
    }

    @Test
    void normalStopReasonIsNotTruncated() throws IOException {
        String sse = frame("content_block_delta",
                        "{\"type\":\"content_block_delta\",\"delta\":{\"type\":\"text_delta\",\"text\":\"ok\"}}")
                + frame("message_delta",
                        "{\"type\":\"message_delta\",\"delta\":{\"stop_reason\":\"end_turn\",\"stop_sequence\":null}}");
        int port = startStreaming(sse);

        assertThat(providerFor(port).completeStream("s", "p", t -> { }).truncated()).isFalse();
    }
}
