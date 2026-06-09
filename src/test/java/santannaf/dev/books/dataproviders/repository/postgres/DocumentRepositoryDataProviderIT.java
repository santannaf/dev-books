package santannaf.dev.books.dataproviders.repository.postgres;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import santannaf.dev.books.AbstractPostgresIT;
import santannaf.dev.books.entities.ChapterKind;
import santannaf.dev.books.entities.Document;
import santannaf.dev.books.entities.DocumentChapter;
import santannaf.dev.books.entities.ExtractorName;

/** Integração do agregado Document no Postgres: save/findByBook e idempotência por book. */
@SpringBootTest
class DocumentRepositoryDataProviderIT extends AbstractPostgresIT {

    @Autowired
    DocumentRepositoryDataProvider provider;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void clean() {
        jdbc.update("DELETE FROM document");
    }

    private Document document(String book, int chapters) {
        List<DocumentChapter> list = new java.util.ArrayList<>();
        for (int i = 0; i < chapters; i++) {
            list.add(new DocumentChapter(i, i == 0 ? ChapterKind.PREFACE : ChapterKind.CHAPTER,
                    i == 0 ? null : i, "Title " + i, 10 * i + 1, 10 * i + 9, "body " + i));
        }
        return new Document(null, book, "input/books/" + book + ".pdf",
                ExtractorName.MARKER, "pt-BR", "/shared/" + book + "/document.md", list);
    }

    @Test
    void saveThenFindByBook() {
        provider.save(document("DDD", 3));

        Optional<Document> found = provider.findByBook("DDD");

        assertThat(found).isPresent();
        Document doc = found.get();
        assertThat(doc.id()).isNotNull();
        assertThat(doc.extractorUsed()).isEqualTo(ExtractorName.MARKER);
        assertThat(doc.language()).isEqualTo("pt-BR");
        assertThat(doc.chapterCount()).isEqualTo(3);
        assertThat(doc.chapters().get(0).kind()).isEqualTo(ChapterKind.PREFACE);
        assertThat(doc.chapters().get(1).number()).isEqualTo(1);
        assertThat(doc.chapters().get(2).pageFrom()).isEqualTo(21);
    }

    @Test
    void findUnknownReturnsEmpty() {
        assertThat(provider.findByBook("ghost")).isEmpty();
    }

    @Test
    void reingestionReplacesWithoutDuplicating() {
        Document first = provider.save(document("DDD", 3));
        Document second = provider.save(document("DDD", 1));

        Integer docs = jdbc.queryForObject("SELECT count(*) FROM document WHERE book = 'DDD'", Integer.class);
        Integer chapters = jdbc.queryForObject("SELECT count(*) FROM document_chapter", Integer.class);
        assertThat(docs).isEqualTo(1);
        assertThat(chapters).as("capítulos substituídos, não acumulados").isEqualTo(1);
        assertThat(provider.findByBook("DDD").orElseThrow().chapterCount()).isEqualTo(1);
        assertThat(second.id()).as("id estável na re-ingestão").isEqualTo(first.id());
    }

    @Test
    void distinctBooksCoexist() {
        provider.save(document("A", 2));
        provider.save(document("B", 1));
        assertThat(provider.findByBook("A").orElseThrow().chapterCount()).isEqualTo(2);
        assertThat(provider.findByBook("B").orElseThrow().chapterCount()).isEqualTo(1);
    }
}
