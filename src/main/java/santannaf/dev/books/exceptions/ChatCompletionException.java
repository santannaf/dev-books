package santannaf.dev.books.exceptions;

/** Raised when the Anthropic chat completion call fails (network, timeout, error status). */
public final class ChatCompletionException extends BusinessException {

    public ChatCompletionException(String message) {
        super(message);
    }
}
