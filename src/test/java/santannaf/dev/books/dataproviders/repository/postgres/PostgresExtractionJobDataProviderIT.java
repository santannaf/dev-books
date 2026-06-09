package santannaf.dev.books.dataproviders.repository.postgres;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import santannaf.dev.books.AbstractPostgresIT;
import santannaf.dev.books.entities.ExtractionJob;
import santannaf.dev.books.entities.ExtractionStatus;
import santannaf.dev.books.entities.ExtractorName;

/** Integração do job store no Postgres: save/find e upsert por job_id (RUNNING → DONE). */
@SpringBootTest
class PostgresExtractionJobDataProviderIT extends AbstractPostgresIT {

    @Autowired
    PostgresExtractionJobDataProvider provider;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void clean() {
        jdbc.update("DELETE FROM extraction_jobs");
    }

    @Test
    void saveThenFindRoundtrip() {
        provider.save(ExtractionJob.running("job-1", "Effective_Java", "input/books/Effective_Java.pdf"));

        Optional<ExtractionJob> found = provider.find("job-1");

        assertThat(found).isPresent();
        ExtractionJob job = found.get();
        assertThat(job.id()).isEqualTo("job-1");
        assertThat(job.book()).isEqualTo("Effective_Java");
        assertThat(job.pdfPath()).isEqualTo("input/books/Effective_Java.pdf");
        assertThat(job.status()).isEqualTo(ExtractionStatus.RUNNING);
    }

    @Test
    void findUnknownReturnsEmpty() {
        assertThat(provider.find("nope")).isEmpty();
    }

    @Test
    void saveIsUpsertByJobId_runningThenDone() {
        provider.save(ExtractionJob.running("job-2", "DDD", "input/books/DDD.pdf"));
        provider.save(ExtractionJob.running("job-2", "DDD", "input/books/DDD.pdf")
                .completed(ExtractorName.MARKER, "shared/markdown/DDD/document.md"));

        Integer rows = jdbc.queryForObject(
                "SELECT count(*) FROM extraction_jobs WHERE job_id = 'job-2'", Integer.class);
        assertThat(rows).as("uma única linha por job_id (upsert)").isEqualTo(1);

        ExtractionJob job = provider.find("job-2").orElseThrow();
        assertThat(job.status()).isEqualTo(ExtractionStatus.DONE);
        assertThat(job.extractorUsed()).isEqualTo(ExtractorName.MARKER);
        assertThat(job.markdownPath()).isEqualTo("shared/markdown/DDD/document.md");
    }

    @Test
    void primaryKeyIsUuidDistinctFromJobId() {
        provider.save(ExtractionJob.running("job-3", "B", "p.pdf"));
        String id = jdbc.queryForObject("SELECT id::text FROM extraction_jobs WHERE job_id = 'job-3'", String.class);
        // PK é UUID (parseável) e diferente do job_id de negócio.
        assertThat(java.util.UUID.fromString(id)).isNotNull();
        assertThat(id).isNotEqualTo("job-3");
    }
}
