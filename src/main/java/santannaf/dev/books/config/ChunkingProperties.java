package santannaf.dev.books.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import santannaf.dev.books.entities.ChunkingOptions;

/** Configuração do chunking. */
@ConfigurationProperties(prefix = "devbooks.chunking")
public record ChunkingProperties(int maxTokens, int overlapTokens) {

    public ChunkingProperties {
        if (maxTokens <= 0) {
            maxTokens = 512;
        }
        if (overlapTokens < 0 || overlapTokens >= maxTokens) {
            overlapTokens = 64;
        }
    }

    public ChunkingOptions toOptions() {
        return new ChunkingOptions(maxTokens, overlapTokens);
    }
}
