package santannaf.dev.books.exceptions;

/** Raised when the extraction service could not produce a result (both extractors failed). */
public final class ExtractionFailedException extends BusinessException {

    public ExtractionFailedException(String message) {
        super(message);
    }

    public ExtractionFailedException(String message, Throwable cause) {
        super(message, cause);
    }
}
