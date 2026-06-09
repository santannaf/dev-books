package santannaf.dev.books.entities;

/** Uma citação rastreável ligada ao marcador {@code [marker]} que o modelo usou. */
public record Citation(int marker, String book, Integer page, double score) {
}
