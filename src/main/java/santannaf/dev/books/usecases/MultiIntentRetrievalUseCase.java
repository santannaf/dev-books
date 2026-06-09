package santannaf.dev.books.usecases;

import jakarta.inject.Named;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import santannaf.dev.books.config.SearchProperties;
import santannaf.dev.books.entities.SearchCandidate;
import santannaf.dev.books.entities.SearchFilters;
import santannaf.dev.books.providers.EmbeddingProvider;
import santannaf.dev.books.providers.QueryDecompositionProvider;

/**
 * Recuperação multi-intent para perguntas que misturam conceito + domínio (ex.: "DDD" + "API de
 * ordens em renda variável"): decompõe a query em sub-intents, roda a busca híbrida existente por
 * sub-query, funde os rankings por RRF e seleciona o top-K final com MMR (diversidade) — assim o
 * intent secundário deixa de ser enterrado pelo dominante.
 *
 * Opt-in (`devbooks.search.multiQueryEnabled`) e com fallback gracioso para a busca single-query
 * atual quando desabilitada, com intent único, ou se a decomposição falhar. Reusa portas e o
 * {@link HybridSearchUseCase}; não reimplementa vetorial/lexical/RRF/rerank.
 */
@Named
public class MultiIntentRetrievalUseCase {

    private static final Logger log = LoggerFactory.getLogger(MultiIntentRetrievalUseCase.class);

    private final HybridSearchUseCase hybridSearch;
    private final QueryDecompositionProvider decomposition;
    private final EmbeddingProvider embeddingProvider;
    private final SearchProperties properties;
    private final ReciprocalRankFusion fusion = new ReciprocalRankFusion();
    private final MaximalMarginalRelevance mmr = new MaximalMarginalRelevance();

    public MultiIntentRetrievalUseCase(
            HybridSearchUseCase hybridSearch,
            QueryDecompositionProvider decomposition,
            EmbeddingProvider embeddingProvider,
            SearchProperties properties) {
        this.hybridSearch = hybridSearch;
        this.decomposition = decomposition;
        this.embeddingProvider = embeddingProvider;
        this.properties = properties;
    }

    public List<SearchCandidate> search(String query, int topK, SearchFilters filters) {
        if (!properties.multiQueryEnabled()) {
            return hybridSearch.search(query, topK, filters); // opt-in: caminho single-query atual
        }
        List<String> subQueries = decompose(query);
        if (subQueries.size() <= 1) {
            return hybridSearch.search(query, topK, filters); // intent único: sem fan-out
        }

        // Fan-out: cada sub-query recupera o suficiente para a fusão valer a pena.
        int perQueryK = Math.max(topK, properties.rerankTopN());
        List<List<SearchCandidate>> perQuery = new ArrayList<>(subQueries.size());
        for (String sub : subQueries) {
            try {
                perQuery.add(hybridSearch.search(sub, perQueryK, filters));
            } catch (RuntimeException error) {
                log.warn("sub-query retrieval failed; skipping it (subLength={})", sub.length(), error);
            }
        }
        if (perQuery.isEmpty()) {
            return hybridSearch.search(query, topK, filters);
        }

        List<SearchCandidate> fused = fusion.fuse(perQuery, properties.rrfK());
        return selectWithMmr(fused, topK);
    }

    /** Seleciona o top-K com MMR, re-embedando os textos dos candidatos (bge-m3 local). Degrada para
     * a ordem do RRF se a embedagem falhar. */
    private List<SearchCandidate> selectWithMmr(List<SearchCandidate> fused, int topK) {
        if (fused.size() <= topK) {
            return fused;
        }
        int pool = Math.min(fused.size(), Math.max(topK, properties.rerankTopN()));
        List<SearchCandidate> head = fused.subList(0, pool);
        try {
            List<float[]> embeddings = embeddingProvider.embed(head.stream().map(SearchCandidate::text).toList());
            return mmr.select(head, embeddings, topK, properties.mmrLambda());
        } catch (RuntimeException error) {
            log.warn("MMR embedding failed; returning RRF order", error);
            return List.copyOf(fused.subList(0, topK));
        }
    }

    private List<String> decompose(String query) {
        try {
            List<String> subs = decomposition.decompose(query, properties.maxSubQueries());
            return (subs == null || subs.isEmpty()) ? List.of(query) : subs;
        } catch (RuntimeException error) {
            log.warn("query decomposition failed; falling back to single query", error);
            return List.of(query);
        }
    }
}
