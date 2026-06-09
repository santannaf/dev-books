package santannaf.dev.books.usecases;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import santannaf.dev.books.entities.SearchCandidate;

/**
 * Reciprocal Rank Fusion (domínio puro, determinístico): funde rankings somando, por chunk,
 * {@code 1 / (rrfK + rank)} (rank base 1) sobre as listas em que aparece. Usa só a posição,
 * independente da escala dos scores de origem; dedup por chunkId.
 */
public final class ReciprocalRankFusion {

    public List<SearchCandidate> fuse(List<List<SearchCandidate>> rankings, int rrfK) {
        Map<UUID, Double> scores = new LinkedHashMap<>();
        Map<UUID, SearchCandidate> byId = new LinkedHashMap<>();

        for (List<SearchCandidate> ranking : rankings) {
            for (int i = 0; i < ranking.size(); i++) {
                SearchCandidate candidate = ranking.get(i);
                scores.merge(candidate.chunkId(), 1.0 / (rrfK + (i + 1)), Double::sum);
                byId.putIfAbsent(candidate.chunkId(), candidate);
            }
        }

        return scores.entrySet().stream()
                .sorted((a, b) -> Double.compare(b.getValue(), a.getValue()))
                .map(entry -> byId.get(entry.getKey()).withScore(entry.getValue()))
                .toList();
    }
}
