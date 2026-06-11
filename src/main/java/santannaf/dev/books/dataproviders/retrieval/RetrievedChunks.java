package santannaf.dev.books.dataproviders.retrieval;

import java.util.List;
import santannaf.dev.books.entities.RetrievedChunk;
import santannaf.dev.books.entities.SearchCandidate;

/** Mapeamento compartilhado dos candidatos da busca para o contexto entregue ao chat. */
final class RetrievedChunks {

    private RetrievedChunks() {
    }

    static List<RetrievedChunk> from(List<SearchCandidate> candidates) {
        return candidates.stream()
                .map(c -> new RetrievedChunk(c.text(), c.book(), c.page(), c.score()))
                .toList();
    }
}
