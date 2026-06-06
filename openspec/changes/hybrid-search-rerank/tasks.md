## 1. Pré-requisitos de dados e configuração

- [ ] 1.1 Confirmar que a fase `chunking-embeddings` expõe a tabela `chunk` (texto, `book`, `page`, `embedding vector(N)`, índice ANN) e o `EmbeddingProvider` reutilizável
- [ ] 1.2 Migração aditiva no Postgres: coluna/expressão `tsvector` sobre o texto de `chunk` + índice **GIN** para full-text (idioma `english`)
- [ ] 1.3 `config/SearchProperties`: `kVector`, `kLexical`, `rrfK` (default 60), `rerankTopN`, `rerankEnabled`, `topKDefault`, `topKMax`, base URL do reranker — em `application.properties` com prefixo `devbooks.search`

## 2. Domínio: Reciprocal Rank Fusion (TDD)

- [ ] 2.1 Escrever teste unitário determinístico do RRF: duas listas conhecidas → ordenação esperada por `1/(rrfK + rank)`; chunk em ambas soma contribuições; posição domina o score bruto (TDD)
- [ ] 2.2 Implementar a fusão RRF como domínio puro (sem I/O), com deduplicação por `chunkId` e `rrfK` parametrizável

## 3. Portas (providers)

- [ ] 3.1 `providers/VectorSearchProvider` (KNN cosseno, recebe vetor da query + `kVector` + filtros, retorna candidatos com `book`/`page`/`text`/`score`)
- [ ] 3.2 `providers/LexicalSearchProvider` (full-text, recebe `query` + `kLexical` + filtros, retorna candidatos)
- [ ] 3.3 `providers/RerankProvider` (recebe `query` + passages do top-N, retorna scores/ordem do cross-encoder)
- [ ] 3.4 Tipos de domínio compartilhados das portas (`SearchCandidate`/`RankedChunk`, `SearchFilters`) em `entities/`

## 4. Dataprovider vetorial — Postgres/pgvector (TDD)

- [ ] 4.1 Escrever teste de montagem do SQL de KNN: ordena por `embedding <=> :queryVector`, aplica `LIMIT :kVector` e o filtro `book`, com parâmetros vinculados (TDD)
- [ ] 4.2 Implementar `dataproviders/repository/postgres/VectorSearchDataProvider` (`@Repository`) — KNN por cosseno, `score = 1 - distância`, referência (`book`, `page`)

## 5. Dataprovider lexical — Postgres full-text (TDD)

- [ ] 5.1 Escrever teste de montagem do SQL full-text: usa `websearch_to_tsquery`, ordena por `ts_rank`, aplica `LIMIT :kLexical` e o filtro `book`, com a query vinculada por parâmetro (TDD)
- [ ] 5.2 Implementar `dataproviders/repository/postgres/LexicalSearchDataProvider` (`@Repository`) — full-text, `score` lexical, referência (`book`, `page`)

## 6. Dataprovider de rerank — serviço Python (TDD)

- [ ] 6.1 Escrever teste do `RerankHttpDataProvider` com servidor HTTP stub: envia `{query, passages}` a `POST /rerank`, mapeia scores e reordena; cobre timeout/indisponível → sinaliza fallback (TDD)
- [ ] 6.2 Implementar `dataproviders/client/http/RerankHttpDataProvider` (`@Service`) — `RestClient`, timeout configurável, contrato `POST /rerank`
- [ ] 6.3 Adicionar o endpoint `POST /rerank` (cross-encoder, GPU) ao serviço Python e seu teste com `TestClient`

## 7. Use case de busca híbrida (TDD)

- [ ] 7.1 Escrever teste de `HybridSearchUseCase` com portas mockadas: embeda query, dispara vetorial+lexical, funde por RRF, reranqueia top-N, trunca a `topK`; valida o caminho feliz (TDD)
- [ ] 7.2 Escrever teste dos casos de pular rerank: ≤1 candidato, `rerankEnabled=false`, reranker indisponível → resultado do RRF truncado a `topK` (TDD)
- [ ] 7.3 Implementar `usecases/HybridSearchUseCase` (`@Named`) dependendo apenas de portas (`EmbeddingProvider`, `VectorSearchProvider`, `LexicalSearchProvider`, `RerankProvider`)

## 8. Endpoint HTTP (TDD)

- [ ] 8.1 Escrever teste de `SearchController` (MockMvc): `POST /search` → 200 com lista ranqueada; `query` ausente → 400; `topK` omitido usa padrão; `topK` acima do teto é limitado; `filters.book` é repassado (TDD)
- [ ] 8.2 Implementar `entrypoint/controller/api/SearchController` (request/response records, delega ao use case, aplica `topK`)

## 9. Integração fim a fim e documentação

- [ ] 9.1 Escrever teste fim a fim com **Testcontainers (Postgres + pgvector)** e dados semeados: `POST /search` retorna chunks corretos com `book`/`page`; reranker via stub (TDD)
- [ ] 9.2 Documentar `POST /search` (contrato, `filters`, exemplo de payload) e os parâmetros de busca; nota sobre o índice GIN e o fallback de rerank
- [ ] 9.3 (Usuário) rodar a suíte (`./gradlew test`) e validar a busca fim a fim com o reranker real na 4090
