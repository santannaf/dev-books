package santannaf.dev.books.entities;

/** Um trecho recuperado para fundamentar a resposta do chat (texto + referência). */
public record RetrievedChunk(String text, String book, Integer page, double score) {
}
