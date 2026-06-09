package santannaf.dev.books.usecases;

import java.util.ArrayList;
import java.util.List;
import santannaf.dev.books.entities.SearchCandidate;

/**
 * Maximal Marginal Relevance (domínio puro, determinístico): seleciona {@code k} candidatos
 * equilibrando relevância (score do candidato, normalizado) e diversidade (1 − similaridade de
 * cosseno máxima com os já selecionados), via {@code lambda} em [0,1]. Lambda alto → relevância
 * pura; baixo → diversidade. Evita que um único livro/tema domine o top-K final.
 */
public final class MaximalMarginalRelevance {

    public List<SearchCandidate> select(
            List<SearchCandidate> candidates, List<float[]> embeddings, int k, double lambda) {
        if (candidates.size() != embeddings.size()) {
            throw new IllegalArgumentException("candidates and embeddings size mismatch");
        }
        int limit = Math.min(k, candidates.size());
        if (limit <= 0) {
            return List.of();
        }

        double max = candidates.stream().mapToDouble(SearchCandidate::score).max().orElse(1.0);
        double min = candidates.stream().mapToDouble(SearchCandidate::score).min().orElse(0.0);
        double range = max - min;

        List<Integer> remaining = new ArrayList<>();
        for (int i = 0; i < candidates.size(); i++) {
            remaining.add(i);
        }
        List<Integer> selected = new ArrayList<>(limit);

        while (selected.size() < limit && !remaining.isEmpty()) {
            int best = -1;
            double bestMmr = Double.NEGATIVE_INFINITY;
            for (int idx : remaining) {
                double relevance = range == 0 ? 1.0 : (candidates.get(idx).score() - min) / range;
                double maxSim = 0.0;
                for (int sel : selected) {
                    maxSim = Math.max(maxSim, cosine(embeddings.get(idx), embeddings.get(sel)));
                }
                double mmr = lambda * relevance - (1 - lambda) * maxSim;
                if (mmr > bestMmr) {
                    bestMmr = mmr;
                    best = idx;
                }
            }
            selected.add(best);
            remaining.remove(Integer.valueOf(best));
        }

        List<SearchCandidate> out = new ArrayList<>(selected.size());
        for (int idx : selected) {
            out.add(candidates.get(idx));
        }
        return out;
    }

    static double cosine(float[] a, float[] b) {
        double dot = 0.0;
        double na = 0.0;
        double nb = 0.0;
        int n = Math.min(a.length, b.length);
        for (int i = 0; i < n; i++) {
            dot += a[i] * b[i];
            na += a[i] * a[i];
            nb += b[i] * b[i];
        }
        return (na == 0.0 || nb == 0.0) ? 0.0 : dot / (Math.sqrt(na) * Math.sqrt(nb));
    }
}
