package santannaf.dev.books.entrypoint.controller.api;

import java.util.List;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import santannaf.dev.books.config.SearchProperties;
import santannaf.dev.books.entities.SearchCandidate;
import santannaf.dev.books.entities.SearchFilters;
import santannaf.dev.books.usecases.MultiIntentRetrievalUseCase;

/** Busca híbrida sobre os chunks (com recuperação multi-intent opt-in). */
@RestController
public class SearchController {

    private final MultiIntentRetrievalUseCase retrieval;
    private final SearchProperties properties;

    public SearchController(MultiIntentRetrievalUseCase retrieval, SearchProperties properties) {
        this.retrieval = retrieval;
        this.properties = properties;
    }

    @PostMapping("/search")
    public List<SearchResult> search(@RequestBody SearchRequest request) {
        if (request == null || request.query() == null || request.query().isBlank()) {
            throw new IllegalArgumentException("query is required");
        }
        int topK = properties.resolveTopK(request.topK());
        SearchFilters filters = new SearchFilters(request.filters() == null ? null : request.filters().book());

        return retrieval.search(request.query(), topK, filters).stream()
                .map(candidate -> new SearchResult(
                        candidate.chunkId().toString(),
                        candidate.book(),
                        candidate.page(),
                        candidate.score(),
                        candidate.text()))
                .toList();
    }

    public record SearchRequest(String query, Integer topK, Filters filters) {
        public record Filters(String book) {
        }
    }

    public record SearchResult(String chunkId, String book, Integer page, double score, String text) {
    }
}
