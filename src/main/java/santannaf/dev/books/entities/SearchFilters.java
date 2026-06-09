package santannaf.dev.books.entities;

/** Filtros opcionais da busca, aplicados nas duas recuperações. */
public record SearchFilters(String book) {

    public static SearchFilters none() {
        return new SearchFilters(null);
    }

    public boolean hasBook() {
        return book != null && !book.isBlank();
    }
}
