package santannaf.dev.books.usecases;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import santannaf.dev.books.entities.ExtractionJob;
import santannaf.dev.books.entities.ExtractionStatus;
import santannaf.dev.books.providers.RemoteJob;
import santannaf.dev.books.providers.SaveExtractionJobProvider;
import santannaf.dev.books.providers.TriggerExtractionProvider;

class RequestBookExtractionUseCaseTest {

    private final TriggerExtractionProvider trigger = mock(TriggerExtractionProvider.class);
    private final SaveExtractionJobProvider save = mock(SaveExtractionJobProvider.class);
    private final RequestBookExtractionUseCase useCase = new RequestBookExtractionUseCase(trigger, save);

    @Test
    void triggersRegistersAndReturnsRunningJob() {
        when(trigger.trigger("input/books/b.pdf")).thenReturn(new RemoteJob("j1", "b", "RUNNING"));

        ExtractionJob job = useCase.execute("input/books/b.pdf");

        assertThat(job.id()).isEqualTo("j1");
        assertThat(job.book()).isEqualTo("b");
        assertThat(job.status()).isEqualTo(ExtractionStatus.RUNNING);
        verify(save).save(any(ExtractionJob.class));
    }

    @Test
    void rejectsBlankPathWithoutTriggering() {
        assertThatThrownBy(() -> useCase.execute("  ")).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(trigger, save);
    }
}
