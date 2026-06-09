package santannaf.dev.books.entrypoint.consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import santannaf.dev.books.config.IngestionProperties;
import santannaf.dev.books.providers.ExtractionCompletedListener;
import santannaf.dev.books.usecases.IngestDocumentUseCase;

/**
 * Gatilho automático de ingestão após a extração ficar DONE, atrás da flag
 * {@code devbooks.ingestion.auto-enabled} (default false). Invoca o mesmo use case do endpoint —
 * a regra de ingestão não se duplica. Falha de auto-ingestão é registrada, não propagada.
 */
@Component
public class AutoIngestionTrigger implements ExtractionCompletedListener {

    private static final Logger log = LoggerFactory.getLogger(AutoIngestionTrigger.class);

    private final IngestionProperties properties;
    private final IngestDocumentUseCase ingestDocumentUseCase;

    public AutoIngestionTrigger(IngestionProperties properties, IngestDocumentUseCase ingestDocumentUseCase) {
        this.properties = properties;
        this.ingestDocumentUseCase = ingestDocumentUseCase;
    }

    @Override
    public void onExtractionDone(String book) {
        if (!properties.autoEnabled()) {
            return;
        }
        try {
            ingestDocumentUseCase.execute(book);
        } catch (RuntimeException error) {
            log.warn("auto-ingestion failed for book {}: {}", book, error.getMessage());
        }
    }
}
