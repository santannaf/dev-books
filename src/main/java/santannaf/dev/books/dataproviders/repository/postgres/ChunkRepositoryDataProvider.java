package santannaf.dev.books.dataproviders.repository.postgres;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import santannaf.dev.books.entities.Chunk;
import santannaf.dev.books.providers.FindChunksByDocumentProvider;
import santannaf.dev.books.providers.SaveChunkProvider;

/**
 * Persiste chunks no Postgres via JdbcTemplate (controle direto do tipo {@code vector} do pgvector:
 * grava com {@code ?::vector} e lê com {@code embedding::text}). Substituição por documento + update
 * de embedding por chunk.
 */
@Repository
public class ChunkRepositoryDataProvider implements SaveChunkProvider, FindChunksByDocumentProvider {

    private final JdbcTemplate jdbc;

    public ChunkRepositoryDataProvider(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional
    public List<Chunk> replaceForDocument(UUID documentId, List<Chunk> chunks) {
        jdbc.update("DELETE FROM chunk WHERE document_id = ?", documentId);
        List<Chunk> saved = new ArrayList<>(chunks.size());
        for (Chunk chunk : chunks) {
            UUID id = UUID.randomUUID();
            jdbc.update(
                    "INSERT INTO chunk(id, document_id, ordinal, heading, content, page_from, page_to, token_count) "
                            + "VALUES (?,?,?,?,?,?,?,?)",
                    id, documentId, chunk.ordinal(), chunk.heading(), chunk.content(),
                    chunk.pageFrom(), chunk.pageTo(), chunk.tokenCount());
            saved.add(chunk.withId(id));
        }
        return saved;
    }

    @Override
    public void updateEmbedding(UUID chunkId, float[] embedding) {
        jdbc.update("UPDATE chunk SET embedding = ?::vector WHERE id = ?", toVectorLiteral(embedding), chunkId);
    }

    @Override
    public List<Chunk> findByDocument(UUID documentId) {
        return jdbc.query(
                "SELECT id, document_id, ordinal, heading, content, page_from, page_to, token_count, "
                        + "embedding::text AS emb FROM chunk WHERE document_id = ? ORDER BY ordinal",
                (rs, row) -> new Chunk(
                        rs.getObject("id", UUID.class),
                        rs.getObject("document_id", UUID.class),
                        rs.getInt("ordinal"),
                        rs.getString("heading"),
                        rs.getString("content"),
                        (Integer) rs.getObject("page_from"),
                        (Integer) rs.getObject("page_to"),
                        rs.getInt("token_count"),
                        parseVector(rs.getString("emb"))),
                documentId);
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

    private static float[] parseVector(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String body = text.trim();
        if (body.startsWith("[")) {
            body = body.substring(1);
        }
        if (body.endsWith("]")) {
            body = body.substring(0, body.length() - 1);
        }
        if (body.isBlank()) {
            return new float[0];
        }
        String[] parts = body.split(",");
        float[] out = new float[parts.length];
        for (int i = 0; i < parts.length; i++) {
            out[i] = Float.parseFloat(parts[i].trim());
        }
        return out;
    }
}
