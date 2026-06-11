package santannaf.dev.books.dataproviders.repository.postgres;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.PersistenceCreator;
import org.springframework.data.annotation.Transient;
import org.springframework.data.domain.Persistable;
import org.springframework.data.relational.core.mapping.Column;
import org.springframework.data.relational.core.mapping.MappedCollection;
import org.springframework.data.relational.core.mapping.Table;
import santannaf.dev.books.entities.ChapterKind;
import santannaf.dev.books.entities.Document;
import santannaf.dev.books.entities.DocumentChapter;
import santannaf.dev.books.entities.ExtractorName;

/**
 * Agregado de persistência do {@link Document} (Spring Data JDBC): raiz {@code document} +
 * coleção {@code document_chapter} (ordenada por {@code ordinal}). PK UUID gerada em Java.
 * {@code created_at}/{@code updated_at} ficam a cargo dos defaults do banco (não mapeados aqui).
 */
@Table("document")
public class DocumentRecord implements Persistable<UUID> {

    @Id
    private final UUID id;

    private final String book;

    @Column("source_pdf_path")
    private final String sourcePdfPath;

    @Column("extractor_used")
    private final String extractorUsed;

    private final String language;

    @Column("chapter_count")
    private final int chapterCount;

    @Column("markdown_path")
    private final String markdownPath;

    private final String status;

    @MappedCollection(idColumn = "document_id", keyColumn = "ordinal")
    private final List<DocumentChapterRecord> chapters;

    @Transient
    private final boolean isNew;

    @PersistenceCreator
    DocumentRecord(UUID id, String book, String sourcePdfPath, String extractorUsed, String language,
                   int chapterCount, String markdownPath, String status, List<DocumentChapterRecord> chapters) {
        this(id, book, sourcePdfPath, extractorUsed, language, chapterCount, markdownPath, status, chapters, false);
    }

    private DocumentRecord(UUID id, String book, String sourcePdfPath, String extractorUsed, String language,
                           int chapterCount, String markdownPath, String status,
                           List<DocumentChapterRecord> chapters, boolean isNew) {
        this.id = id;
        this.book = book;
        this.sourcePdfPath = sourcePdfPath;
        this.extractorUsed = extractorUsed;
        this.language = language;
        this.chapterCount = chapterCount;
        this.markdownPath = markdownPath;
        this.status = status;
        this.chapters = chapters;
        this.isNew = isNew;
    }

    static DocumentRecord fromDomain(Document document) {
        boolean isNew = document.id() == null;
        UUID id = isNew ? UUID.randomUUID() : document.id();
        List<DocumentChapterRecord> chapterRecords = new ArrayList<>();
        for (DocumentChapter chapter : document.chapters()) {
            chapterRecords.add(new DocumentChapterRecord(
                    chapter.kind().name(), chapter.number(), chapter.title(),
                    chapter.pageFrom(), chapter.pageTo(), chapter.content()));
        }
        String extractor = document.extractorUsed() == null ? null : document.extractorUsed().name();
        return new DocumentRecord(id, document.book(), document.sourcePdfPath(), extractor, document.language(),
                document.chapterCount(), document.markdownPath(), "DONE", chapterRecords, isNew);
    }

    Document toDomain() {
        List<DocumentChapter> domainChapters = new ArrayList<>();
        for (int ordinal = 0; ordinal < chapters.size(); ordinal++) {
            DocumentChapterRecord record = chapters.get(ordinal);
            domainChapters.add(new DocumentChapter(
                    ordinal, ChapterKind.valueOf(record.kind), record.number, record.title,
                    record.pageFrom, record.pageTo, record.content));
        }
        return new Document(id, book, sourcePdfPath, ExtractorName.fromWire(extractorUsed), language,
                markdownPath, domainChapters);
    }

    @Override
    public UUID getId() {
        return id;
    }

    @Override
    public boolean isNew() {
        return isNew;
    }
}
