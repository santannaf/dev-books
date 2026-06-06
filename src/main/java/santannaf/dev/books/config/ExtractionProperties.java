package santannaf.dev.books.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration for the extraction service integration.
 *
 * @param serviceBaseUrl base URL of the Python FastAPI extraction service
 * @param sharedDir      directory where the service drops document.md/report.json/status.json
 */
@ConfigurationProperties(prefix = "devbooks.extraction")
public record ExtractionProperties(String serviceBaseUrl, String sharedDir) {

    public ExtractionProperties {
        if (serviceBaseUrl == null || serviceBaseUrl.isBlank()) {
            serviceBaseUrl = "http://localhost:8000";
        }
        if (sharedDir == null || sharedDir.isBlank()) {
            sharedDir = "shared/markdown";
        }
    }
}
