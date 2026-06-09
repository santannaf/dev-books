package santannaf.dev.books.dataproviders.client.http;

import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import santannaf.dev.books.config.EmbeddingProperties;
import santannaf.dev.books.providers.EmbeddingProvider;

/**
 * Gera embeddings via OpenAI (POST /embeddings), implementando a porta {@link EmbeddingProvider}.
 * Ativado apenas quando {@code devbooks.embedding.provider=openai} (o padrão é o provedor local).
 */
@Service
@ConditionalOnProperty(prefix = "devbooks.embedding", name = "provider", havingValue = "openai")
public class OpenAiEmbeddingDataProvider implements EmbeddingProvider {

    private final RestClient restClient;
    private final EmbeddingProperties properties;

    public OpenAiEmbeddingDataProvider(RestClient openAiRestClient, EmbeddingProperties properties) {
        this.restClient = openAiRestClient;
        this.properties = properties;
    }

    @Override
    public List<float[]> embed(List<String> texts) {
        EmbeddingResponse response = restClient.post()
                .uri("/embeddings")
                .contentType(MediaType.APPLICATION_JSON)
                .body(new EmbeddingRequest(properties.model(), texts))
                .retrieve()
                .body(EmbeddingResponse.class);

        if (response == null || response.data() == null || response.data().size() != texts.size()) {
            throw new IllegalStateException("embedding response size mismatch for " + texts.size() + " inputs");
        }

        List<EmbeddingData> ordered = new ArrayList<>(response.data());
        ordered.sort((a, b) -> Integer.compare(a.index(), b.index()));

        List<float[]> vectors = new ArrayList<>(ordered.size());
        for (EmbeddingData item : ordered) {
            float[] vector = toFloatArray(item.embedding());
            if (vector.length != properties.dimension()) {
                throw new IllegalStateException(
                        "unexpected embedding dimension " + vector.length + " (expected " + properties.dimension() + ")");
            }
            vectors.add(vector);
        }
        return vectors;
    }

    private static float[] toFloatArray(List<Double> values) {
        float[] out = new float[values.size()];
        for (int i = 0; i < values.size(); i++) {
            out[i] = values.get(i).floatValue();
        }
        return out;
    }

    record EmbeddingRequest(String model, List<String> input) {
    }

    record EmbeddingResponse(List<EmbeddingData> data) {
    }

    record EmbeddingData(int index, List<Double> embedding) {
    }
}
