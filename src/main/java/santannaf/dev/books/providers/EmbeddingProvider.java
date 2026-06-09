package santannaf.dev.books.providers;

import java.util.List;

/** Port: gera embeddings (vetores) para uma lista de textos, na mesma ordem. */
public interface EmbeddingProvider {

    List<float[]> embed(List<String> texts);
}
