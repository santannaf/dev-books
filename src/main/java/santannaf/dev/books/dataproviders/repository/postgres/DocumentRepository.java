package santannaf.dev.books.dataproviders.repository.postgres;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.repository.CrudRepository;

/** Repositório Spring Data JDBC interno do agregado Document. */
public interface DocumentRepository extends CrudRepository<DocumentRecord, UUID> {

    Optional<DocumentRecord> findByBook(String book);

    /** Só os nomes dos livros (projeção barata: não carrega o agregado com os capítulos). */
    @Query("SELECT book FROM document ORDER BY book")
    List<String> findAllBooks();
}
