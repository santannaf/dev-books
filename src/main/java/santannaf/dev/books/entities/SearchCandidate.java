package santannaf.dev.books.entities;

import java.util.UUID;

/**
 * Um candidato de busca (resultado de uma recuperação ou do ranking final).
 * {@code page} = page_from do chunk; {@code score} significa o ranking da etapa corrente.
 */
public record SearchCandidate(UUID chunkId, String book, Integer page, String text, double score) {

    public SearchCandidate withScore(double newScore) {
        return new SearchCandidate(chunkId, book, page, text, newScore);
    }
}
