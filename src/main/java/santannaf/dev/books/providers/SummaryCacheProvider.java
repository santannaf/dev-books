package santannaf.dev.books.providers;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Port: cache idempotente de resumos por livro/capítulo, invalidado por hash de conteúdo. Permite
 * reusar ~13 chamadas LLM entre pedidos; o caso de uso decide quando ler (idempotência) e quando
 * gravar (após gerar) — e {@code force} ignora a leitura.
 */
public interface SummaryCacheProvider {

    /** Resumos de capítulo cacheados de um documento, por {@code ordinal}. */
    Map<Integer, CachedChapterSummary> findChapterSummaries(UUID documentId);

    /** Grava (upsert) o resumo de um capítulo pela chave {@code (documentId, ordinal)}. */
    void saveChapterSummary(UUID documentId, int ordinal, CachedChapterSummary summary);

    /**
     * Remove resumos de capítulo cujo {@code ordinal >= firstStaleOrdinal} — limpa órfãos quando um
     * livro é re-ingerido com menos capítulos (a FK só cascateia no delete do document).
     */
    void deleteChapterSummariesFrom(UUID documentId, int firstStaleOrdinal);

    /** Visão geral cacheada — só retorna se o {@code contentHash} bater (senão, está obsoleta). */
    Optional<String> findBookOverview(UUID documentId, String contentHash);

    /** Grava (upsert) a visão geral do livro pela chave {@code documentId}. */
    void saveBookOverview(UUID documentId, String contentHash, String overview);
}
