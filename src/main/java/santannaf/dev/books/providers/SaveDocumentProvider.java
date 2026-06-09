package santannaf.dev.books.providers;

import santannaf.dev.books.entities.Document;

/** Port: persiste/substitui um Document (com capítulos) de forma idempotente por book. */
public interface SaveDocumentProvider {

    Document save(Document document);
}
