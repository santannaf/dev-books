package santannaf.dev.books.entities;

import java.util.List;
import java.util.UUID;

/**
 * Um livro ingerido como fonte de verdade consultável (parseado do {@code document.md} por capítulo).
 * Imutável; {@code id} é nulo até persistir e preenchido ao recuperar/substituir.
 */
public record Document(
        UUID id,
        String book,
        String sourcePdfPath,
        ExtractorName extractorUsed,
        String language,
        String markdownPath,
        List<DocumentChapter> chapters) {

    public Document {
        chapters = chapters == null ? List.of() : List.copyOf(chapters);
    }

    public int chapterCount() {
        return chapters.size();
    }

    /** Mesma entidade com o {@code id} definido (usado para substituição idempotente por book). */
    public Document withId(UUID newId) {
        return new Document(newId, book, sourcePdfPath, extractorUsed, language, markdownPath, chapters);
    }
}
