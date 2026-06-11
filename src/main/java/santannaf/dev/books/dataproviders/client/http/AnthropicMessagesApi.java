package santannaf.dev.books.dataproviders.client.http;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import santannaf.dev.books.config.AnthropicProperties;

/**
 * Contrato compartilhado do {@code POST /v1/messages} da Anthropic (sem SDK): tipos do wire, chamada
 * com os headers {@code x-api-key} + {@code anthropic-version} e extração do texto dos content blocks.
 * A chave vem SEMPRE de {@code ANTHROPIC_API_KEY} (env).
 */
final class AnthropicMessagesApi {

    private AnthropicMessagesApi() {
    }

    static String apiKeyFromEnv() {
        String key = System.getenv("ANTHROPIC_API_KEY");
        return key == null ? "" : key;
    }

    /** Envia o request e devolve a resposta crua; erros HTTP propagam como {@link RestClientException}. */
    static MessagesResponse postMessages(RestClient restClient, String apiKey, AnthropicProperties properties,
                                         MessagesRequest request) {
        return restClient.post()
                .uri("/v1/messages")
                .header("x-api-key", apiKey)
                .header("anthropic-version", properties.version())
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .body(MessagesResponse.class);
    }

    /** Concatena os content blocks de texto; resposta nula/sem content → {@code ""}. */
    static String text(MessagesResponse response) {
        if (response == null || response.content() == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (ContentBlock block : response.content()) {
            if ("text".equals(block.type()) && block.text() != null) {
                sb.append(block.text());
            }
        }
        return sb.toString();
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
