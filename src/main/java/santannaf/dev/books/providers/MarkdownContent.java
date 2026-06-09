package santannaf.dev.books.providers;

/** Conteúdo do document.md de um livro pronto para ingestão. */
public record MarkdownContent(String markdownPath, String text) {
}
