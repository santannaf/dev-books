package santannaf.dev.books.providers;

/** Port: triggers an extraction on the Python service for a given PDF path. */
public interface TriggerExtractionProvider {

    RemoteJob trigger(String pdfPath);
}
