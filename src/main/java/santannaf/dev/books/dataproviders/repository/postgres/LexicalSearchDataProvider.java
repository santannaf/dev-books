package santannaf.dev.books.dataproviders.repository.postgres;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import santannaf.dev.books.entities.SearchCandidate;
import santannaf.dev.books.entities.SearchFilters;
import santannaf.dev.books.providers.LexicalSearchProvider;

/** Recuperação lexical (full-text PT-BR do Postgres), com JOIN em document para book/page. */
@Repository
public class LexicalSearchDataProvider implements LexicalSearchProvider {

    private static final String CONFIG = "portuguese";

    private final JdbcTemplate jdbc;

    public LexicalSearchDataProvider(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<SearchCandidate> search(String query, int k, SearchFilters filters) {
        StringBuilder sql = new StringBuilder(
                "SELECT c.id, d.book, c.page_from, c.content, "
                        + "ts_rank(to_tsvector('" + CONFIG + "', c.content), websearch_to_tsquery('" + CONFIG + "', ?)) AS score "
                        + "FROM chunk c JOIN document d ON d.id = c.document_id "
                        + "WHERE to_tsvector('" + CONFIG + "', c.content) @@ websearch_to_tsquery('" + CONFIG + "', ?)");
        List<Object> params = new ArrayList<>();
        params.add(query);
        params.add(query);
        if (filters != null && filters.hasBook()) {
            sql.append(" AND d.book = ?");
            params.add(filters.book());
        }
        sql.append(" ORDER BY score DESC LIMIT ?");
        params.add(k);

        return jdbc.query(sql.toString(), (rs, row) -> new SearchCandidate(
                rs.getObject("id", UUID.class),
                rs.getString("book"),
                (Integer) rs.getObject("page_from"),
                rs.getString("content"),
                rs.getDouble("score")), params.toArray());
    }
}
