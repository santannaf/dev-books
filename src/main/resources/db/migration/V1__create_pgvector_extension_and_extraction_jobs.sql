-- Fundação de persistência (foundation-postgres-pgvector).
-- Habilita a extensão pgvector e cria a tabela de extraction jobs.
-- O tipo `vector` fica disponível para as fases futuras (chunking-embeddings);
-- nenhuma coluna/tabela de embedding com lógica é criada aqui.

CREATE EXTENSION IF NOT EXISTS vector;

CREATE TABLE extraction_jobs (
    id             UUID         PRIMARY KEY,
    job_id         VARCHAR(255) NOT NULL UNIQUE,   -- id compartilhado com o serviço Python (distinto da PK)
    book           VARCHAR(512) NOT NULL,
    pdf_path       TEXT         NOT NULL,
    status         VARCHAR(16)  NOT NULL,          -- RUNNING | DONE | FAILED
    extractor_used VARCHAR(16),                    -- MARKER | PYMUPDF | null
    markdown_path  TEXT,
    error          TEXT,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ  NOT NULL DEFAULT now()
);
