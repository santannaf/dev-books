package santannaf.dev.books.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuração da sumarização por capítulo (map-reduce). O modelo e a chave reusam
 * {@link AnthropicProperties}/{@code ANTHROPIC_API_KEY} — esta change não adiciona um modelo
 * próprio (seria preciso estender o port {@code ChatCompletionProvider}; fica como follow-up).
 *
 * @param concurrency      capítulos resumidos em paralelo (default 4) — limita rate limits
 * @param minChapterTokens piso de tokens p/ resumir; abaixo, capítulo vira "sem conteúdo" (default 40)
 * @param mapMaxTokens     orçamento de tokens de um capítulo numa só chamada; acima, faz fold (default 8000)
 * @param foldPartTokens   tamanho de cada parte no fold de capítulos grandes (default 4000)
 */
@ConfigurationProperties(prefix = "devbooks.summarization")
public record SummarizationProperties(
        Integer concurrency,
        Integer minChapterTokens,
        Integer mapMaxTokens,
        Integer foldPartTokens) {

    public SummarizationProperties {
        if (concurrency == null || concurrency <= 0) {
            concurrency = 4;
        }
        if (minChapterTokens == null || minChapterTokens < 0) {
            minChapterTokens = 40;
        }
        if (mapMaxTokens == null || mapMaxTokens <= 0) {
            mapMaxTokens = 8000;
        }
        if (foldPartTokens == null || foldPartTokens <= 0) {
            foldPartTokens = 4000;
        }
        if (foldPartTokens > mapMaxTokens) {
            foldPartTokens = mapMaxTokens;
        }
    }
}
