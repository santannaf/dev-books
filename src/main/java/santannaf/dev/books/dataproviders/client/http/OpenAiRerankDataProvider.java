package santannaf.dev.books.dataproviders.client.http;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import santannaf.dev.books.config.SearchProperties;
import santannaf.dev.books.entities.SearchCandidate;
import santannaf.dev.books.providers.RerankProvider;

/**
 * LLM-reranker via OpenAI (a OpenAI não tem cross-encoder dedicado): uma chamada ao chat model
 * (`gpt-4o-mini`) que recebe a query + trechos numerados e devolve a ordem por relevância.
 * Resposta inválida → mantém a ordem de entrada (RRF); erro HTTP propaga (use case faz fallback).
 */
@Service
public class OpenAiRerankDataProvider implements RerankProvider {

    private static final Pattern INTEGER = Pattern.compile("\\d+");
    private static final int MAX_PASSAGE_CHARS = 600;

    private final RestClient restClient;
    private final SearchProperties properties;

    public OpenAiRerankDataProvider(RestClient openAiRestClient, SearchProperties properties) {
        this.restClient = openAiRestClient;
        this.properties = properties;
    }

    @Override
    public List<SearchCandidate> rerank(String query, List<SearchCandidate> candidates) {
        if (candidates.size() <= 1) {
            return candidates;
        }

        ChatResponse response = restClient.post()
                .uri("/chat/completions")
                .contentType(MediaType.APPLICATION_JSON)
                .body(new ChatRequest(properties.rerankModel(), List.of(
                        new Message("system", systemPrompt()),
                        new Message("user", userPrompt(query, candidates))), 0))
                .retrieve()
                .body(ChatResponse.class);

        List<Integer> order = parseOrder(content(response), candidates.size());
        if (order.isEmpty()) {
            return candidates; // resposta inválida → mantém a ordem do RRF
        }

        List<SearchCandidate> reranked = new ArrayList<>(candidates.size());
        for (int index : order) {
            reranked.add(candidates.get(index));
        }
        // anexa quaisquer candidatos não citados, preservando a ordem original
        for (int i = 0; i < candidates.size(); i++) {
            if (!order.contains(i)) {
                reranked.add(candidates.get(i));
            }
        }
        return reranked;
    }

    private static String systemPrompt() {
        return "Você é um reordenador de busca. Dada a consulta e trechos numerados, responda APENAS "
                + "com um array JSON dos índices dos trechos, do mais para o menos relevante (ex.: [2,0,1]).";
    }

    private static String userPrompt(String query, List<SearchCandidate> candidates) {
        StringBuilder sb = new StringBuilder("Consulta: ").append(query).append("\n\nTrechos:\n");
        for (int i = 0; i < candidates.size(); i++) {
            String text = candidates.get(i).text();
            if (text != null && text.length() > MAX_PASSAGE_CHARS) {
                text = text.substring(0, MAX_PASSAGE_CHARS);
            }
            sb.append('[').append(i).append("] ").append(text).append('\n');
        }
        return sb.toString();
    }

    private static String content(ChatResponse response) {
        if (response == null || response.choices() == null || response.choices().isEmpty()) {
            return "";
        }
        Message message = response.choices().getFirst().message();
        return message == null || message.content() == null ? "" : message.content();
    }

    /** Extrai índices do primeiro bloco {@code [...]}; ignora fora do intervalo; dedup preservando ordem. */
    private static List<Integer> parseOrder(String content, int size) {
        int open = content.indexOf('[');
        int close = content.indexOf(']', open + 1);
        String region = (open >= 0 && close > open) ? content.substring(open + 1, close) : content;
        Set<Integer> seen = new LinkedHashSet<>();
        Matcher matcher = INTEGER.matcher(region);
        while (matcher.find()) {
            int value = Integer.parseInt(matcher.group());
            if (value >= 0 && value < size) {
                seen.add(value);
            }
        }
        return new ArrayList<>(seen);
    }

    record ChatRequest(String model, List<Message> messages, double temperature) {
    }

    record Message(String role, String content) {
    }

    record ChatResponse(List<Choice> choices) {
    }

    record Choice(Message message) {
    }
}
