package santannaf.dev.books.dataproviders.repository.postgres;

import java.util.Optional;
import org.springframework.stereotype.Repository;
import santannaf.dev.books.entities.ExtractionJob;
import santannaf.dev.books.entities.ExtractionStatus;
import santannaf.dev.books.entities.ExtractorName;
import santannaf.dev.books.providers.FindExtractionJobProvider;
import santannaf.dev.books.providers.SaveExtractionJobProvider;

/**
 * Persiste o extraction job no Postgres (Spring Data JDBC), implementando as portas existentes.
 *
 * {@code save} é um upsert por {@code job_id}: salvar o mesmo job (RUNNING → DONE/FAILED) atualiza a
 * mesma linha em vez de duplicar. A tradução entidade ↔ record vive só aqui (infraestrutura).
 */
@Repository
public class PostgresExtractionJobDataProvider implements SaveExtractionJobProvider, FindExtractionJobProvider {

    private final ExtractionJobRepository repository;

    public PostgresExtractionJobDataProvider(ExtractionJobRepository repository) {
        this.repository = repository;
    }

    @Override
    public void save(ExtractionJob job) {
        String status = job.status().name();
        String extractor = job.extractorUsed() == null ? null : job.extractorUsed().name();

        ExtractionJobRecord record = repository.findByJobId(job.id())
                .map(existing -> existing.withState(status, extractor, job.markdownPath(), job.error()))
                .orElseGet(() -> ExtractionJobRecord.create(
                        job.id(), job.book(), job.pdfPath(), status, extractor, job.markdownPath(), job.error()));

        repository.save(record);
    }

    @Override
    public Optional<ExtractionJob> find(String jobId) {
        return repository.findByJobId(jobId).map(PostgresExtractionJobDataProvider::toEntity);
    }

    private static ExtractionJob toEntity(ExtractionJobRecord record) {
        return new ExtractionJob(
                record.jobId(),
                record.book(),
                record.pdfPath(),
                ExtractionStatus.fromWire(record.status()),
                ExtractorName.fromWire(record.extractorUsed()),
                record.markdownPath(),
                record.error());
    }
}
