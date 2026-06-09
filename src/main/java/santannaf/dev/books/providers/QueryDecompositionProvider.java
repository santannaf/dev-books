package santannaf.dev.books.providers;

import java.util.List;

/**
 * Port: decompõe uma pergunta em sub-queries por intent (tipicamente um conceito e um domínio de
 * aplicação), via um LLM barato. Retorna ≥1 sub-query; uma pergunta de intent único pode retornar
 * apenas a própria query. Falha/indisponibilidade é tratada pelo chamador (fallback single-query).
 */
public interface QueryDecompositionProvider {

    List<String> decompose(String question, int maxSubQueries);
}
