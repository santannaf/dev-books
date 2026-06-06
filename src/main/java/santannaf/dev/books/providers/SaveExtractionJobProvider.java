package santannaf.dev.books.providers;

import santannaf.dev.books.entities.ExtractionJob;

/** Port: persists an extraction job (in-memory this phase, DB later). */
public interface SaveExtractionJobProvider {

    void save(ExtractionJob job);
}
