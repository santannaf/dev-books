package santannaf.dev.books.entities;

/** Parâmetros do chunking. {@code overlapTokens} deve ser menor que {@code maxTokens}. */
public record ChunkingOptions(int maxTokens, int overlapTokens) {

    public ChunkingOptions {
        if (maxTokens <= 0) {
            throw new IllegalArgumentException("maxTokens must be > 0");
        }
        if (overlapTokens < 0 || overlapTokens >= maxTokens) {
            throw new IllegalArgumentException("overlapTokens must be in [0, maxTokens)");
        }
    }
}
