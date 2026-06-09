package santannaf.dev.books.providers;

import java.util.function.Consumer;

/** Port: gera a resposta do modelo a partir da instrução de sistema + prompt do usuário. */
public interface ChatCompletionProvider {

    String complete(String system, String userPrompt);

    /**
     * Streaming: repassa cada delta de texto a {@code onToken} na ordem e retorna o texto completo
     * acumulado + se a resposta foi truncada (stop_reason "max_tokens"). A implementação consome o
     * SSE bruto do provedor, sem bufferizar a resposta inteira.
     */
    StreamResult completeStream(String system, String userPrompt, Consumer<String> onToken);

    /** Resultado do streaming: texto completo acumulado e se o modelo parou por atingir max_tokens. */
    record StreamResult(String text, boolean truncated) {
    }
}
