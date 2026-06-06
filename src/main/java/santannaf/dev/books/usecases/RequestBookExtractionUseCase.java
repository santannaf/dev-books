package santannaf.dev.books.usecases;

import jakarta.inject.Named;
import santannaf.dev.books.entities.ExtractionJob;
import santannaf.dev.books.providers.RemoteJob;
import santannaf.dev.books.providers.SaveExtractionJobProvider;
import santannaf.dev.books.providers.TriggerExtractionProvider;

/** Triggers a book extraction on the Python service and registers the job (returns immediately). */
@Named
public class RequestBookExtractionUseCase {

    private final TriggerExtractionProvider triggerExtractionProvider;
    private final SaveExtractionJobProvider saveExtractionJobProvider;

    public RequestBookExtractionUseCase(
            TriggerExtractionProvider triggerExtractionProvider,
            SaveExtractionJobProvider saveExtractionJobProvider) {
        this.triggerExtractionProvider = triggerExtractionProvider;
        this.saveExtractionJobProvider = saveExtractionJobProvider;
    }

    public ExtractionJob execute(String pdfPath) {
        if (pdfPath == null || pdfPath.isBlank()) {
            throw new IllegalArgumentException("pdfPath is required");
        }
        RemoteJob remote = triggerExtractionProvider.trigger(pdfPath);
        ExtractionJob job = ExtractionJob.running(remote.jobId(), remote.book(), pdfPath);
        saveExtractionJobProvider.save(job);
        return job;
    }
}
