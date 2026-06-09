package santannaf.dev.books.usecases;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import santannaf.dev.books.entities.SearchCandidate;

class ReciprocalRankFusionTest {

    private final ReciprocalRankFusion rrf = new ReciprocalRankFusion();

    private final UUID c1 = UUID.randomUUID();
    private final UUID c2 = UUID.randomUUID();
    private final UUID c3 = UUID.randomUUID();
    private final UUID c4 = UUID.randomUUID();

    private SearchCandidate candidate(UUID id, double rawScore) {
        return new SearchCandidate(id, "book", 1, "text", rawScore);
    }

    @Test
    void fusesByPositionAndSumsSharedCandidates() {
        List<SearchCandidate> vector = List.of(candidate(c1, 0.9), candidate(c2, 0.1), candidate(c3, 0.05));
        List<SearchCandidate> lexical = List.of(candidate(c2, 0.8), candidate(c4, 0.7));

        List<SearchCandidate> fused = rrf.fuse(List.of(vector, lexical), 60);

        // c2 está em ambas (rank2 vetorial + rank1 lexical) → maior score; depois c1, c4, c3
        assertThat(fused.stream().map(SearchCandidate::chunkId).toList())
                .containsExactly(c2, c1, c4, c3);
        assertThat(fused.get(0).score()).isEqualTo(1.0 / 62 + 1.0 / 61);
    }

    @Test
    void deterministicForSameInput() {
        List<SearchCandidate> a = List.of(candidate(c1, 0.1), candidate(c2, 0.2));
        List<SearchCandidate> b = List.of(candidate(c3, 0.9));
        List<SearchCandidate> first = rrf.fuse(List.of(a, b), 60);
        List<SearchCandidate> second = rrf.fuse(List.of(a, b), 60);
        assertThat(first.stream().map(SearchCandidate::chunkId).toList())
                .isEqualTo(second.stream().map(SearchCandidate::chunkId).toList());
    }
}
