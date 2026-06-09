package santannaf.dev.books.usecases;

import jakarta.inject.Named;
import santannaf.dev.books.entities.ExtractionJob;
import santannaf.dev.books.entities.ExtractionStatus;
import santannaf.dev.books.entities.ExtractorName;
import santannaf.dev.books.exceptions.JobNotFoundException;
import santannaf.dev.books.providers.ExtractionCompletedListener;
import santannaf.dev.books.providers.FindExtractionJobProvider;
import santannaf.dev.books.providers.GetExtractionStatusProvider;
import santannaf.dev.books.providers.ReadMarkdownProvider;
import santannaf.dev.books.providers.RemoteStatus;
import santannaf.dev.books.providers.SaveExtractionJobProvider;

/**
 * Returns the current state of an extraction job. Reads document.md only when the job is DONE.
 */
@Named
public class GetExtractionResultUseCase {

    private final FindExtractionJobProvider findExtractionJobProvider;
    private final GetExtractionStatusProvider getExtractionStatusProvider;
    private final SaveExtractionJobProvider saveExtractionJobProvider;
    private final ReadMarkdownProvider readMarkdownProvider;
    private final ExtractionCompletedListener extractionCompletedListener;

    public GetExtractionResultUseCase(
            FindExtractionJobProvider findExtractionJobProvider,
            GetExtractionStatusProvider getExtractionStatusProvider,
            SaveExtractionJobProvider saveExtractionJobProvider,
            ReadMarkdownProvider readMarkdownProvider,
            ExtractionCompletedListener extractionCompletedListener) {
        this.findExtractionJobProvider = findExtractionJobProvider;
        this.getExtractionStatusProvider = getExtractionStatusProvider;
        this.saveExtractionJobProvider = saveExtractionJobProvider;
        this.readMarkdownProvider = readMarkdownProvider;
        this.extractionCompletedListener = extractionCompletedListener;
    }

    public ExtractionOutcome execute(String jobId) {
        ExtractionJob job = findExtractionJobProvider.find(jobId)
                .orElseThrow(() -> new JobNotFoundException(jobId));

        RemoteStatus remote = getExtractionStatusProvider.getStatus(jobId);
        ExtractionStatus status = ExtractionStatus.fromWire(remote.status());

        return switch (status) {
            case DONE -> {
                ExtractionJob done = job.completed(
                        ExtractorName.fromWire(remote.extractorUsed()), remote.markdownPath());
                saveExtractionJobProvider.save(done);
                // Dispara reações de conclusão (ex.: auto-ingestão) só na transição RUNNING→DONE.
                if (job.status() != ExtractionStatus.DONE) {
                    extractionCompletedListener.onExtractionDone(done.book());
                }
                String markdown = readMarkdownProvider.read(remote.markdownPath());
                yield new ExtractionOutcome(done, markdown);
            }
            case FAILED -> {
                ExtractionJob failed = job.failed(remote.error());
                saveExtractionJobProvider.save(failed);
                yield new ExtractionOutcome(failed, null);
            }
            case RUNNING -> new ExtractionOutcome(job, null);
        };
    }
}
