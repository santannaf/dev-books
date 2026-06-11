package santannaf.dev.books.dataproviders.repository.postgres;

import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.PersistenceCreator;
import org.springframework.data.annotation.Transient;
import org.springframework.data.domain.Persistable;
import org.springframework.data.relational.core.mapping.Column;
import org.springframework.data.relational.core.mapping.Table;

/**
 * Linha de persistência do extraction job (Spring Data JDBC).
 * PK UUID gerada em Java; o {@code job_id} (id compartilhado com o serviço Python) é coluna única,
 * distinta da PK. Implementa {@link Persistable} para que um registro novo seja tratado como INSERT
 * (id já preenchido em Java) e um existente como UPDATE.
 */
@Table("extraction_jobs")
public class ExtractionJobRecord implements Persistable<UUID> {

    @Id
    private final UUID id;

    @Column("job_id")
    private final String jobId;

    private final String book;

    @Column("pdf_path")
    private final String pdfPath;

    private final String status;

    @Column("extractor_used")
    private final String extractorUsed;

    @Column("markdown_path")
    private final String markdownPath;

    private final String error;

    @Column("created_at")
    private final OffsetDateTime createdAt;

    @Column("updated_at")
    private final OffsetDateTime updatedAt;

    @Transient
    private final boolean isNew;

    /** Construtor de reconstrução vindo do banco (Spring Data) — isNew = false. */
    @PersistenceCreator
    ExtractionJobRecord(UUID id, String jobId, String book, String pdfPath, String status,
                        String extractorUsed, String markdownPath, String error,
                        OffsetDateTime createdAt, OffsetDateTime updatedAt) {
        this(id, jobId, book, pdfPath, status, extractorUsed, markdownPath, error, createdAt, updatedAt, false);
    }

    private ExtractionJobRecord(UUID id, String jobId, String book, String pdfPath, String status,
                                String extractorUsed, String markdownPath, String error,
                                OffsetDateTime createdAt, OffsetDateTime updatedAt, boolean isNew) {
        this.id = id;
        this.jobId = jobId;
        this.book = book;
        this.pdfPath = pdfPath;
        this.status = status;
        this.extractorUsed = extractorUsed;
        this.markdownPath = markdownPath;
        this.error = error;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.isNew = isNew;
    }

    /** Novo registro: UUID gerado em Java, timestamps = agora, isNew = true (→ INSERT). */
    static ExtractionJobRecord create(String jobId, String book, String pdfPath, String status,
                                      String extractorUsed, String markdownPath, String error) {
        OffsetDateTime now = OffsetDateTime.now();
        return new ExtractionJobRecord(
                UUID.randomUUID(), jobId, book, pdfPath, status, extractorUsed, markdownPath, error, now, now, true);
    }

    /** Atualização reusando a mesma linha (PK + created_at preservados, updated_at = agora, isNew = false → UPDATE). */
    ExtractionJobRecord withState(String status, String extractorUsed, String markdownPath, String error) {
        return new ExtractionJobRecord(
                id, jobId, book, pdfPath, status, extractorUsed, markdownPath, error, createdAt, OffsetDateTime.now(), false);
    }

    @Override
    public UUID getId() {
        return id;
    }

    @Override
    public boolean isNew() {
        return isNew;
    }

    String jobId() {
        return jobId;
    }

    String book() {
        return book;
    }

    String pdfPath() {
        return pdfPath;
    }

    String status() {
        return status;
    }

    String extractorUsed() {
        return extractorUsed;
    }

    String markdownPath() {
        return markdownPath;
    }

    String error() {
        return error;
    }
}
