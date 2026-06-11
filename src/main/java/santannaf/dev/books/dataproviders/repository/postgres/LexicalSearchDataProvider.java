package santannaf.dev.books.dataproviders.repository.postgres;

import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import santannaf.dev.books.entities.SearchCandidate;
import santannaf.dev.books.entities.SearchFilters;
import santannaf.dev.books.providers.LexicalSearchProvider;

/** Recuperação lexical (full-text PT-BR do Postgres), com JOIN em document para book/page. */
@Repository
public class LexicalSearchDataProvider implements LexicalSearchProvider {

    private static final String CONFIG = "portuguese";

    // SQL 100% constante (valores só via ?): duas variantes, com e sem o filtro de livro.
    private static final String SELECT =
            "SELECT c.id, d.book, c.page_from, c.content, "
                    + "ts_rank(to_tsvector('" + CONFIG + "', c.content), websearch_to_tsquery('" + CONFIG + "', ?)) AS score "
                    + "FROM chunk c JOIN document d ON d.id = c.document_id "
                    + "WHERE to_tsvector('" + CONFIG + "', c.content) @@ websearch_to_tsquery('" + CONFIG + "', ?)";
    private static final String ORDER_LIMIT = " ORDER BY score DESC LIMIT ?";
    private static final String SQL_ALL_BOOKS = SELECT + ORDER_LIMIT;
    private static final String SQL_ONE_BOOK = SELECT + ChunkSearchSql.AND_BOOK + ORDER_LIMIT;

    private static final RowMapper<SearchCandidate> CANDIDATE =
            (rs, _) -> ChunkSearchSql.candidate(rs, rs.getDouble("score"));

    private final JdbcTemplate jdbc;

    public LexicalSearchDataProvider(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<SearchCandidate> search(String query, int k, SearchFilters filters) {
        if (filters != null && filters.hasBook()) {
            return jdbc.query(SQL_ONE_BOOK, CANDIDATE, query, query, filters.book(), k);
        }
        return jdbc.query(SQL_ALL_BOOKS, CANDIDATE, query, query, k);
    }
}
