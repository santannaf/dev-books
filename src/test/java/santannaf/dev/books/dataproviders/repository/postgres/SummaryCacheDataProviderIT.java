package santannaf.dev.books.dataproviders.repository.postgres;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import santannaf.dev.books.AbstractPostgresIT;
import santannaf.dev.books.entities.ChapterKind;
import santannaf.dev.books.entities.Document;
import santannaf.dev.books.entities.DocumentChapter;
import santannaf.dev.books.providers.CachedChapterSummary;
import santannaf.dev.books.providers.FindDocumentProvider;
import santannaf.dev.books.providers.SummaryCacheProvider;

/**
 * Integração (Testcontainers, Postgres real) da leitura de capítulos via {@link FindDocumentProvider}
 * e do cache de resumos via {@link SummaryCacheProvider} — incluindo a migration V6 aplicada pelo
 * Flyway no boot, o upsert por chave natural e a invalidação por {@code content_hash}.
 */
@SpringBootTest
class SummaryCacheDataProviderIT extends AbstractPostgresIT {

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    SummaryCacheProvider summaryCache;

    @Autowired
    FindDocumentProvider findDocument;

    @BeforeEach
    void clean() {
        jdbc.execute("TRUNCATE document CASCADE"); // cascata limpa capítulos, chunks e o cache de resumos
    }

    private UUID insertDocument(String book, int chapterCount) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO document(id, book, chapter_count, status) VALUES (?,?,?, 'DONE')",
                id, book, chapterCount);
        return id;
    }

    private void insertChapter(UUID documentId, int ordinal, ChapterKind kind, Integer number,
                               String title, String content) {
        jdbc.update("INSERT INTO document_chapter(document_id, ordinal, kind, number, title, content) "
                        + "VALUES (?,?,?,?,?,?)",
                documentId, ordinal, kind.name(), number, title, content);
    }

    @Test
    void readsChaptersOrderedWithContent() {
        UUID id = insertDocument("book-a", 2);
        insertChapter(id, 0, ChapterKind.PREFACE, null, "Prefácio", "conteudo do prefacio");
        insertChapter(id, 1, ChapterKind.CHAPTER, 1, "Capítulo 1", "conteudo do capitulo 1");

        Optional<Document> found = findDocument.findByBook("book-a");

        assertThat(found).isPresent();
        assertThat(found.get().chapters()).hasSize(2);
        DocumentChapter preface = found.get().chapters().get(0);
        assertThat(preface.ordinal()).isZero();
        assertThat(preface.kind()).isEqualTo(ChapterKind.PREFACE);
        assertThat(preface.number()).isNull();
        assertThat(preface.content()).isEqualTo("conteudo do prefacio");
        DocumentChapter chapter1 = found.get().chapters().get(1);
        assertThat(chapter1.number()).isEqualTo(1);
        assertThat(chapter1.content()).isEqualTo("conteudo do capitulo 1");
    }

    @Test
    void listBooksReturnsIngestedNamesOrdered() {
        insertDocument("zeta-book", 0);
        insertDocument("alpha-book", 0);

        assertThat(findDocument.listBooks()).containsExactly("alpha-book", "zeta-book"); // ORDER BY book
    }

    @Test
    void chapterSummaryRoundTripsAndUpserts() {
        UUID id = insertDocument("book-b", 1);
        insertChapter(id, 0, ChapterKind.CHAPTER, 1, "Cap 1", "qualquer conteudo");

        summaryCache.saveChapterSummary(id, 0, new CachedChapterSummary("hash-1", "resumo 1", false));
        Map<Integer, CachedChapterSummary> first = summaryCache.findChapterSummaries(id);
        assertThat(first).containsOnlyKeys(0);
        assertThat(first.get(0)).isEqualTo(new CachedChapterSummary("hash-1", "resumo 1", false));

        // Upsert: re-ingerir muda o hash → a mesma linha é atualizada (sem duplicar).
        summaryCache.saveChapterSummary(id, 0, new CachedChapterSummary("hash-2", "resumo 2", true));
        Map<Integer, CachedChapterSummary> second = summaryCache.findChapterSummaries(id);
        assertThat(second).containsOnlyKeys(0);
        assertThat(second.get(0)).isEqualTo(new CachedChapterSummary("hash-2", "resumo 2", true));
    }

    @Test
    void bookOverviewIsInvalidatedByContentHash() {
        UUID id = insertDocument("book-c", 1);

        assertThat(summaryCache.findBookOverview(id, "hash-1")).isEmpty();

        summaryCache.saveBookOverview(id, "hash-1", "visão geral v1");
        assertThat(summaryCache.findBookOverview(id, "hash-1")).contains("visão geral v1");
        assertThat(summaryCache.findBookOverview(id, "hash-outro")).isEmpty(); // hash obsoleto → recomputar

        summaryCache.saveBookOverview(id, "hash-2", "visão geral v2");
        assertThat(summaryCache.findBookOverview(id, "hash-2")).contains("visão geral v2");
        assertThat(summaryCache.findBookOverview(id, "hash-1")).isEmpty(); // hash antigo não bate mais
    }
}
