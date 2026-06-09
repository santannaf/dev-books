package santannaf.dev.books.exceptions;

/** Raised when the document.md does not match the expected chapter-structured format. */
public final class InvalidMarkdownFormatException extends BusinessException {

    public InvalidMarkdownFormatException(String message) {
        super(message);
    }
}
