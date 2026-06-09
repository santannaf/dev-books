-- Chunking + embeddings (chunking-embeddings): chunks dos capítulos com vetor pgvector.
-- Dimensão 1536 = OpenAI text-embedding-3-small. embedding nulo até a geração.

CREATE TABLE chunk (
    id            UUID         PRIMARY KEY,
    document_id   UUID         NOT NULL REFERENCES document(id) ON DELETE CASCADE,
    ordinal       INTEGER      NOT NULL,
    heading       TEXT,
    content       TEXT         NOT NULL,
    page_from     INTEGER,
    page_to       INTEGER,
    token_count   INTEGER      NOT NULL,
    embedding     vector(1536),
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    UNIQUE (document_id, ordinal)
);

-- Índice ANN para busca por similaridade (cosine) nas fases seguintes.
CREATE INDEX chunk_embedding_hnsw ON chunk USING hnsw (embedding vector_cosine_ops);
-- Alternativa (menor memória, requer treinar listas):
-- CREATE INDEX chunk_embedding_ivfflat ON chunk USING ivfflat (embedding vector_cosine_ops) WITH (lists = 100);
