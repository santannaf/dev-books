package santannaf.dev.books.providers;

import java.util.List;
import santannaf.dev.books.entities.RetrievedChunk;

/** Port: recupera os trechos mais relevantes para a pergunta (reusa a busca híbrida). */
public interface RetrieveContextProvider {

    List<RetrievedChunk> retrieve(String question);
}
