package santannaf.dev.books.providers;

/**
 * Port: notificado quando a extração de um livro transita para DONE.
 * Permite reações desacopladas (ex.: auto-ingestão) sem o use case conhecer o entrypoint.
 */
public interface ExtractionCompletedListener {

    void onExtractionDone(String book);
}
