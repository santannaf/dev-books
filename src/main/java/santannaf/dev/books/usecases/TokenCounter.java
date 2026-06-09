package santannaf.dev.books.usecases;

/** Contador de tokens heurístico (≈ palavras), desacoplado do tokenizer do modelo. */
public final class TokenCounter {

    public int count(String text) {
        if (text == null || text.isBlank()) {
            return 0;
        }
        return text.trim().split("\\s+").length;
    }
}
