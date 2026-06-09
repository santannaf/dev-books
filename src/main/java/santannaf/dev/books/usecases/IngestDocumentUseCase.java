package santannaf.dev.books.usecases;

import jakarta.inject.Named;
import java.util.Optional;
import santannaf.dev.books.entities.Document;
import santannaf.dev.books.providers.FindDocumentProvider;
import santannaf.dev.books.providers.MarkdownContent;
import santannaf.dev.books.providers.ReadBookMarkdownProvider;
import santannaf.dev.books.providers.SaveDocumentProvider;

/**
 * Ingere um livro: lê o document.md (só quando DONE), parseia por capítulo e persiste um Document
 * de forma idempotente por book (re-ingerir substitui). Depende apenas de portas.
 */
@Named
public class IngestDocumentUseCase {

    private final ReadBookMarkdownProvider readMarkdownProvider;
    private final SaveDocumentProvider saveDocumentProvider;
    private final FindDocumentProvider findDocumentProvider;
    private final MarkdownDocumentParser parser = new MarkdownDocumentParser();

    public IngestDocumentUseCase(
            ReadBookMarkdownProvider readMarkdownProvider,
            SaveDocumentProvider saveDocumentProvider,
            FindDocumentProvider findDocumentProvider) {
        this.readMarkdownProvider = readMarkdownProvider;
        this.saveDocumentProvider = saveDocumentProvider;
        this.findDocumentProvider = findDocumentProvider;
    }

    public Document execute(String book) {
        if (book == null || book.isBlank()) {
            throw new IllegalArgumentException("book is required");
        }

        MarkdownContent markdown = readMarkdownProvider.read(book);
        Document parsed = parser.parse(book, markdown.markdownPath(), markdown.text());

        // Idempotência por book: reusa o id existente para substituir (capítulos recriados).
        Optional<Document> existing = findDocumentProvider.findByBook(book);
        Document toPersist = existing.map(found -> parsed.withId(found.id())).orElse(parsed);

        return saveDocumentProvider.save(toPersist);
    }
}
