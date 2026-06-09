package santannaf.dev.books.dataproviders.repository.postgres;

import org.springframework.data.relational.core.mapping.Column;
import org.springframework.data.relational.core.mapping.Table;

/**
 * Capítulo persistido como filho do agregado {@link DocumentRecord} (Spring Data JDBC).
 * {@code document_id} e {@code ordinal} são gerenciados pelo {@code @MappedCollection} do pai.
 */
@Table("document_chapter")
class DocumentChapterRecord {

    final String kind;
    final Integer number;
    final String title;

    @Column("page_from")
    final Integer pageFrom;

    @Column("page_to")
    final Integer pageTo;

    final String content;

    DocumentChapterRecord(String kind, Integer number, String title, Integer pageFrom, Integer pageTo, String content) {
        this.kind = kind;
        this.number = number;
        this.title = title;
        this.pageFrom = pageFrom;
        this.pageTo = pageTo;
        this.content = content;
    }
}
