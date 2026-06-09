package santannaf.dev.books.entities;

import java.util.List;

/**
 * Resposta do chat RAG: texto + citações; {@code insufficientContext} sinaliza o "não sei" e
 * {@code truncated} sinaliza que o modelo parou por atingir max_tokens (resposta cortada).
 */
public record ChatAnswer(String answer, List<Citation> citations, boolean insufficientContext,
                         boolean truncated) {

    /** Compat: resposta não-truncada (caminho não-streaming e o "não sei"). */
    public ChatAnswer(String answer, List<Citation> citations, boolean insufficientContext) {
        this(answer, citations, insufficientContext, false);
    }
}
