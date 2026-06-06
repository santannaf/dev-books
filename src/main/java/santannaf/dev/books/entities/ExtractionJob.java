package santannaf.dev.books.entities;

/**
 * An extraction job tracked by the orchestrator. Immutable — state transitions return new
 * instances. {@code id} is the job id shared with the Python service.
 */
public record ExtractionJob(
        String id,
        String book,
        String pdfPath,
        ExtractionStatus status,
        ExtractorName extractorUsed,
        String markdownPath,
        String error) {

    public static ExtractionJob running(String id, String book, String pdfPath) {
        return new ExtractionJob(id, book, pdfPath, ExtractionStatus.RUNNING, null, null, null);
    }

    public ExtractionJob completed(ExtractorName extractor, String markdownPath) {
        return new ExtractionJob(id, book, pdfPath, ExtractionStatus.DONE, extractor, markdownPath, null);
    }

    public ExtractionJob failed(String error) {
        return new ExtractionJob(id, book, pdfPath, ExtractionStatus.FAILED, extractorUsed, markdownPath, error);
    }

    public boolean isDone() {
        return status == ExtractionStatus.DONE;
    }
}
