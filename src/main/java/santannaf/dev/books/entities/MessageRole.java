package santannaf.dev.books.entities;

/**
 * Papel de uma mensagem na conversa. O valor de fio/banco é minúsculo ({@code user}/{@code assistant}),
 * casando o {@code CHECK} da coluna {@code chat_message.role} e o que o frontend já espera.
 */
public enum MessageRole {

    USER,
    ASSISTANT;

    /** Valor persistido/serializado (minúsculo). */
    public String wire() {
        return name().toLowerCase();
    }

    /** Converte o valor de fio/banco ({@code user}/{@code assistant}) para o enum. */
    public static MessageRole fromWire(String value) {
        if (value == null) {
            throw new IllegalArgumentException("role is required");
        }
        return MessageRole.valueOf(value.trim().toUpperCase());
    }
}
