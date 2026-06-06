## Why

As fases anteriores deixam cada livro como um `Document` no Postgres, com o Markdown inteiro num campo de texto. Um documento inteiro é grande demais para servir de contexto a um LLM e não permite busca semântica granular. Para fazer RAG sobre os livros, é preciso quebrar esse Markdown em **chunks** recuperáveis e representá-los como **embeddings** no pgvector. Esta mudança constrói exatamente essa ponte entre o documento ingerido e a futura busca semântica.

## What Changes

- Dividir o Markdown de cada `Document` em **chunks consciente de estrutura**: respeita títulos (headings) e blocos de código cercados em ` ``` ` (nunca corta no meio de código), limite por **tokens** com **overlap** configurável e mantém a referência da **página de origem** (`page_from`/`page_to`) quando o Markdown trouxer marcadores de página.
- Gerar **embeddings** de cada chunk usando um **modelo de embedding dedicado** (Claude/Anthropic não gera embeddings). A opção recomendada é um **modelo local na GPU** exposto pelo serviço Python por um novo endpoint `POST /embeddings`; a alternativa é uma API externa (Voyage/OpenAI/Cohere). A dimensão do vetor (`N`) fica como parâmetro de configuração.
- Persistir chunks e vetores no Postgres: nova tabela `chunk` (`document_id` FK, `ordinal`, `heading`, `content`, `page_from`, `page_to`, `token_count`, `embedding vector(N)`) com **índice ANN** no pgvector (**HNSW** preferível; IVFFlat como alternativa).
- API Java (Clean Architecture, `clean-project-structure`): use cases `ChunkDocumentUseCase` e `GenerateEmbeddingsUseCase` (`@Named`), atrás de portas `EmbeddingProvider` (HTTP → serviço Python), `SaveChunkProvider` e `FindChunksByDocumentProvider` (Postgres). A estratégia de chunking é determinística e pura (sem infraestrutura).
- Novo endpoint `POST /embeddings` no serviço Python (FastAPI/GPU), reusando os modelos quentes já carregados.

**BREAKING:** nenhum. A mudança é aditiva sobre `ingestion-pipeline` e `foundation-postgres-pgvector`.

## Capabilities

### New Capabilities

- `markdown-chunking`: estratégia determinística que quebra o Markdown de um `Document` em chunks conscientes de estrutura — respeita headings, mantém blocos de código cercados intactos, aplica limite por tokens com overlap configurável e preserva a página de origem de cada chunk.
- `embedding-generation`: geração de embeddings dos chunks por um modelo de embedding dedicado, exposto pelo serviço Python via `POST /embeddings` (modelo local na GPU recomendado), com dimensão de vetor configurável e tratamento de lote.
- `chunk-vector-storage`: persistência dos chunks e seus vetores no Postgres/pgvector — tabela `chunk` ligada ao `Document`, coluna `embedding vector(N)`, índice ANN (HNSW) e leitura por documento.

### Modified Capabilities

<!-- Nenhuma. As capabilities de ingestion-pipeline e foundation-postgres-pgvector não têm seus requisitos alterados; esta mudança consome o Document e o pgvector já existentes e apenas adiciona novas capabilities. -->

## Impact

- **API Java** em `src/main/java/santannaf/dev/books/`: novos pacotes/classes em `entities/` (`Chunk`, `ChunkingOptions`, `Embedding`), `usecases/` (`ChunkDocumentUseCase`, `GenerateEmbeddingsUseCase`), `providers/` (`EmbeddingProvider`, `SaveChunkProvider`, `FindChunksByDocumentProvider`, `FindDocumentByIdProvider`), `dataproviders/client/http/` (cliente do `POST /embeddings`, `@Service`), `dataproviders/repository/` (persistência do chunk, `@Repository`), `config/` (`ChunkingProperties`, `EmbeddingProperties`).
- **Banco**: nova tabela `chunk` com coluna `vector(N)` e índice HNSW; depende da extensão `pgvector` provida por `foundation-postgres-pgvector`. Migração versionada aditiva.
- **Serviço Python** (`extraction-service/`): novo endpoint `POST /embeddings` que carrega/usa um modelo de embedding (ex.: `bge-m3`) na GPU; nova dependência de modelo de embedding. Sem segredos no repositório.
- **Dependências Java**: cliente JDBC/driver Postgres e suporte a `vector` (já introduzidos por `foundation-postgres-pgvector`); nenhuma dependência nova de LLM da Anthropic (embeddings não usam Claude).
- **Depende de**: `ingestion-pipeline` (entidade `Document` persistida com o Markdown) e `foundation-postgres-pgvector` (Postgres + extensão pgvector).
- **Fora desta fase**: busca/recuperação, reranking, chat e citações (mudanças `hybrid-search-rerank` e `rag-chat-citations`).
