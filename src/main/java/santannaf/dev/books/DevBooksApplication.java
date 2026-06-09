package santannaf.dev.books;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import santannaf.dev.books.config.AnthropicProperties;
import santannaf.dev.books.config.ChunkingProperties;
import santannaf.dev.books.config.EmbeddingProperties;
import santannaf.dev.books.config.ExtractionProperties;
import santannaf.dev.books.config.IngestionProperties;
import santannaf.dev.books.config.SearchProperties;
import santannaf.dev.books.config.SummarizationProperties;

@SpringBootApplication
@EnableConfigurationProperties({
        ExtractionProperties.class,
        IngestionProperties.class,
        ChunkingProperties.class,
        EmbeddingProperties.class,
        SearchProperties.class,
        AnthropicProperties.class,
        SummarizationProperties.class
})
public class DevBooksApplication {
    static void main(String[] args) {
        SpringApplication.run(DevBooksApplication.class, args);
    }
}
