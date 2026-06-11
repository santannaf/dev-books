package santannaf.dev.books.entrypoint.controller.api;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import santannaf.dev.books.exceptions.ChatCompletionException;
import santannaf.dev.books.exceptions.ConversationNotFoundException;
import santannaf.dev.books.exceptions.DocumentNotFoundException;
import santannaf.dev.books.exceptions.ExtractionFailedException;
import santannaf.dev.books.exceptions.ExtractionNotReadyException;
import santannaf.dev.books.exceptions.InvalidMarkdownFormatException;
import santannaf.dev.books.exceptions.JobNotFoundException;
import santannaf.dev.books.exceptions.MarkdownNotFoundException;

/** Maps domain errors to HTTP responses without leaking internals. */
@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ErrorResponse handleBadRequest(IllegalArgumentException exception) {
        return new ErrorResponse(exception.getMessage());
    }

    @ExceptionHandler(ExtractionNotReadyException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public ErrorResponse handleNotReady(ExtractionNotReadyException exception) {
        return new ErrorResponse(exception.getMessage());
    }

    @ExceptionHandler(InvalidMarkdownFormatException.class)
    @ResponseStatus(HttpStatus.UNPROCESSABLE_CONTENT)
    public ErrorResponse handleInvalidFormat(InvalidMarkdownFormatException exception) {
        return new ErrorResponse(exception.getMessage());
    }

    @ExceptionHandler({JobNotFoundException.class, DocumentNotFoundException.class,
            ConversationNotFoundException.class})
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public ErrorResponse handleNotFound(RuntimeException exception) {
        return new ErrorResponse(exception.getMessage());
    }

    @ExceptionHandler({ExtractionFailedException.class, MarkdownNotFoundException.class,
            ChatCompletionException.class})
    @ResponseStatus(HttpStatus.BAD_GATEWAY)
    public ErrorResponse handleUpstream(RuntimeException exception) {
        return new ErrorResponse(exception.getMessage());
    }

    public record ErrorResponse(String error) {
    }
}
