## ADDED Requirements

### Requirement: Embed query reusing the embedding provider

A busca vetorial SHALL converter a `query` em vetor reusando o **mesmo `EmbeddingProvider`** da fase de chunking/embeddings, de modo que a representação da consulta pertença à mesma família e dimensão dos vetores do índice. O fluxo MUST falhar de forma clara se a dimensão do vetor da query não for compatível com a coluna `chunk.embedding`.

#### Scenario: Query embeddada com o mesmo modelo do índice

- **WHEN** uma busca vetorial é executada para uma `query`
- **THEN** a `query` é embeddada pelo `EmbeddingProvider` e o vetor resultante tem a mesma dimensão de `chunk.embedding`

#### Scenario: Dimensão incompatível

- **WHEN** o vetor da query tem dimensão diferente da coluna `chunk.embedding`
- **THEN** a operação falha com erro claro, sem executar a consulta KNN

### Requirement: KNN cosine search over chunk embeddings

A busca vetorial SHALL recuperar os `kVector` chunks mais próximos da query por **distância de cosseno** sobre `chunk.embedding` no pgvector, usando o índice ANN, e MUST retornar para cada chunk sua referência (`book`, `page`), o texto e um `score` em que **maior é melhor** (derivado da distância, p.ex. `1 - distância`).

#### Scenario: Retorna os k vizinhos mais próximos

- **WHEN** a busca vetorial roda com `kVector = 50`
- **THEN** o serviço retorna no máximo 50 chunks ordenados por similaridade de cosseno decrescente, cada um com `book`, `page`, texto e `score`

#### Scenario: Consulta usa distância de cosseno e o limite k

- **WHEN** o SQL de KNN é montado para a query
- **THEN** ele ordena por distância de cosseno entre `chunk.embedding` e o vetor da query (`<=>`) e limita o resultado a `kVector`, vinculando o vetor como parâmetro

#### Scenario: Nenhum chunk indexado

- **WHEN** não há chunks com embedding para o escopo da busca
- **THEN** a busca vetorial retorna uma lista vazia, sem erro

### Requirement: Vector search honors filters

Quando a busca recebe `filters` (p.ex. `book`), a recuperação vetorial MUST aplicá-los na consulta KNN antes de retornar os candidatos, restringindo o conjunto de chunks considerados.

#### Scenario: Filtro por livro

- **WHEN** a busca vetorial recebe `filters.book = "livro-x"`
- **THEN** somente chunks cujo `book` é `livro-x` entram no KNN e no resultado

### Requirement: Vector search behind a port

A recuperação vetorial SHALL ser exposta por uma porta (`VectorSearchProvider`) em `providers/`, implementada em `dataproviders/repository` e anotada com `@Repository`. O `HybridSearchUseCase` MUST depender apenas da porta, não do mecanismo concreto de acesso ao Postgres.

#### Scenario: Use case não conhece o acesso a dados

- **WHEN** o `HybridSearchUseCase` executa a recuperação vetorial
- **THEN** ele chama apenas a porta `VectorSearchProvider`, sem conhecer SQL, `JdbcTemplate` ou pgvector diretamente
