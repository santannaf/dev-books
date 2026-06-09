package santannaf.dev.books.providers;

import java.util.List;
import santannaf.dev.books.entities.SearchCandidate;
import santannaf.dev.books.entities.SearchFilters;

/** Port: recuperação lexical (full-text) sobre os chunks. */
public interface LexicalSearchProvider {

    List<SearchCandidate> search(String query, int k, SearchFilters filters);
}
