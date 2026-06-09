package santannaf.dev.books.dataproviders.repository.postgres;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import santannaf.dev.books.AbstractPostgresIT;
import santannaf.dev.books.entities.Chunk;

/** Integração do chunk + vetor pgvector: save/find/update/replace e cascade. */
@SpringBootTest
class ChunkRepositoryDataProviderIT extends AbstractPostgresIT {

    @Autowired
    ChunkRepositoryDataProvider provider;

    @Autowired
    JdbcTemplate jdbc;

    private UUID docId;

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM chunk");
        jdbc.update("DELETE FROM document");
        docId = UUID.randomUUID();
        jdbc.update("INSERT INTO document(id, book, chapter_count, status) VALUES (?,?,?,?)",
                docId, "B", 0, "DONE");
    }

    private Chunk chunk(int ordinal, String content) {
        return new Chunk(null, docId, ordinal, "H" + ordinal, content, ordinal, ordinal + 1, 3, null);
    }

    @Test
    void savesUpdatesAndReadsVectorIntact() {
        List<Chunk> saved = provider.replaceForDocument(docId, List.of(chunk(0, "c0"), chunk(1, "c1")));

        float[] vector = new float[1024];
        vector[0] = 0.5f;
        vector[1023] = -0.25f;
        provider.updateEmbedding(saved.get(0).id(), vector);

        List<Chunk> read = provider.findByDocument(docId);
        assertThat(read).hasSize(2);
        assertThat(read.get(0).ordinal()).isEqualTo(0);
        assertThat(read.get(1).ordinal()).isEqualTo(1);
        assertThat(read.get(0).embedding()).hasSize(1024);
        assertThat(read.get(0).embedding()[0]).isEqualTo(0.5f);
        assertThat(read.get(0).embedding()[1023]).isEqualTo(-0.25f);
        assertThat(read.get(1).embedding()).isNull();
    }

    @Test
    void replaceReplacesSetWithoutDuplicating() {
        provider.replaceForDocument(docId, List.of(chunk(0, "a"), chunk(1, "b"), chunk(2, "c")));
        provider.replaceForDocument(docId, List.of(chunk(0, "only")));

        List<Chunk> read = provider.findByDocument(docId);
        assertThat(read).hasSize(1);
        assertThat(read.get(0).content()).isEqualTo("only");
    }

    @Test
    void cascadeOnDocumentDelete() {
        provider.replaceForDocument(docId, List.of(chunk(0, "a")));
        jdbc.update("DELETE FROM document WHERE id = ?", docId);
        assertThat(provider.findByDocument(docId)).isEmpty();
    }

    @Test
    void rejectsVectorOfWrongDimensionAfterV5() {
        // V5 migrou a coluna para vector(1024) — gravar 1536 deve falhar (prova a dimensão do schema).
        List<Chunk> saved = provider.replaceForDocument(docId, List.of(chunk(0, "c0")));
        float[] wrongDim = new float[1536];

        assertThatThrownBy(() -> provider.updateEmbedding(saved.get(0).id(), wrongDim))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
    }
}
