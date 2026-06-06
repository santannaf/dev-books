## Why

As fases anteriores deixaram os livros já em `chunk` com `embedding vector(N)` e índice ANN no pgvector. Falta a **recuperação**: dada uma pergunta, encontrar os trechos certos. Busca **puramente vetorial** erra termos exatos (nomes de API, símbolos, números de versão) e busca **puramente lexical** não capta sinônimos/paráfrase. Esta fase entrega a **busca híbrida com reranking** — vetorial + lexical, fundidas por RRF e refinadas por um cross-encoder na GPU — que é o coração da qualidade de um RAG sobre livros técnicos e o insumo direto da fase de chat (fase 5).

## What Changes

- Criar o endpoint **`POST /search`** (`entrypoint/controller/api`) recebendo `{ query, topK, filters? }` e devolvendo uma lista de chunks ranqueados com `score` e referência (`book`, `page`).
- Implementar **busca vetorial** no pgvector: a `query` é embeddada reusando o `EmbeddingProvider` da fase 3 e comparada por **similaridade de cosseno (KNN)** contra `chunk.embedding`, retornando os `kVector` melhores.
- Implementar **busca lexical** no Postgres via **full-text search** (`tsvector` / `ts_rank` com `websearch_to_tsquery`), retornando os `kLexical` melhores. (Alternativa BM25 via `pg_search`/ParadeDB comentada no design.)
- Implementar a **fusão dos dois rankings** por **Reciprocal Rank Fusion (RRF)**, determinística e independente de escala de score.
- Implementar o **rerank final** por **cross-encoder** num novo endpoint do serviço Python **`POST /rerank`** (modelo na GPU), reordenando apenas o **top-N** da fusão.
- Orquestrar tudo no use case **`HybridSearchUseCase`** (`@Named`), que conhece apenas portas.
- Definir as portas **`VectorSearchProvider`**, **`LexicalSearchProvider`** (`dataproviders/repository`, `@Repository`) e **`RerankProvider`** (`dataproviders/client/http`, `@Service`), além de **reusar** o `EmbeddingProvider` da fase 3.

## Capabilities

### New Capabilities

- `vector-search`: recuperação por similaridade semântica — embeda a query (reusando o `EmbeddingProvider`) e faz KNN por cosseno sobre `chunk.embedding` no pgvector, retornando os `kVector` chunks mais próximos com distância/score e referência.
- `lexical-search`: recuperação por correspondência de termos — full-text search do Postgres (`tsvector`/`ts_rank`) sobre o texto dos chunks, retornando os `kLexical` chunks mais relevantes com score lexical e referência.
- `hybrid-fusion-rerank`: fusão dos rankings vetorial e lexical por Reciprocal Rank Fusion (RRF) e reordenação final do top-N por cross-encoder via serviço Python (`POST /rerank`), orquestrada pelo `HybridSearchUseCase`.
- `search-endpoint`: contrato HTTP `POST /search` `{ query, topK, filters? }` → lista de chunks ranqueados (`score`, `book`, `page`), validando a entrada e delegando ao use case.

### Modified Capabilities

<!-- Nenhuma. Não há specs arquivadas em openspec/specs/; as fases anteriores (foundation-postgres-pgvector, ingestion-pipeline, chunking-embeddings) são dependências, não requisitos alterados aqui. -->

## Impact

- **API Java** em `src/main/java/santannaf/dev/books/`: novos use case, portas, dataproviders (repository Postgres + client HTTP) e controller, seguindo `clean-project-structure`.
- **Serviço Python**: novo endpoint `POST /rerank` (cross-encoder na GPU), além do serviço de embeddings já existente.
- **Postgres/pgvector**: leitura de `chunk` (vetorial + full-text). Pode exigir uma coluna/índice **GIN** de `tsvector` para a busca lexical (definido no design; migração aditiva).
- **Configuração**: parâmetros de busca (`kVector`, `kLexical`, constante `rrfK`, `rerankTopN`, base URL do reranker) em `application.properties` / `config`.
- **Depende de**: `chunking-embeddings` (tabela `chunk` com vetores e o `EmbeddingProvider`). **Fora de escopo**: geração de resposta com LLM/chat (fase 5).
