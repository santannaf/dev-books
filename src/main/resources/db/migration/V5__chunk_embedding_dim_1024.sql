-- local-gpu-embeddings: troca a fonte de embeddings de OpenAI (1536) para um modelo local na GPU
-- (BAAI/bge-m3, 1024). pgvector amarra o índice HNSW à dimensão da coluna, então recriamos coluna+índice.
-- Corpus VAZIO no momento → DROP+ADD sem backfill. ALTER TYPE entre dimensões distintas de vector não
-- é suportado, por isso o drop/add.

DROP INDEX IF EXISTS chunk_embedding_hnsw;
ALTER TABLE chunk DROP COLUMN IF EXISTS embedding;
ALTER TABLE chunk ADD COLUMN embedding vector(1024);
CREATE INDEX chunk_embedding_hnsw ON chunk USING hnsw (embedding vector_cosine_ops);
-- Alternativa (menor memória): CREATE INDEX ... USING ivfflat (embedding vector_cosine_ops) WITH (lists = 100);

-- Re-embed runbook (quando JÁ existirem dados ao trocar dimensão/modelo):
--   1) UPDATE chunk SET embedding = NULL;  -- (ou recriar coluna como acima)
--   2) reexecutar GenerateEmbeddingsUseCase por documento (idempotente: só embeda chunks sem vetor);
--   3) reconstruir o índice HNSW após o backfill em massa (REINDEX ou drop+create) para qualidade/velocidade.
