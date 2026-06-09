package santannaf.dev.books.exceptions;

/** Raised when a conversation id does not match any stored conversation (mapped to HTTP 404). */
public final class ConversationNotFoundException extends BusinessException {

    public ConversationNotFoundException(String message) {
        super(message);
    }
}
