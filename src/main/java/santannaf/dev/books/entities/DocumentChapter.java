package santannaf.dev.books.entities;

/**
 * Um capítulo de um {@link Document}, parseado do {@code document.md} por capítulo.
 *
 * @param ordinal  ordem no documento (0-based)
 * @param kind     PREFACE ou CHAPTER
 * @param number   número do capítulo (nulo para prefácio)
 * @param title    título do capítulo (traduzido)
 * @param pageFrom página inicial de origem (pode ser nulo se ausente no Markdown)
 * @param pageTo   página final de origem (pode ser nulo)
 * @param content  corpo do capítulo em Markdown
 */
public record DocumentChapter(
        int ordinal,
        ChapterKind kind,
        Integer number,
        String title,
        Integer pageFrom,
        Integer pageTo,
        String content) {
}
