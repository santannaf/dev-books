package santannaf.dev.books.entities;

/**
 * Resumo de um capítulo. {@code ordinal} é a posição no livro (chave estável, espelha
 * {@code document_chapter.ordinal}); {@code number} é o número do capítulo (nulo p/ prefácio).
 * {@code insufficient} marca honestamente um capítulo sem conteúdo suficiente para resumir.
 */
public record ChapterSummary(
        int ordinal,
        ChapterKind kind,
        Integer number,
        String title,
        String summary,
        boolean insufficient) {
}
