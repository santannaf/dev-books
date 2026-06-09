package santannaf.dev.books.dataproviders.retrieval;

import java.util.List;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;
import santannaf.dev.books.config.AnthropicProperties;
import santannaf.dev.books.entities.RetrievedChunk;
import santannaf.dev.books.entities.SearchFilters;
import santannaf.dev.books.providers.RetrieveContextProvider;
import santannaf.dev.books.usecases.MultiIntentRetrievalUseCase;

/**
 * {@link RetrieveContextProvider} primário do /chat: delega à recuperação multi-intent (multi-query +
 * MMR), que por sua vez faz fallback para a busca single-query quando {@code multiQueryEnabled=false}.
 * Mapeia o resultado para {@link RetrievedChunk}. {@code @Primary} sobrepõe o
 * {@link HybridRetrieveContextDataProvider} (mantido como a impl single-query pura).
 */
@Component
@Primary
public class MultiIntentRetrieveContextDataProvider implements RetrieveContextProvider {

    private final MultiIntentRetrievalUseCase retrieval;
    private final AnthropicProperties properties;

    public MultiIntentRetrieveContextDataProvider(
            MultiIntentRetrievalUseCase retrieval, AnthropicProperties properties) {
        this.retrieval = retrieval;
        this.properties = properties;
    }

    @Override
    public List<RetrievedChunk> retrieve(String question) {
        return retrieval.search(question, properties.contextTopK(), SearchFilters.none()).stream()
                .map(c -> new RetrievedChunk(c.text(), c.book(), c.page(), c.score()))
                .toList();
    }
}
