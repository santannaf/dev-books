package santannaf.dev.books.dataproviders.repository.postgres;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import santannaf.dev.books.entities.ChatMessage;
import santannaf.dev.books.entities.Citation;
import santannaf.dev.books.entities.Conversation;
import santannaf.dev.books.entities.ConversationPage;
import santannaf.dev.books.entities.ConversationSummary;
import santannaf.dev.books.entities.MessageRole;
import santannaf.dev.books.providers.ConversationStoreProvider;
import santannaf.dev.books.providers.GetConversationProvider;
import santannaf.dev.books.providers.ListConversationsProvider;

/**
 * Persiste conversas e mensagens no Postgres via {@link JdbcTemplate} (Spring Data JDBC, sem JPA),
 * implementando os três ports de conversa.
 *
 * <ul>
 *   <li>{@code append}: upsert da conversa no 1º turno (deriva o título da pergunta), grava as
 *       mensagens {@code user}+{@code assistant} e toca {@code updated_at}; atômico por turno.</li>
 *   <li>Listagem por seek {@code (updated_at, id) < (?, ?)} com cursor opaco (Base64) — nunca OFFSET.</li>
 *   <li>Citações ↔ JSONB via Jackson (mesmo shape já usado em /chat e nos frames SSE).</li>
 * </ul>
 */
@Repository
public class ConversationRepositoryDataProvider
        implements ConversationStoreProvider, ListConversationsProvider, GetConversationProvider {

    private static final int MAX_TITLE_LENGTH = 80;
    private static final TypeReference<List<Citation>> CITATIONS_TYPE = new TypeReference<>() {
    };

    // SQL 100% constante (valores só via ?): primeira página e página por seek (sem OFFSET).
    private static final String LIST_SELECT = "SELECT id, title, updated_at FROM conversation ";
    private static final String LIST_ORDER = "ORDER BY updated_at DESC, id DESC LIMIT ?";
    private static final String LIST_FIRST_PAGE = LIST_SELECT + LIST_ORDER;
    private static final String LIST_AFTER_CURSOR = LIST_SELECT + "WHERE (updated_at, id) < (?, ?) " + LIST_ORDER;

    // ObjectMapper não é um bean neste app (mesmo padrão do SharedDirBookMarkdownDataProvider);
    // instanciado aqui. Stateless/thread-safe após configurado — seguro como campo compartilhado.
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final JdbcTemplate jdbc;

    public ConversationRepositoryDataProvider(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // ---- write -------------------------------------------------------------------

    @Override
    @Transactional
    public void append(String conversationId, String userQuestion, String assistantAnswer,
                       List<Citation> citations, boolean insufficientContext) {
        UUID id = UUID.fromString(conversationId);
        // Carimbo da aplicação com a resposta 1µs após a pergunta: garante a ordem cronológica
        // INTRA-turno (user antes de assistant) mesmo na precisão de microssegundos do timestamptz
        // (floor(t+1µs) == floor(t)+1µs). A ordem ENTRE turnos e o ranking da lista assumem um relógio
        // de parede ~monotônico entre requisições (um passo de NTP para trás pode desordenar) — aceitável
        // num app local single-user; uma reabertura recarrega tudo do servidor.
        OffsetDateTime userAt = OffsetDateTime.now();
        OffsetDateTime assistantAt = userAt.plusNanos(1_000);

        // Upsert: cria a conversa no 1º turno (título = 1ª pergunta truncada); turnos seguintes só
        // tocam updated_at — o título e o created_at do 1º turno ficam preservados.
        jdbc.update(
                "INSERT INTO conversation (id, title, created_at, updated_at) VALUES (?, ?, ?, ?) "
                        + "ON CONFLICT (id) DO UPDATE SET updated_at = EXCLUDED.updated_at",
                id, deriveTitle(userQuestion), userAt, assistantAt);

        jdbc.update(
                "INSERT INTO chat_message (id, conversation_id, role, content, citations, "
                        + "insufficient_context, created_at) VALUES (?, ?, ?, ?, ?::jsonb, ?, ?)",
                UUID.randomUUID(), id, MessageRole.USER.wire(), userQuestion, null, false, userAt);

        jdbc.update(
                "INSERT INTO chat_message (id, conversation_id, role, content, citations, "
                        + "insufficient_context, created_at) VALUES (?, ?, ?, ?, ?::jsonb, ?, ?)",
                UUID.randomUUID(), id, MessageRole.ASSISTANT.wire(), assistantAnswer,
                writeCitations(citations), insufficientContext, assistantAt);
    }

    // ---- read --------------------------------------------------------------------

    @Override
    public List<ChatMessage> history(String conversationId) {
        UUID id = tryParseUuid(conversationId);
        if (id == null) {
            return List.of();
        }
        return jdbc.query(
                "SELECT id, role, content, citations, insufficient_context, created_at "
                        + "FROM chat_message WHERE conversation_id = ? ORDER BY created_at, id",
                messageMapper(), id);
    }

    @Override
    public ConversationPage list(String cursor, int limit) {
        if (limit < 1) {
            return new ConversationPage(List.of(), null); // contrato do port: limit < 1 → página vazia
        }
        Cursor seek = decodeCursor(cursor);

        int probeLimit = limit + 1; // +1 sonda se há próxima página
        List<ConversationSummary> rows = seek == null
                ? jdbc.query(LIST_FIRST_PAGE, summaryMapper(), probeLimit)
                : jdbc.query(LIST_AFTER_CURSOR, summaryMapper(), seek.updatedAt(), seek.id(), probeLimit);

        if (rows.size() <= limit) {
            return new ConversationPage(rows, null); // não há mais resultados
        }
        List<ConversationSummary> page = rows.subList(0, limit);
        ConversationSummary last = page.get(limit - 1);
        return new ConversationPage(page, encodeCursor(last.updatedAt(), last.id()));
    }

    @Override
    public Optional<Conversation> find(String conversationId) {
        UUID id = tryParseUuid(conversationId);
        if (id == null) {
            return Optional.empty();
        }
        List<Conversation> heads = jdbc.query(
                "SELECT id, title, created_at, updated_at FROM conversation WHERE id = ?",
                (rs, _) -> new Conversation(
                        rs.getObject("id", UUID.class),
                        rs.getString("title"),
                        rs.getObject("created_at", OffsetDateTime.class),
                        rs.getObject("updated_at", OffsetDateTime.class),
                        List.of()),
                id);
        if (heads.isEmpty()) {
            return Optional.empty();
        }
        Conversation head = heads.getFirst();
        return Optional.of(new Conversation(
                head.id(), head.title(), head.createdAt(), head.updatedAt(), history(conversationId)));
    }

    // ---- mappers -----------------------------------------------------------------

    private RowMapper<ChatMessage> messageMapper() {
        return (rs, _) -> new ChatMessage(
                rs.getObject("id", UUID.class),
                MessageRole.fromWire(rs.getString("role")),
                rs.getString("content"),
                readCitations(rs.getString("citations")),
                rs.getBoolean("insufficient_context"),
                rs.getObject("created_at", OffsetDateTime.class));
    }

    private static RowMapper<ConversationSummary> summaryMapper() {
        return (rs, _) -> new ConversationSummary(
                rs.getObject("id", UUID.class),
                rs.getString("title"),
                rs.getObject("updated_at", OffsetDateTime.class));
    }

    // ---- helpers -----------------------------------------------------------------

    private static String deriveTitle(String question) {
        String title = question == null ? "" : question.strip();
        if (title.isEmpty()) {
            return "Nova conversa";
        }
        if (title.length() <= MAX_TITLE_LENGTH) {
            return title;
        }
        return title.substring(0, MAX_TITLE_LENGTH).strip() + "…";
    }

    private String writeCitations(List<Citation> citations) {
        try {
            return objectMapper.writeValueAsString(citations == null ? List.of() : citations);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException("failed to serialize citations", e);
        }
    }

    private List<Citation> readCitations(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, CITATIONS_TYPE);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException("failed to deserialize citations", e);
        }
    }

    private static UUID tryParseUuid(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(value.trim());
        } catch (IllegalArgumentException notAUuid) {
            return null; // id que nem é UUID → trata como inexistente
        }
    }

    private static String encodeCursor(OffsetDateTime updatedAt, UUID id) {
        String raw = updatedAt.toString() + '|' + id;
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    private static Cursor decodeCursor(String cursor) {
        if (cursor == null || cursor.isBlank()) {
            return null; // primeira página
        }
        try {
            String raw = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
            int sep = raw.lastIndexOf('|');
            OffsetDateTime updatedAt = OffsetDateTime.parse(raw.substring(0, sep));
            UUID id = UUID.fromString(raw.substring(sep + 1));
            return new Cursor(updatedAt, id);
        } catch (RuntimeException malformed) {
            throw new IllegalArgumentException("invalid cursor");
        }
    }

    private record Cursor(OffsetDateTime updatedAt, UUID id) {
    }
}
