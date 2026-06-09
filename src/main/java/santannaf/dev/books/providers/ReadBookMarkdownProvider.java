package santannaf.dev.books.providers;

/**
 * Port da ingestão: lê o document.md de um livro do diretório compartilhado, só quando status.json = DONE.
 *
 * (Distinto do {@link ReadMarkdownProvider} do Proposal 01, que lê por caminho; este lê por book e
 * valida a prontidão da extração.)
 */
public interface ReadBookMarkdownProvider {

    /**
     * @throws santannaf.dev.books.exceptions.ExtractionNotReadyException se não estiver DONE (RUNNING/FAILED/ausente)
     * @throws santannaf.dev.books.exceptions.MarkdownNotFoundException   se DONE mas document.md ausente/ilegível
     */
    MarkdownContent read(String book);
}
