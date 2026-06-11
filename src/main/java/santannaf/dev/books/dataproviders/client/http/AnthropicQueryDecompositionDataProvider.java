package santannaf.dev.books.dataproviders.client.http;

import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import santannaf.dev.books.config.AnthropicProperties;
import santannaf.dev.books.dataproviders.client.http.AnthropicMessagesApi.Message;
import santannaf.dev.books.dataproviders.client.http.AnthropicMessagesApi.MessagesRequest;
import santannaf.dev.books.dataproviders.client.http.AnthropicMessagesApi.MessagesResponse;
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
        this.apiKey = AnthropicMessagesApi.apiKeyFromEnv();
    }

    @Override
    public List<String> decompose(String question, int maxSubQueries) {
        MessagesResponse response;
        try {
            response = AnthropicMessagesApi.postMessages(restClient, apiKey, properties,
                    new MessagesRequest(MODEL, MAX_TOKENS, systemPrompt(maxSubQueries),
                            List.of(new Message("user", question))));
        } catch (RestClientException error) {
            // Falha HTTP (cota/rede) → runtime; o use case cai para single-query (sem vazar a chave).
            throw new IllegalStateException("query decomposition request failed");
        }
        List<String> subs = parseArray(AnthropicMessagesApi.text(response), maxSubQueries);
        return subs.isEmpty() ? List.of(question) : subs;
    }

    private static String systemPrompt(int maxSubQueries) {
        return "Você decompõe uma pergunta de busca em até " + maxSubQueries + " sub-consultas, uma por "
                + "INTENÇÃO distinta (ex.: um conceito e um domínio de aplicação). Cada sub-consulta deve "
                + "ser autônoma e recuperável por busca. Se a pergunta tiver uma única intenção, devolva um "
                + "array com uma só string. Responda APENAS com um array JSON de strings, nada mais.";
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
}
