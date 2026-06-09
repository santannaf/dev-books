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
 * Gera embeddings via o serviço Python local na GPU (POST /embeddings), implementando a porta
 * {@link EmbeddingProvider}. Provedor PADRÃO (ativado quando {@code devbooks.embedding.provider=local}
 * ou ausente). A ordem da resposta espelha a da requisição (sem reordenar); valida dimensão e tamanho.
 */
@Service
@ConditionalOnProperty(prefix = "devbooks.embedding", name = "provider", havingValue = "local",
        matchIfMissing = true)
public class LocalEmbeddingDataProvider implements EmbeddingProvider {

    private final RestClient restClient;
    private final EmbeddingProperties properties;

    public LocalEmbeddingDataProvider(RestClient localEmbeddingRestClient, EmbeddingProperties properties) {
        this.restClient = localEmbeddingRestClient;
        this.properties = properties;
    }

    @Override
    public List<float[]> embed(List<String> texts) {
        if (texts.isEmpty()) {
            return List.of(); // sem GPU/HTTP para lista vazia
        }

        EmbeddingResponse response = restClient.post()
                .uri("/embeddings")
                .contentType(MediaType.APPLICATION_JSON)
                .body(new EmbeddingRequest(texts))
                .retrieve()
                .body(EmbeddingResponse.class);

        if (response == null || response.vectors() == null || response.vectors().size() != texts.size()) {
            throw new IllegalStateException("embedding response size mismatch for " + texts.size() + " inputs");
        }

        List<float[]> vectors = new ArrayList<>(texts.size());
        for (List<Double> raw : response.vectors()) {
            float[] vector = toFloatArray(raw);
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

    record EmbeddingRequest(List<String> texts) {
    }

    record EmbeddingResponse(List<List<Double>> vectors, String model, Integer dimension) {
    }
}
