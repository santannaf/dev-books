package santannaf.dev.books.providers;

import java.util.List;
import java.util.Optional;
import santannaf.dev.books.entities.Document;

/** Port: busca um Document persistido pelo nome do livro. */
public interface FindDocumentProvider {

    Optional<Document> findByBook(String book);

    /** Nomes dos livros ingeridos (ordenados) — resolve o livro citado numa pergunta de chat. */
    List<String> listBooks();
}
