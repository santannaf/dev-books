package santannaf.dev.books.dataproviders.repository.postgres;

import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import santannaf.dev.books.entities.SearchCandidate;
import santannaf.dev.books.entities.SearchFilters;
import santannaf.dev.books.providers.VectorSearchProvider;

/** Recuperação vetorial (KNN cosseno no pgvector), com JOIN em document para book/page. */
@Repository
public class VectorSearchDataProvider implements VectorSearchProvider {

    // SQL 100% constante (valores só via ?): duas variantes, com e sem o filtro de livro.
    private static final String SELECT =
            "SELECT c.id, d.book, c.page_from, c.content, (c.embedding <=> ?::vector) AS distance "
                    + "FROM chunk c JOIN document d ON d.id = c.document_id "
                    + "WHERE c.embedding IS NOT NULL";
    private static final String ORDER_LIMIT = " ORDER BY distance LIMIT ?";
    private static final String SQL_ALL_BOOKS = SELECT + ORDER_LIMIT;
    private static final String SQL_ONE_BOOK = SELECT + ChunkSearchSql.AND_BOOK + ORDER_LIMIT;

    private static final RowMapper<SearchCandidate> CANDIDATE =
            (rs, _) -> ChunkSearchSql.candidate(rs, 1.0 - rs.getDouble("distance"));

    private final JdbcTemplate jdbc;

    public VectorSearchDataProvider(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<SearchCandidate> search(float[] queryVector, int k, SearchFilters filters) {
        String vector = PgVector.literal(queryVector);
        if (filters != null && filters.hasBook()) {
            return jdbc.query(SQL_ONE_BOOK, CANDIDATE, vector, filters.book(), k);
        }
        return jdbc.query(SQL_ALL_BOOKS, CANDIDATE, vector, k);
    }
}
