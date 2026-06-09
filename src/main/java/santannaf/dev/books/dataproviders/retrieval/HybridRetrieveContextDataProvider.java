package santannaf.dev.books.dataproviders.retrieval;

import java.util.List;
import org.springframework.stereotype.Component;
import santannaf.dev.books.config.AnthropicProperties;
import santannaf.dev.books.entities.RetrievedChunk;
import santannaf.dev.books.entities.SearchFilters;
import santannaf.dev.books.providers.RetrieveContextProvider;
import santannaf.dev.books.usecases.HybridSearchUseCase;

/**
 * Implementa {@link RetrieveContextProvider} delegando à busca híbrida da fase hybrid-search-rerank
 * (decisão D2: a recuperação não é reimplementada), mapeando o resultado para {@link RetrievedChunk}.
 */
@Component
public class HybridRetrieveContextDataProvider implements RetrieveContextProvider {

    private final HybridSearchUseCase hybridSearchUseCase;
    private final AnthropicProperties properties;

    public HybridRetrieveContextDataProvider(
            HybridSearchUseCase hybridSearchUseCase, AnthropicProperties properties) {
        this.hybridSearchUseCase = hybridSearchUseCase;
        this.properties = properties;
    }

    @Override
    public List<RetrievedChunk> retrieve(String question) {
        return hybridSearchUseCase.search(question, properties.contextTopK(), SearchFilters.none()).stream()
                .map(c -> new RetrievedChunk(c.text(), c.book(), c.page(), c.score()))
                .toList();
    }
}
