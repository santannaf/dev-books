package santannaf.dev.books.usecases;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import org.junit.jupiter.api.Test;
import santannaf.dev.books.entities.ExtractionJob;
import santannaf.dev.books.entities.ExtractionStatus;
import santannaf.dev.books.entities.ExtractorName;
import santannaf.dev.books.exceptions.JobNotFoundException;
import santannaf.dev.books.exceptions.MarkdownNotFoundException;
import santannaf.dev.books.providers.ExtractionCompletedListener;
import santannaf.dev.books.providers.FindExtractionJobProvider;
import santannaf.dev.books.providers.GetExtractionStatusProvider;
import santannaf.dev.books.providers.ReadMarkdownProvider;
import santannaf.dev.books.providers.RemoteStatus;
import santannaf.dev.books.providers.SaveExtractionJobProvider;

class GetExtractionResultUseCaseTest {

    private final FindExtractionJobProvider find = mock(FindExtractionJobProvider.class);
    private final GetExtractionStatusProvider status = mock(GetExtractionStatusProvider.class);
    private final SaveExtractionJobProvider save = mock(SaveExtractionJobProvider.class);
    private final ReadMarkdownProvider read = mock(ReadMarkdownProvider.class);
    private final ExtractionCompletedListener completed = mock(ExtractionCompletedListener.class);
    private final GetExtractionResultUseCase useCase =
            new GetExtractionResultUseCase(find, status, save, read, completed);

    private void jobExists() {
        when(find.find("j1")).thenReturn(Optional.of(ExtractionJob.running("j1", "b", "b.pdf")));
    }

    @Test
    void runningDoesNotReadMarkdown() {
        jobExists();
        when(status.getStatus("j1")).thenReturn(new RemoteStatus("RUNNING", null, null, null));

        ExtractionOutcome outcome = useCase.execute("j1");

        assertThat(outcome.job().status()).isEqualTo(ExtractionStatus.RUNNING);
        assertThat(outcome.markdown()).isNull();
        verify(read, never()).read(anyString());
    }

    /** Job existente com status remoto DONE apontando para o markdown extraído. */
    private void stubDoneStatus() {
        jobExists();
        when(status.getStatus("j1"))
                .thenReturn(new RemoteStatus("DONE", "marker", "/shared/b/document.md", null));
    }

    @Test
    void doneReadsMarkdown() {
        stubDoneStatus();
        when(read.read("/shared/b/document.md")).thenReturn("# Book\n\ntext\n");

        ExtractionOutcome outcome = useCase.execute("j1");

        assertThat(outcome.job().isDone()).isTrue();
        assertThat(outcome.job().extractorUsed()).isEqualTo(ExtractorName.MARKER);
        assertThat(outcome.markdown()).contains("# Book");
        verify(read).read("/shared/b/document.md");
        // transição RUNNING→DONE notifica o listener (auto-ingestão) uma vez
        verify(completed).onExtractionDone("b");
    }

    @Test
    void doneButMissingMarkdownPropagatesError() {
        stubDoneStatus();
        when(read.read("/shared/b/document.md"))
                .thenThrow(new MarkdownNotFoundException("missing"));

        assertThatThrownBy(() -> useCase.execute("j1")).isInstanceOf(MarkdownNotFoundException.class);
    }

    @Test
    void unknownJobThrows() {
        when(find.find("nope")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.execute("nope")).isInstanceOf(JobNotFoundException.class);
    }
}
