package santannaf.dev.books.providers;

/**
 * Entrada de cache de resumo de capítulo: o {@code contentHash} (do conteúdo do capítulo) é a chave
 * de invalidação — re-ingerir o livro muda o hash e descarta o resumo antigo. {@code insufficient}
 * preserva a marcação honesta de capítulo sem conteúdo.
 */
public record CachedChapterSummary(String contentHash, String summary, boolean insufficient) {
}
