package santannaf.dev.books.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuração da ingestão.
 *
 * @param sharedDir   diretório onde o serviço Python deixou document.md/status.json
 * @param autoEnabled dispara a ingestão automaticamente após a extração ficar DONE (default false)
 */
@ConfigurationProperties(prefix = "devbooks.ingestion")
public record IngestionProperties(String sharedDir, boolean autoEnabled) {

    public IngestionProperties {
        if (sharedDir == null || sharedDir.isBlank()) {
            sharedDir = "shared/markdown";
        }
    }
}
