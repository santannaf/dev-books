package santannaf.dev.books.entrypoint.controller.api;

import java.util.List;
import santannaf.dev.books.entities.Citation;

/** Citação rastreável devolvida ao cliente: marcador {@code [n]} → livro/página/score. */
public record CitationDto(int marker, String book, Integer page, double score) {

    /** Converte as citações do domínio para o DTO exposto na API. */
    static List<CitationDto> from(List<Citation> citations) {
        return citations.stream()
                .map(c -> new CitationDto(c.marker(), c.book(), c.page(), c.score()))
                .toList();
    }
}
