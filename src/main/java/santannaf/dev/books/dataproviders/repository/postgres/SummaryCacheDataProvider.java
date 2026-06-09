package santannaf.dev.books.dataproviders.repository.postgres;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import santannaf.dev.books.providers.CachedChapterSummary;
import santannaf.dev.books.providers.SummaryCacheProvider;

/**
 * Cache de resumos no Postgres via JdbcTemplate. Upsert por chave natural ({@code (document_id,
 * ordinal)} p/ capítulo; {@code document_id} p/ visão geral) — escritas concorrentes de capítulos
 * diferentes não conflitam. A invalidação é por {@code content_hash}: o caso de uso só reaproveita
 * quando o hash bate. {@code ON DELETE CASCADE} (FK a {@code document}) limpa o cache de um livro
 * removido.
 */
@Repository
public class SummaryCacheDataProvider implements SummaryCacheProvider {

    private final JdbcTemplate jdbc;

    public SummaryCacheDataProvider(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Map<Integer, CachedChapterSummary> findChapterSummaries(UUID documentId) {
        Map<Integer, CachedChapterSummary> byOrdinal = new HashMap<>();
        jdbc.query(
                "SELECT ordinal, content_hash, summary, insufficient FROM chapter_summary WHERE document_id = ?",
                rs -> {
                    byOrdinal.put(rs.getInt("ordinal"), new CachedChapterSummary(
                            rs.getString("content_hash"), rs.getString("summary"), rs.getBoolean("insufficient")));
                },
                documentId);
        return byOrdinal;
    }

    @Override
    public void saveChapterSummary(UUID documentId, int ordinal, CachedChapterSummary summary) {
        jdbc.update(
                "INSERT INTO chapter_summary(document_id, ordinal, content_hash, summary, insufficient) "
                        + "VALUES (?,?,?,?,?) "
                        + "ON CONFLICT (document_id, ordinal) DO UPDATE SET "
                        + "content_hash = EXCLUDED.content_hash, summary = EXCLUDED.summary, "
                        + "insufficient = EXCLUDED.insufficient", // created_at imutável (mantém a 1ª gravação)
                documentId, ordinal, summary.contentHash(), summary.summary(), summary.insufficient());
    }

    @Override
    public void deleteChapterSummariesFrom(UUID documentId, int firstStaleOrdinal) {
        jdbc.update("DELETE FROM chapter_summary WHERE document_id = ? AND ordinal >= ?",
                documentId, firstStaleOrdinal);
    }

    @Override
    public Optional<String> findBookOverview(UUID documentId, String contentHash) {
        try {
            String overview = jdbc.queryForObject(
                    "SELECT overview FROM book_summary WHERE document_id = ? AND content_hash = ?",
                    String.class, documentId, contentHash);
            return Optional.ofNullable(overview);
        } catch (EmptyResultDataAccessException miss) {
            return Optional.empty(); // ausente ou hash obsoleto → recomputar
        }
    }

    @Override
    public void saveBookOverview(UUID documentId, String contentHash, String overview) {
        jdbc.update(
                "INSERT INTO book_summary(document_id, content_hash, overview) VALUES (?,?,?) "
                        + "ON CONFLICT (document_id) DO UPDATE SET "
                        + "content_hash = EXCLUDED.content_hash, overview = EXCLUDED.overview", // created_at imutável
                documentId, contentHash, overview);
    }
}
