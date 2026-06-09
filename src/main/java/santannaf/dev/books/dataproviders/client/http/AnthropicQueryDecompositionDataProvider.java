package santannaf.dev.books.dataproviders.client.http;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import santannaf.dev.books.config.AnthropicProperties;
import santannaf.dev.books.providers.QueryDecompositionProvider;
import tools.jackson.databind.json.JsonMapper;

/**
 * Decompõe a pergunta em sub-queries por intent via Anthropic Haiku (modelo barato), sem SDK — mesmo
 * padrão HTTP do chat (POST /v1/messages, headers {@code x-api-key} + {@code anthropic-version}).
 * Usa Anthropic (não OpenAI) porque a decomposição é a única chamada LLM do multi-intent e a conta
 * OpenAI pode estar sem cota. O modelo responde como array JSON de strings; resposta/parse inválido →
 * {@code [question]}; erro HTTP propaga (o use case faz fallback para single-query). Só é chamado
 * quando a recuperação multi-intent está habilitada.
 */
@Service
public class AnthropicQueryDecompositionDataProvider implements QueryDecompositionProvider {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String MODEL = "claude-haiku-4-5"; // barato; a decomposição é leve
    private static final int MAX_TOKENS = 256;

    private final RestClient restClient;
    private final AnthropicProperties properties;
    private final String apiKey;

    public AnthropicQueryDecompositionDataProvider(
            RestClient anthropicRestClient, AnthropicProperties properties) {
        this.restClient = anthropicRestClient;
        this.properties = properties;
        String key = System.getenv("ANTHROPIC_API_KEY");
        this.apiKey = key == null ? "" : key;
    }

    @Override
    public List<String> decompose(String question, int maxSubQueries) {
        MessagesResponse response;
        try {
            response = restClient.post()
                    .uri("/v1/messages")
                    .header("x-api-key", apiKey)
                    .header("anthropic-version", properties.version())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new MessagesRequest(MODEL, MAX_TOKENS, systemPrompt(maxSubQueries),
                            List.of(new Message("user", question))))
                    .retrieve()
                    .body(MessagesResponse.class);
        } catch (RestClientException error) {
            // Falha HTTP (cota/rede) → runtime; o use case cai para single-query (sem vazar a chave).
            throw new IllegalStateException("query decomposition request failed");
        }
        List<String> subs = parseArray(text(response), maxSubQueries);
        return subs.isEmpty() ? List.of(question) : subs;
    }

    private static String systemPrompt(int maxSubQueries) {
        return "Você decompõe uma pergunta de busca em até " + maxSubQueries + " sub-consultas, uma por "
                + "INTENÇÃO distinta (ex.: um conceito e um domínio de aplicação). Cada sub-consulta deve "
                + "ser autônoma e recuperável por busca. Se a pergunta tiver uma única intenção, devolva um "
                + "array com uma só string. Responda APENAS com um array JSON de strings, nada mais.";
    }

    private static String text(MessagesResponse response) {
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

    /** Extrai o primeiro array JSON de strings; trunca a maxSubQueries; descarta vazios. Falha → vazio. */
    private List<String> parseArray(String content, int maxSubQueries) {
        int open = content.indexOf('[');
        int close = content.lastIndexOf(']');
        if (open < 0 || close <= open) {
            return List.of();
        }
        try {
            String[] arr = JSON.readValue(content.substring(open, close + 1), String[].class);
            List<String> out = new ArrayList<>();
            for (String value : arr) {
                if (value != null && !value.isBlank()) {
                    out.add(value.trim());
                }
                if (out.size() >= maxSubQueries) {
                    break;
                }
            }
            return out;
        } catch (RuntimeException ignored) {
            return List.of();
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
