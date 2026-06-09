package santannaf.dev.books.entrypoint.controller.api;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import santannaf.dev.books.entities.Document;
import santannaf.dev.books.usecases.IngestDocumentUseCase;

/** Aciona a ingestão de um livro já extraído. */
@RestController
public class BookIngestionController {

    private final IngestDocumentUseCase ingestDocumentUseCase;

    public BookIngestionController(IngestDocumentUseCase ingestDocumentUseCase) {
        this.ingestDocumentUseCase = ingestDocumentUseCase;
    }

    @PostMapping("/books/{book}/ingest")
    public IngestionResponse ingest(@PathVariable String book) {
        Document document = ingestDocumentUseCase.execute(book);
        String extractor = document.extractorUsed() == null ? null : document.extractorUsed().name();
        return new IngestionResponse(document.book(), extractor, document.chapterCount());
    }

    public record IngestionResponse(String book, String extractorUsed, int chapterCount) {
    }
}
