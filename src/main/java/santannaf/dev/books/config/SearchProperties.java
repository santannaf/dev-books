package santannaf.dev.books.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Parâmetros da busca híbrida + rerank. */
@ConfigurationProperties(prefix = "devbooks.search")
public record SearchProperties(
        Integer kVector,
        Integer kLexical,
        Integer rrfK,
        Integer rerankTopN,
        Boolean rerankEnabled,
        String rerankModel,
        Integer topKDefault,
        Integer topKMax,
        Boolean multiQueryEnabled,
        Integer maxSubQueries,
        Double mmrLambda) {

    public SearchProperties {
        kVector = positive(kVector, 50);
        kLexical = positive(kLexical, 50);
        rrfK = positive(rrfK, 60);
        rerankTopN = positive(rerankTopN, 20);
        rerankEnabled = rerankEnabled == null ? Boolean.TRUE : rerankEnabled;
        rerankModel = (rerankModel == null || rerankModel.isBlank()) ? "gpt-4o-mini" : rerankModel;
        topKDefault = positive(topKDefault, 10);
        topKMax = positive(topKMax, 50);
        // Recuperação multi-intent (multi-query + MMR): opt-in (default false, conservador).
        multiQueryEnabled = multiQueryEnabled != null && multiQueryEnabled;
        maxSubQueries = positive(maxSubQueries, 3);
        mmrLambda = (mmrLambda == null || mmrLambda < 0 || mmrLambda > 1) ? 0.6 : mmrLambda;
    }

    private static int positive(Integer value, int fallback) {
        return value == null || value <= 0 ? fallback : value;
    }

    public int resolveTopK(Integer requested) {
        int value = requested == null || requested <= 0 ? topKDefault : requested;
        return Math.min(value, topKMax);
    }
}
