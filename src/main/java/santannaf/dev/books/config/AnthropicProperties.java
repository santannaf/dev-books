package santannaf.dev.books.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuração do chat RAG (Anthropic). A chave vem SEMPRE de {@code ANTHROPIC_API_KEY} (env),
 * nunca daqui.
 *
 * @param baseUrl          base da API Anthropic (default https://api.anthropic.com)
 * @param model            id do modelo (default claude-sonnet-4-6; use claude-opus-4-8 p/ máxima qualidade)
 * @param maxTokens        teto de saída por resposta (default 4096)
 * @param version          header anthropic-version (default 2023-06-01)
 * @param connectTimeoutMs timeout de conexão (default 5000)
 * @param readTimeoutMs    timeout de leitura (default 60000)
 * @param contextTopK      nº de trechos recuperados para o prompt (default 8)
 */
@ConfigurationProperties(prefix = "devbooks.anthropic")
public record AnthropicProperties(
        String baseUrl,
        String model,
        Integer maxTokens,
        String version,
        Integer connectTimeoutMs,
        Integer readTimeoutMs,
        Integer contextTopK) {

    public AnthropicProperties {
        if (baseUrl == null || baseUrl.isBlank()) {
            baseUrl = "https://api.anthropic.com";
        }
        if (model == null || model.isBlank()) {
            model = "claude-sonnet-4-6";
        }
        if (maxTokens == null || maxTokens <= 0) {
            maxTokens = 4096;
        }
        if (version == null || version.isBlank()) {
            version = "2023-06-01";
        }
        if (connectTimeoutMs == null || connectTimeoutMs <= 0) {
            connectTimeoutMs = 5000;
        }
        if (readTimeoutMs == null || readTimeoutMs <= 0) {
            readTimeoutMs = 60000;
        }
        if (contextTopK == null || contextTopK <= 0) {
            contextTopK = 8;
        }
    }
}
