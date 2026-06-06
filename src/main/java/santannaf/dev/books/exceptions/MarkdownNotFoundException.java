package santannaf.dev.books.exceptions;

/** Raised when a job is DONE but its document.md cannot be read from the shared directory. */
public final class MarkdownNotFoundException extends BusinessException {

    public MarkdownNotFoundException(String message) {
        super(message);
    }

    public MarkdownNotFoundException(String message, Throwable cause) {
        super(message, cause);
    }
}
