package santannaf.dev.books.exceptions;

/** Raised when chunking is requested for a book that has not been ingested as a Document. */
public final class DocumentNotFoundException extends BusinessException {

    public DocumentNotFoundException(String message) {
        super(message);
    }
}
