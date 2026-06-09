package santannaf.dev.books.dataproviders.client.http;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import santannaf.dev.books.config.AnthropicProperties;
import santannaf.dev.books.exceptions.ChatCompletionException;
import santannaf.dev.books.providers.ChatCompletionProvider;
import tools.jackson.databind.json.JsonMapper;

/**
 * Cliente Anthropic via {@link RestClient} (sem SDK, decisão D3): POST /v1/messages com os headers
 * {@code x-api-key} (de ANTHROPIC_API_KEY) e {@code anthropic-version}. Falhas viram
 * {@link ChatCompletionException} sem vazar a chave nem stack trace.
 *
 * <p>O caminho de streaming usa o JDK {@link HttpClient} (não-bufferizante) em vez do
 * {@code RestClient}, cujo {@code SimpleClientHttpRequestFactory} bufferiza a resposta inteira e
 * degradaria o streaming a uma resposta única.
 */
@Service
public class AnthropicChatCompletionDataProvider implements ChatCompletionProvider {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String SAFE_ERROR = "chat completion request failed";

    private final RestClient restClient;
    private final AnthropicProperties properties;
    private final HttpClient httpClient;
    private final String apiKey;

    public AnthropicChatCompletionDataProvider(RestClient anthropicRestClient, AnthropicProperties properties) {
        this.restClient = anthropicRestClient;
        this.properties = properties;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(properties.connectTimeoutMs()))
                .build();
        String key = System.getenv("ANTHROPIC_API_KEY");
        this.apiKey = key == null ? "" : key;
    }

    @Override
    public String complete(String system, String userPrompt) {
        try {
            MessagesResponse response = restClient.post()
                    .uri("/v1/messages")
                    .header("x-api-key", apiKey)
                    .header("anthropic-version", properties.version())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new MessagesRequest(
                            properties.model(),
                            properties.maxTokens(),
                            system,
                            List.of(new Message("user", userPrompt))))
                    .retrieve()
                    .body(MessagesResponse.class);

            if (response == null || response.content() == null) {
                throw new ChatCompletionException("empty response from chat provider");
            }
            StringBuilder text = new StringBuilder();
            for (ContentBlock block : response.content()) {
                if ("text".equals(block.type()) && block.text() != null) {
                    text.append(block.text());
                }
            }
            return text.toString();
        } catch (RestClientException error) {
            throw new ChatCompletionException(SAFE_ERROR);
        }
    }

    @Override
    public StreamResult completeStream(String system, String userPrompt, Consumer<String> onToken) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(properties.baseUrl() + "/v1/messages"))
                .timeout(Duration.ofMillis(properties.readTimeoutMs()))
                .header("x-api-key", apiKey)
                .header("anthropic-version", properties.version())
                .header("content-type", "application/json")
                .header("accept", "text/event-stream")
                .POST(HttpRequest.BodyPublishers.ofString(streamRequestBody(system, userPrompt)))
                .build();

        HttpResponse<Stream<String>> response;
        try {
            response = httpClient.send(request, HttpResponse.BodyHandlers.ofLines());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new ChatCompletionException(SAFE_ERROR);
        } catch (IOException io) {
            throw new ChatCompletionException(SAFE_ERROR);
        }
        if (response.statusCode() / 100 != 2) {
            throw new ChatCompletionException(SAFE_ERROR);
        }

        StringBuilder full = new StringBuilder();
        StringBuilder data = new StringBuilder();
        boolean[] truncated = {false};
        try (Stream<String> lines = response.body()) {
            Iterator<String> it = lines.iterator();
            while (it.hasNext()) {
                String line = it.next();
                if (line.isEmpty()) {
                    if (data.length() > 0) {
                        processEvent(data.toString(), full, onToken, truncated);
                        data.setLength(0);
                    }
                    continue;
                }
                if (line.charAt(0) == ':') {
                    continue; // SSE comment / heartbeat
                }
                if (line.startsWith("data:")) {
                    String chunk = line.substring(5);
                    if (chunk.startsWith(" ")) {
                        chunk = chunk.substring(1);
                    }
                    data.append(chunk);
                }
                // event:/id:/retry: lines are ignored — the data JSON carries its own "type"
            }
            if (data.length() > 0) {
                processEvent(data.toString(), full, onToken, truncated);
            }
        }
        return new StreamResult(full.toString(), truncated[0]);
    }

    private String streamRequestBody(String system, String userPrompt) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", properties.model());
        body.put("max_tokens", properties.maxTokens());
        body.put("stream", true);
        body.put("system", system);
        body.put("messages", List.of(Map.of("role", "user", "content", userPrompt)));
        return JSON.writeValueAsString(body);
    }

    /** Processa um frame SSE da Anthropic; emite texto via onToken; um evento de erro vira exceção. */
    private void processEvent(String json, StringBuilder full, Consumer<String> onToken, boolean[] truncated) {
        Map<?, ?> event;
        try {
            event = JSON.readValue(json, Map.class);
        } catch (RuntimeException malformed) {
            return; // ignora frame não-JSON (ex.: keep-alive textual)
        }
        Object type = event.get("type");
        if ("error".equals(type)) {
            throw new ChatCompletionException(SAFE_ERROR);
        }
        if ("content_block_delta".equals(type) && event.get("delta") instanceof Map<?, ?> delta
                && "text_delta".equals(delta.get("type"))) {
            Object text = delta.get("text");
            if (text != null) {
                String piece = text.toString();
                full.append(piece);
                onToken.accept(piece); // pode lançar se o cliente desconectou — propaga e fecha o stream
            }
        } else if ("message_delta".equals(type) && event.get("delta") instanceof Map<?, ?> stop
                && "max_tokens".equals(stop.get("stop_reason"))) {
            truncated[0] = true; // modelo parou por atingir max_tokens → resposta truncada
        }
    }

    record MessagesRequest(String model, @JsonProperty("max_tokens") int maxTokens, String system,
                           List<Message> messages) {
    }

    record Message(String role, String content) {
    }

    record MessagesResponse(List<ContentBlock> content) {
    }

    record ContentBlock(String type, String text) {
    }
}
