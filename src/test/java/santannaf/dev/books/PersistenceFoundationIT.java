package santannaf.dev.books;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/** Confirma que o Flyway aplicou as migrations e que a extensão pgvector está disponível. */
@SpringBootTest
class PersistenceFoundationIT extends AbstractPostgresIT {

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void flywayAppliedV1Migration() {
        Integer applied = jdbc.queryForObject(
                "SELECT count(*) FROM flyway_schema_history WHERE version = '1' AND success = true", Integer.class);
        assertThat(applied).isEqualTo(1);
    }

    @Test
    void pgvectorExtensionIsInstalled() {
        Integer ext = jdbc.queryForObject(
                "SELECT count(*) FROM pg_extension WHERE extname = 'vector'", Integer.class);
        assertThat(ext).isEqualTo(1);
    }

    @Test
    void extractionJobsTableExists() {
        String table = jdbc.queryForObject("SELECT to_regclass('extraction_jobs')::text", String.class);
        assertThat(table).isEqualTo("extraction_jobs");
    }

    @Test
    void vectorTypeIsUsable() {
        // Garante que o tipo `vector` existe e é utilizável (fases futuras). Não cria tabela de embedding.
        Integer dims = jdbc.queryForObject("SELECT vector_dims('[1,2,3]'::vector)", Integer.class);
        assertThat(dims).isEqualTo(3);
    }
}
