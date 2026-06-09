package santannaf.dev.books.dataproviders.repository.postgres;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import santannaf.dev.books.entities.SearchCandidate;
import santannaf.dev.books.entities.SearchFilters;
import santannaf.dev.books.providers.VectorSearchProvider;

/** Recuperação vetorial (KNN cosseno no pgvector), com JOIN em document para book/page. */
@Repository
public class VectorSearchDataProvider implements VectorSearchProvider {

    private final JdbcTemplate jdbc;

    public VectorSearchDataProvider(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<SearchCandidate> search(float[] queryVector, int k, SearchFilters filters) {
        StringBuilder sql = new StringBuilder(
                "SELECT c.id, d.book, c.page_from, c.content, (c.embedding <=> ?::vector) AS distance "
                        + "FROM chunk c JOIN document d ON d.id = c.document_id "
                        + "WHERE c.embedding IS NOT NULL");
        List<Object> params = new ArrayList<>();
        params.add(toVectorLiteral(queryVector));
        if (filters != null && filters.hasBook()) {
            sql.append(" AND d.book = ?");
            params.add(filters.book());
        }
        sql.append(" ORDER BY distance LIMIT ?");
        params.add(k);

        return jdbc.query(sql.toString(), (rs, row) -> new SearchCandidate(
                rs.getObject("id", UUID.class),
                rs.getString("book"),
                (Integer) rs.getObject("page_from"),
                rs.getString("content"),
                1.0 - rs.getDouble("distance")), params.toArray());
    }

    private static String toVectorLiteral(float[] vector) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < vector.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(vector[i]);
        }
        return sb.append(']').toString();
    }
}
