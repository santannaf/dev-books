package santannaf.dev.books.providers;

import java.util.Optional;
import santannaf.dev.books.entities.ExtractionJob;

/** Port: looks up an extraction job by id. */
public interface FindExtractionJobProvider {

    Optional<ExtractionJob> find(String jobId);
}
