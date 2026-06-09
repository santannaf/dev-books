package santannaf.dev.books.config;

import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** Builds the RestClients for the extraction service, OpenAI, Anthropic, and local embeddings. */
@Configuration
public class HttpClientConfig {

    @Bean
    public RestClient localEmbeddingRestClient(EmbeddingProperties properties) {
        // Aponta para o serviço Python local. Read timeout generoso: a GPU pode estar ocupada pelo
        // Marker (semáforo compartilhado) — ao estourar, a busca degrada para lexical em vez de travar.
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(120));
        return RestClient.builder()
                .baseUrl(properties.serviceUrl())
                .requestFactory(factory)
                .build();
    }

    @Bean
    public RestClient extractionRestClient(ExtractionProperties properties) {
        // HTTP/1.1 explícito: o serviço Python (uvicorn) só fala HTTP/1.1. O factory default do
        // Spring Boot 4 é o JDK HttpClient (HTTP/2), que tentaria um upgrade h2c em texto puro →
        // uvicorn loga "Unsupported upgrade request" a cada chamada (benigno, mas ruidoso).
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(30));
        return RestClient.builder()
                .baseUrl(properties.serviceBaseUrl())
                .requestFactory(factory)
                .build();
    }

    @Bean
    public RestClient openAiRestClient(EmbeddingProperties properties) {
        String apiKey = System.getenv("OPEN_AI_API_KEY");
        if (apiKey == null || apiKey.isBlank()) {
            apiKey = System.getenv("OPENAI_API_KEY");
        }
        RestClient.Builder builder = RestClient.builder().baseUrl(properties.baseUrl());
        if (apiKey != null && !apiKey.isBlank()) {
            builder.defaultHeader("Authorization", "Bearer " + apiKey);
        }
        return builder.build();
    }

    @Bean
    public RestClient anthropicRestClient(AnthropicProperties properties) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(properties.connectTimeoutMs()));
        factory.setReadTimeout(Duration.ofMillis(properties.readTimeoutMs()));
        return RestClient.builder()
                .baseUrl(properties.baseUrl())
                .requestFactory(factory)
                .build();
    }
}
