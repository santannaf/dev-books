package santannaf.dev.books.entities;

import java.util.List;

/**
 * Resumo de um livro: visão geral (reduce) + um resumo por capítulo (map), na ordem do livro.
 */
public record BookSummary(String book, String overview, List<ChapterSummary> chapters) {

    public BookSummary {
        chapters = chapters == null ? List.of() : List.copyOf(chapters);
    }
}
