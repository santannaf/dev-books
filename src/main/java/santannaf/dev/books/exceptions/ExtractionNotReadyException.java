package santannaf.dev.books.exceptions;

/** Raised when ingestion is requested but the book's extraction is not DONE (RUNNING/FAILED/missing). */
public final class ExtractionNotReadyException extends BusinessException {

    public ExtractionNotReadyException(String message) {
        super(message);
    }
}
