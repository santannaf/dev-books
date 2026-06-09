package santannaf.dev.books.providers;

import java.util.List;
import santannaf.dev.books.entities.SearchCandidate;
import santannaf.dev.books.entities.SearchFilters;

/** Port: recuperação vetorial (KNN cosseno) sobre os chunks. */
public interface VectorSearchProvider {

    List<SearchCandidate> search(float[] queryVector, int k, SearchFilters filters);
}
