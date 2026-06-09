-- Ingestão (ingestion-pipeline): Document + capítulos a partir do document.md por capítulo.
-- A foundation criou só extraction_jobs + extensão vector; estas tabelas são desta change.

CREATE TABLE document (
    id              UUID         PRIMARY KEY,
    book            VARCHAR(512) NOT NULL UNIQUE,   -- nome do PDF sem extensão (chave de idempotência)
    source_pdf_path TEXT,
    extractor_used  VARCHAR(16),                    -- MARKER | PYMUPDF
    language        VARCHAR(16),                    -- ex.: pt-BR
    chapter_count   INTEGER      NOT NULL,
    markdown_path   TEXT,
    status          VARCHAR(16)  NOT NULL,          -- DONE
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE document_chapter (
    document_id UUID        NOT NULL REFERENCES document(id) ON DELETE CASCADE,
    ordinal     INTEGER     NOT NULL,               -- ordem no documento (0-based)
    kind        VARCHAR(16) NOT NULL,               -- PREFACE | CHAPTER
    number      INTEGER,                            -- número do capítulo (nulo p/ prefácio)
    title       TEXT        NOT NULL,
    page_from   INTEGER,
    page_to     INTEGER,
    content     TEXT        NOT NULL,
    PRIMARY KEY (document_id, ordinal)
);
