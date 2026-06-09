package santannaf.dev.books.config;

import java.util.Locale;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuração de embeddings. Provedor selecionável (local na GPU via serviço Python, padrão; ou
 * OpenAI). O {@code baseUrl} (OpenAI) é mantido pois o {@code openAiRestClient} também serve o rerank;
 * o provedor local usa {@code serviceUrl} (serviço Python).
 *
 * @param provider  {@code local} (padrão) ou {@code openai}
 * @param baseUrl   base da API OpenAI (default https://api.openai.com/v1) — usado por OpenAI + rerank
 * @param serviceUrl base do serviço Python de embeddings local (default http://localhost:8000)
 * @param model     modelo OpenAI (default text-embedding-3-small); o provedor local ignora (modelo fixo no Python)
 * @param dimension dimensão do vetor (default 1024 = bge-m3) — deve casar com vector(N) no schema
 * @param batchSize textos por chamada (default 64)
 */
@ConfigurationProperties(prefix = "devbooks.embedding")
public record EmbeddingProperties(
        String provider, String baseUrl, String serviceUrl, String model, int dimension, int batchSize) {

    public EmbeddingProperties {
        provider = (provider == null || provider.isBlank()) ? "local" : provider.toLowerCase(Locale.ROOT);
        if (!provider.equals("local") && !provider.equals("openai")) {
            throw new IllegalArgumentException(
                    "devbooks.embedding.provider must be 'local' or 'openai', got: " + provider);
        }
        if (baseUrl == null || baseUrl.isBlank()) {
            baseUrl = "https://api.openai.com/v1";
        }
        if (serviceUrl == null || serviceUrl.isBlank()) {
            serviceUrl = "http://localhost:8000";
        }
        if (model == null || model.isBlank()) {
            model = "text-embedding-3-small";
        }
        if (dimension <= 0) {
            dimension = 1024;
        }
        if (batchSize <= 0) {
            batchSize = 64;
        }
    }
}
