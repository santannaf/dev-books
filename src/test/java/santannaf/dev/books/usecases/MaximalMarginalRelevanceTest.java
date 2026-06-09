package santannaf.dev.books.usecases;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import santannaf.dev.books.entities.SearchCandidate;

class MaximalMarginalRelevanceTest {

    private final MaximalMarginalRelevance mmr = new MaximalMarginalRelevance();

    private SearchCandidate c(double score) {
        return new SearchCandidate(UUID.randomUUID(), "book", 1, "t", score);
    }

    @Test
    void lambdaOneGivesPureRelevanceOrder() {
        List<SearchCandidate> cands = List.of(c(0.9), c(0.5), c(0.1));
        List<float[]> emb = List.of(new float[] {1, 0}, new float[] {1, 0}, new float[] {0, 1});
        List<SearchCandidate> out = mmr.select(cands, emb, 2, 1.0);
        assertThat(out).extracting(SearchCandidate::score).containsExactly(0.9, 0.5);
    }

    @Test
    void lowLambdaPrefersDiversityOverRedundantNeighbor() {
        // c0 (rel 0.9, [1,0]); c1 (rel 0.8, idêntico a c0); c2 (rel 0.3, [0,1] diverso).
        List<SearchCandidate> cands = List.of(c(0.9), c(0.8), c(0.3));
        List<float[]> emb = List.of(new float[] {1, 0}, new float[] {1, 0}, new float[] {0, 1});
        List<SearchCandidate> out = mmr.select(cands, emb, 2, 0.2);
        // 1º = mais relevante; 2º = o diverso (0.3), não o redundante (0.8)
        assertThat(out).extracting(SearchCandidate::score).containsExactly(0.9, 0.3);
    }

    @Test
    void neverSelectsMoreThanAvailableOrK() {
        List<SearchCandidate> cands = List.of(c(0.5), c(0.4));
        List<float[]> emb = List.of(new float[] {1, 0}, new float[] {0, 1});
        assertThat(mmr.select(cands, emb, 5, 0.6)).hasSize(2);
        assertThat(mmr.select(cands, emb, 1, 0.6)).hasSize(1);
    }
}
