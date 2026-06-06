package santannaf.dev.books.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

/** Builds the RestClient pointing at the Python extraction service. */
@Configuration
public class HttpClientConfig {

    @Bean
    public RestClient extractionRestClient(ExtractionProperties properties) {
        return RestClient.builder()
                .baseUrl(properties.serviceBaseUrl())
                .build();
    }
}
