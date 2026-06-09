package santannaf.dev.books.dataproviders.repository.postgres;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import santannaf.dev.books.AbstractPostgresIT;
import santannaf.dev.books.entities.ChatMessage;
import santannaf.dev.books.entities.Citation;
import santannaf.dev.books.entities.Conversation;
import santannaf.dev.books.entities.ConversationPage;
import santannaf.dev.books.entities.MessageRole;

/** Integração da persistência de conversas: append/history, título e listagem keyset (2ª página por cursor). */
@SpringBootTest
class ConversationRepositoryDataProviderIT extends AbstractPostgresIT {

    @Autowired
    ConversationRepositoryDataProvider provider;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM chat_message");
        jdbc.update("DELETE FROM conversation");
    }

    @Test
    void appendPersistsTurnWithMetadataAndChronologicalOrder() {
        String cid = UUID.randomUUID().toString();
        provider.append(cid, "O que é um agregado em DDD?", "Um agregado é... [1]",
                List.of(new Citation(1, "DDD", 42, 0.9)), false);

        List<ChatMessage> history = provider.history(cid);

        assertThat(history).hasSize(2);
        ChatMessage user = history.get(0);
        ChatMessage assistant = history.get(1);
        assertThat(user.role()).isEqualTo(MessageRole.USER);
        assertThat(user.content()).isEqualTo("O que é um agregado em DDD?");
        assertThat(user.citations()).isEmpty();
        assertThat(user.insufficientContext()).isFalse();
        assertThat(assistant.role()).isEqualTo(MessageRole.ASSISTANT);
        assertThat(assistant.content()).isEqualTo("Um agregado é... [1]");
        assertThat(assistant.citations()).containsExactly(new Citation(1, "DDD", 42, 0.9));
        assertThat(assistant.insufficientContext()).isFalse();
        // user antes de assistant (ordem cronológica garantida pelos timestamps da aplicação).
        assertThat(user.createdAt()).isBeforeOrEqualTo(assistant.createdAt());
        assertThat(user.createdAt()).isBefore(assistant.createdAt());
    }

    @Test
    void appendIsIdempotentPerConversationAndKeepsFirstTitle() {
        String cid = UUID.randomUUID().toString();
        provider.append(cid, "Primeira pergunta", "Resposta 1", List.of(), false);
        provider.append(cid, "Segunda pergunta", "Resposta 2", List.of(), true);

        List<ChatMessage> history = provider.history(cid);
        assertThat(history).hasSize(4); // 2 turnos = 4 mensagens, mesma conversa (não duplicou)
        assertThat(history.get(0).content()).isEqualTo("Primeira pergunta");
        assertThat(history.get(3).content()).isEqualTo("Resposta 2");
        assertThat(history.get(3).insufficientContext()).isTrue(); // o "não sei" do 2º turno

        Conversation conversation = provider.find(cid).orElseThrow();
        assertThat(conversation.title()).isEqualTo("Primeira pergunta"); // título do 1º turno preservado
    }

    @Test
    void insufficientContextTurnIsPersisted() {
        String cid = UUID.randomUUID().toString();
        provider.append(cid, "algo obscuro", "Não sei: sem trechos.", List.of(), true);

        ChatMessage assistant = provider.history(cid).get(1);
        assertThat(assistant.insufficientContext()).isTrue();
        assertThat(assistant.citations()).isEmpty();
    }

    @Test
    void listsByKeysetWithSecondPageViaCursorAndNoOffset() {
        // 5 conversas com updated_at controlado (mais nova = c5) → ordem determinística.
        OffsetDateTime base = OffsetDateTime.of(2026, 1, 1, 0, 0, 0, 0, ZoneOffset.UTC);
        String[] ids = new String[5];
        for (int i = 0; i < 5; i++) {
            ids[i] = UUID.randomUUID().toString();
            provider.append(ids[i], "pergunta " + (i + 1), "resposta " + (i + 1), List.of(), false);
            jdbc.update("UPDATE conversation SET updated_at = ? WHERE id = ?",
                    base.plusMinutes(i + 1), UUID.fromString(ids[i]));
        }

        ConversationPage page1 = provider.list(null, 2);
        assertThat(page1.conversations()).extracting(c -> c.id().toString())
                .containsExactly(ids[4], ids[3]); // mais recentes primeiro
        assertThat(page1.nextCursor()).isNotBlank();

        ConversationPage page2 = provider.list(page1.nextCursor(), 2);
        assertThat(page2.conversations()).extracting(c -> c.id().toString())
                .containsExactly(ids[2], ids[1]); // seek: continua sem overlap nem offset
        assertThat(page2.nextCursor()).isNotBlank();

        ConversationPage page3 = provider.list(page2.nextCursor(), 2);
        assertThat(page3.conversations()).extracting(c -> c.id().toString())
                .containsExactly(ids[0]); // última página
        assertThat(page3.nextCursor()).isNull();
    }

    @Test
    void emptyStateAndUnknownIds() {
        assertThat(provider.list(null, 10).conversations()).isEmpty();
        assertThat(provider.list(null, 10).nextCursor()).isNull();
        assertThat(provider.find(UUID.randomUUID().toString())).isEmpty();
        assertThat(provider.find("not-a-uuid")).isEmpty();
        assertThat(provider.history("not-a-uuid")).isEmpty();
    }
}
