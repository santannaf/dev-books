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
import santannaf.dev.books.providers.LexicalSearchProvider;
import santannaf.dev.books.providers.RerankProvider;
import santannaf.dev.books.providers.VectorSearchProvider;

/**
 * Busca híbrida: embeda a query, dispara vetorial + lexical, funde por RRF, reranqueia o top-N
 * (LLM via OpenAI) e trunca a topK. Depende apenas de portas. Rerank é opcional e degrada para o RRF.
 */
@Named
public class HybridSearchUseCase {

    private static final Logger log = LoggerFactory.getLogger(HybridSearchUseCase.class);

    private final EmbeddingProvider embeddingProvider;
    private final VectorSearchProvider vectorSearchProvider;
    private final LexicalSearchProvider lexicalSearchProvider;
    private final RerankProvider rerankProvider;
    private final SearchProperties properties;
    private final ReciprocalRankFusion fusion = new ReciprocalRankFusion();

    public HybridSearchUseCase(
            EmbeddingProvider embeddingProvider,
            VectorSearchProvider vectorSearchProvider,
            LexicalSearchProvider lexicalSearchProvider,
            RerankProvider rerankProvider,
            SearchProperties properties) {
        this.embeddingProvider = embeddingProvider;
        this.vectorSearchProvider = vectorSearchProvider;
        this.lexicalSearchProvider = lexicalSearchProvider;
        this.rerankProvider = rerankProvider;
        this.properties = properties;
    }

    public List<SearchCandidate> search(String query, int topK, SearchFilters filters) {
        List<SearchCandidate> vector;
        try {
            float[] queryVector = embeddingProvider.embed(List.of(query)).get(0);
            vector = vectorSearchProvider.search(queryVector, properties.kVector(), filters);
        } catch (RuntimeException error) {
            // Embedding/KNN indisponível (ex.: serviço de embedding fora) → degrada para lexical-only
            // em vez de quebrar a busca. Loga a causa real (não o texto da query).
            log.warn("vector retrieval failed; degrading to lexical-only search (queryLength={})",
                    query.length(), error);
            vector = List.of();
        }
        List<SearchCandidate> lexical = lexicalSearchProvider.search(query, properties.kLexical(), filters);

        List<SearchCandidate> fused = fusion.fuse(List.of(vector, lexical), properties.rrfK());
        List<SearchCandidate> ranked = maybeRerank(query, fused);

        return ranked.size() > topK ? List.copyOf(ranked.subList(0, topK)) : ranked;
    }

    private List<SearchCandidate> maybeRerank(String query, List<SearchCandidate> fused) {
        if (!properties.rerankEnabled() || fused.size() <= 1) {
            return fused;
        }
        int topN = Math.min(properties.rerankTopN(), fused.size());
        List<SearchCandidate> head = fused.subList(0, topN);
        try {
            List<SearchCandidate> reranked = new ArrayList<>(rerankProvider.rerank(query, head));
            if (fused.size() > topN) {
                reranked.addAll(fused.subList(topN, fused.size())); // não reranqueados ficam ao final
            }
            return reranked;
        } catch (RuntimeException error) {
            return fused; // fallback gracioso para a ordem do RRF
        }
    }
}
