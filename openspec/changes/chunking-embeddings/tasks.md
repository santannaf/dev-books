## 1. Banco — schema do chunk (depende de foundation-postgres-pgvector)

- [ ] 1.1 Definir a dimensão `N` do vetor em config (`EmbeddingProperties`) e usá-la para parametrizar o schema
- [ ] 1.2 Criar migração versionada da tabela `chunk` (`id`, `document_id` FK → `document` `ON DELETE CASCADE`, `ordinal`, `heading` nulo, `content`, `page_from`/`page_to` nuláveis, `token_count`, `embedding vector(N)`, `created_at`)
- [ ] 1.3 Adicionar índice ANN HNSW sobre `embedding` (com a função de distância escolhida, ex.: cosine) e comentar IVFFlat como alternativa na própria migração

## 2. Java — entidades e configuração

- [ ] 2.1 Criar `entities/Chunk` (record: `documentId`, `ordinal`, `heading`, `content`, `pageFrom`, `pageTo`, `tokenCount`, `embedding`)
- [ ] 2.2 Criar `entities/ChunkingOptions` (record: `maxTokens`, `overlapTokens`) com validação (`overlapTokens < maxTokens`)
- [ ] 2.3 Criar `entities/Embedding` (representação do vetor de dimensão `N`)
- [ ] 2.4 Criar `config/ChunkingProperties` (`maxTokens`, `overlapTokens`) e `config/EmbeddingProperties` (base URL do serviço Python, dimensão `N`, `batchSize`) com prefixo `devbooks.*`

## 3. Java — chunking de domínio (TDD)

- [ ] 3.1 Escrever testes de unidade do chunker: determinismo (mesma entrada → mesmos chunks), heading como contexto, ordinais sequenciais sem lacunas (TDD)
- [ ] 3.2 Escrever testes de unidade do chunker: bloco de código cercado nunca é cortado, inclusive bloco maior que `maxTokens` (TDD)
- [ ] 3.3 Escrever testes de unidade do chunker: limite por tokens e overlap entre chunks; `page_from`/`page_to` por marcadores e nulos quando ausentes (TDD)
- [ ] 3.4 Implementar `TokenCounter` (porta/estratégia heurística desacoplada do tokenizer do modelo)
- [ ] 3.5 Implementar o serviço de domínio de chunking puro (sem IO/rede/GPU) que satisfaz 3.1–3.3

## 4. Java — portas (providers)

- [ ] 4.1 `FindDocumentByIdProvider` (porta: carrega o `Document` de ingestion-pipeline por id)
- [ ] 4.2 `SaveChunkProvider` (porta: persiste/atualiza chunks; substitui o conjunto por `document_id`)
- [ ] 4.3 `FindChunksByDocumentProvider` (porta: lê chunks por documento, ordenados por `ordinal`)
- [ ] 4.4 `EmbeddingProvider` (porta: recebe textos, devolve vetores de dimensão `N`)

## 5. Java — dataproviders de persistência (TDD, Testcontainers)

- [ ] 5.1 Escrever teste de integração com Testcontainers Postgres+pgvector: salvar chunk com vetor e ler de volta intacto; leitura ordenada por `ordinal` (TDD)
- [ ] 5.2 Escrever teste de integração: re-chunk substitui o conjunto do `document_id` (sem duplicatas) e cascade ao excluir o documento (TDD)
- [ ] 5.3 Implementar `dataproviders/repository/...` do chunk (`@Repository`, JDBC) que serializa/deserializa `vector(N)` e implementa Save/Find/replace
- [ ] 5.4 Implementar `dataproviders/repository/...` de leitura do `Document` (`@Repository`) implementando `FindDocumentByIdProvider`

## 6. Java — client de embedding (TDD, stub HTTP)

- [ ] 6.1 Escrever teste do client de embedding com servidor HTTP stub: envia textos, recebe vetores na mesma ordem; rejeita dimensão diferente de `N` (TDD)
- [ ] 6.2 Implementar `dataproviders/client/http/EmbeddingServiceHttpDataProvider` (`@Service`, `RestClient`) chamando `POST /embeddings`, implementando `EmbeddingProvider`

## 7. Java — use cases (TDD)

- [ ] 7.1 Escrever teste de `ChunkDocumentUseCase` (mock das portas): carrega documento, chunka, substitui chunks por `document_id`; depende só de portas (TDD)
- [ ] 7.2 Implementar `ChunkDocumentUseCase` (`@Named`)
- [ ] 7.3 Escrever teste de `GenerateEmbeddingsUseCase` (mock das portas): processa em lotes de `batchSize`, idempotente, reprocessa só chunks sem vetor, não usa Anthropic (TDD)
- [ ] 7.4 Implementar `GenerateEmbeddingsUseCase` (`@Named`)

## 8. Serviço Python — endpoint de embeddings (TDD)

- [ ] 8.1 Escrever teste de API (TestClient): `POST /embeddings` com N textos retorna N vetores de dimensão `N` na mesma ordem (TDD)
- [ ] 8.2 Implementar `POST /embeddings` carregando o modelo de embedding na subida (lifespan) e serializando a GPU (semáforo, como na extração)
- [ ] 8.3 Documentar o modelo de embedding escolhido (ex.: bge-m3) e a dimensão `N`; adicionar a dependência do modelo (sem segredos no repositório)

## 9. Integração, docs e validação fim a fim

- [ ] 9.1 Documentar variáveis/propriedades (`devbooks.*`: dimensão `N`, `maxTokens`, `overlapTokens`, `batchSize`, base URL do serviço de embedding) e como disparar chunking + embeddings por `document_id`
- [ ] 9.2 Atualizar README (subir Postgres+pgvector, serviço Python com `/embeddings`, rodar chunking e geração de embeddings)
- [ ] 9.3 (Usuário, na 4090) validar fim a fim com um livro real: ingerir → chunkar → gerar embeddings → conferir linhas em `chunk` com `vector(N)` preenchido e índice HNSW criado
