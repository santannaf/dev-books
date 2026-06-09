package santannaf.dev.books.providers;

import java.util.List;
import santannaf.dev.books.entities.SearchCandidate;

/** Port: reordena os candidatos do top-N por relevância à query (LLM-reranker). */
public interface RerankProvider {

    List<SearchCandidate> rerank(String query, List<SearchCandidate> candidates);
}
