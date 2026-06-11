package santannaf.dev.books.dataproviders.repository.postgres;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;
import santannaf.dev.books.entities.SearchCandidate;

/** Trechos compartilhados das buscas sobre {@code chunk JOIN document} (vetorial e lexical). */
final class ChunkSearchSql {

    /** Filtro opcional por livro — só entra em concatenações CONSTANTES de SQL (valor vai via ?). */
    static final String AND_BOOK = " AND d.book = ?";

    private ChunkSearchSql() {
    }

    /** Mapeia a linha ({@code id, book, page_from, content}) para {@link SearchCandidate} com o score dado. */
    static SearchCandidate candidate(ResultSet rs, double score) throws SQLException {
        return new SearchCandidate(
                rs.getObject("id", UUID.class),
                rs.getString("book"),
                (Integer) rs.getObject("page_from"),
                rs.getString("content"),
                score);
    }
}
