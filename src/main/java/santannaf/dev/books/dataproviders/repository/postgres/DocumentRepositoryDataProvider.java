package santannaf.dev.books.dataproviders.repository.postgres;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import santannaf.dev.books.entities.Document;
import santannaf.dev.books.providers.FindDocumentProvider;
import santannaf.dev.books.providers.SaveDocumentProvider;

/**
 * Persiste o agregado {@link Document} no Postgres (Spring Data JDBC), implementando as portas.
 *
 * {@code save} é idempotente por {@code book}: reusa o id do Document existente (UPDATE in-place, id
 * estável para o downstream) e o Spring Data substitui os capítulos do agregado; livro novo → INSERT.
 */
@Repository
public class DocumentRepositoryDataProvider implements SaveDocumentProvider, FindDocumentProvider {

    private final DocumentRepository repository;

    public DocumentRepositoryDataProvider(DocumentRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional
    public Document save(Document document) {
        UUID existingId = repository.findByBook(document.book()).map(DocumentRecord::getId).orElse(null);
        Document toPersist = existingId == null ? document.withId(null) : document.withId(existingId);
        DocumentRecord saved = repository.save(DocumentRecord.fromDomain(toPersist));
        return saved.toDomain();
    }

    @Override
    public Optional<Document> findByBook(String book) {
        return repository.findByBook(book).map(DocumentRecord::toDomain);
    }

    @Override
    public List<String> listBooks() {
        return repository.findAllBooks();
    }
}
