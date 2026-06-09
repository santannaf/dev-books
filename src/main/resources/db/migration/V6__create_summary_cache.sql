-- Sumarização por capítulo (book-chapter-summaries): cache idempotente do map-reduce.
-- Chave do capítulo = (document_id, ordinal) — espelha a PK de document_chapter (number é nulo p/
-- prefácio, então ordinal é a chave estável). content_hash invalida o resumo quando o livro é
-- re-ingerido. insufficient preserva a marcação honesta de capítulo sem conteúdo. ON DELETE CASCADE
-- limpa o cache quando o document some.

CREATE TABLE chapter_summary (
    document_id  UUID         NOT NULL REFERENCES document(id) ON DELETE CASCADE,
    ordinal      INTEGER      NOT NULL,               -- posição no livro (0-based)
    content_hash VARCHAR(64)  NOT NULL,               -- SHA-256 hex do conteúdo do capítulo
    summary      TEXT         NOT NULL,
    insufficient BOOLEAN      NOT NULL DEFAULT false,  -- capítulo sem conteúdo suficiente
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    PRIMARY KEY (document_id, ordinal)
);

CREATE TABLE book_summary (
    document_id  UUID         PRIMARY KEY REFERENCES document(id) ON DELETE CASCADE,
    content_hash VARCHAR(64)  NOT NULL,               -- hash das saídas do map (invalida a visão geral)
    overview     TEXT         NOT NULL,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now()
);
