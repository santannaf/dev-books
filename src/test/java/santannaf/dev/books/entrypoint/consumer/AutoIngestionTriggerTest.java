package santannaf.dev.books.entrypoint.consumer;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import santannaf.dev.books.config.IngestionProperties;
import santannaf.dev.books.usecases.IngestDocumentUseCase;

class AutoIngestionTriggerTest {

    private final IngestDocumentUseCase useCase = mock(IngestDocumentUseCase.class);

    private AutoIngestionTrigger trigger(boolean enabled) {
        return new AutoIngestionTrigger(new IngestionProperties("shared/markdown", enabled), useCase);
    }

    @Test
    void disabledByDefaultDoesNotIngest() {
        trigger(false).onExtractionDone("B");
        verify(useCase, never()).execute("B");
    }

    @Test
    void enabledIngestsViaSameUseCase() {
        trigger(true).onExtractionDone("B");
        verify(useCase).execute("B");
    }

    @Test
    void enabledSwallowsIngestionError() {
        when(useCase.execute("B")).thenThrow(new RuntimeException("boom"));
        assertThatCode(() -> trigger(true).onExtractionDone("B")).doesNotThrowAnyException();
    }
}
