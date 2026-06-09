package santannaf.dev.books.dataproviders.repository.postgres;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import santannaf.dev.books.AbstractPostgresIT;
import santannaf.dev.books.entities.SearchCandidate;
import santannaf.dev.books.entities.SearchFilters;

/** Integração das buscas vetorial e lexical contra Postgres+pgvector com dados semeados. */
@SpringBootTest
class SearchDataProvidersIT extends AbstractPostgresIT {

    @Autowired
    VectorSearchDataProvider vectorSearch;

    @Autowired
    LexicalSearchDataProvider lexicalSearch;

    @Autowired
    JdbcTemplate jdbc;

    private UUID chunkA;
    private UUID chunkB;

    @BeforeEach
    void seed() {
        jdbc.update("DELETE FROM chunk");
        jdbc.update("DELETE FROM document");
        UUID docId = UUID.randomUUID();
        jdbc.update("INSERT INTO document(id, book, chapter_count, status) VALUES (?,?,?,?)",
                docId, "Arquitetura", 0, "DONE");
        chunkA = insertChunk(docId, 0, "arquitetura de software escalável", 21, hot(0));
        chunkB = insertChunk(docId, 1, "teste unitário em java", 50, hot(1));
    }

    private UUID insertChunk(UUID docId, int ordinal, String content, int page, String vector) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO chunk(id, document_id, ordinal, heading, content, page_from, page_to, "
                        + "token_count, embedding) VALUES (?,?,?,?,?,?,?,?,?::vector)",
                id, docId, ordinal, "H", content, page, page + 1, 4, vector);
        return id;
    }

    private static String hot(int index) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < 1024; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(i == index ? "1" : "0");
        }
        return sb.append(']').toString();
    }

    @Test
    void vectorSearchReturnsNearestWithBookAndPage() {
        float[] query = new float[1024];
        query[0] = 1f; // mais próximo do chunkA

        List<SearchCandidate> results = vectorSearch.search(query, 10, SearchFilters.none());

        assertThat(results).isNotEmpty();
        assertThat(results.get(0).chunkId()).isEqualTo(chunkA);
        assertThat(results.get(0).book()).isEqualTo("Arquitetura");
        assertThat(results.get(0).page()).isEqualTo(21);
        assertThat(results.get(0).score()).isGreaterThan(results.get(results.size() - 1).score());
    }

    @Test
    void lexicalSearchMatchesTermWithBookAndPage() {
        List<SearchCandidate> results = lexicalSearch.search("arquitetura", 10, SearchFilters.none());

        assertThat(results).extracting(SearchCandidate::chunkId).contains(chunkA);
        assertThat(results).noneMatch(c -> c.chunkId().equals(chunkB));
        assertThat(results.get(0).book()).isEqualTo("Arquitetura");
        assertThat(results.get(0).page()).isEqualTo(21);
    }

    @Test
    void filterByBookRestrictsResults() {
        float[] query = new float[1024];
        query[0] = 1f;
        assertThat(vectorSearch.search(query, 10, new SearchFilters("Arquitetura"))).isNotEmpty();
        assertThat(vectorSearch.search(query, 10, new SearchFilters("Outro"))).isEmpty();
    }
}
