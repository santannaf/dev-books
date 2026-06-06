## ADDED Requirements

### Requirement: Reciprocal Rank Fusion of vector and lexical rankings

O `HybridSearchUseCase` SHALL fundir os rankings da busca vetorial e da busca lexical por **Reciprocal Rank Fusion (RRF)**, atribuindo a cada chunk `score = Σ 1 / (rrfK + rank_i)` somado sobre as listas em que o chunk aparece, com `rank` baseado em 1. A fusão MUST ser **determinística** e independente da escala dos scores de origem (usa apenas a posição), e MUST deduplicar chunks que aparecem nas duas listas somando suas contribuições.

#### Scenario: Fusão determinística de dois rankings

- **WHEN** as buscas vetorial e lexical retornam listas conhecidas de chunks
- **THEN** o RRF produz, para a mesma entrada, sempre a mesma ordenação final, calculada por `1 / (rrfK + rank)`

#### Scenario: Chunk presente nas duas listas soma as contribuições

- **WHEN** um chunk aparece na lista vetorial e na lexical
- **THEN** seu score RRF é a soma de `1/(rrfK + rank_vetorial)` e `1/(rrfK + rank_lexical)`, contado uma única vez no resultado

#### Scenario: Posição domina a escala do score de origem

- **WHEN** um chunk tem score vetorial bruto baixo mas está em posição alta no ranking vetorial
- **THEN** sua contribuição RRF depende apenas do `rank`, não do valor bruto do score

### Requirement: Configurable RRF constant and per-stage k

A constante de RRF (`rrfK`), o `kVector`, o `kLexical` e o `rerankTopN` SHALL ser configuráveis. O `rrfK` SHALL ter um valor padrão definido (canônico **60**) e cada etapa de recuperação SHALL usar seu próprio `k`.

#### Scenario: Constante de RRF padrão aplicada

- **WHEN** nenhum valor de `rrfK` é configurado
- **THEN** a fusão usa `rrfK = 60`

#### Scenario: k por etapa é respeitado

- **WHEN** `kVector` e `kLexical` são configurados com valores distintos
- **THEN** a busca vetorial limita-se a `kVector` e a lexical a `kLexical` antes da fusão

### Requirement: Cross-encoder rerank of top-N via Python service

Após a fusão, o `HybridSearchUseCase` SHALL enviar apenas o **top-N** (`rerankTopN`) do resultado fundido ao serviço Python em **`POST /rerank`** `{ query, passages: [{ id, text }] }`, e MUST reordenar esses candidatos pelo score por par `(query, passage)` devolvido pelo **cross-encoder**. O endpoint final aplica `topK` sobre a lista já reranqueada.

#### Scenario: Reordenação pelo cross-encoder

- **WHEN** o serviço de rerank devolve scores que invertem a ordem de dois candidatos do top-N
- **THEN** a lista final reflete a nova ordem dada pelo cross-encoder

#### Scenario: Apenas o top-N é reranqueado

- **WHEN** a fusão produz mais que `rerankTopN` candidatos
- **THEN** somente os `rerankTopN` primeiros são enviados ao `POST /rerank`; os demais não são reranqueados

### Requirement: Rerank is skipped gracefully when it adds no value

O rerank SHALL ser pulado quando houver **≤ 1 candidato** após a fusão, quando o rerank estiver **desabilitado** por configuração (`rerankEnabled = false`), ou quando o **serviço de rerank estiver indisponível**. Nesses casos a busca MUST retornar a ordenação do RRF truncada a `topK`, sem falhar.

#### Scenario: Reranker indisponível usa a ordem do RRF

- **WHEN** o serviço de rerank está fora do ar ou estoura o timeout
- **THEN** a busca retorna o resultado ordenado pelo RRF (truncado a `topK`), sem erro para o cliente

#### Scenario: Rerank desabilitado por configuração

- **WHEN** `rerankEnabled = false`
- **THEN** nenhuma chamada a `POST /rerank` é feita e o resultado é a ordenação do RRF truncada a `topK`

#### Scenario: Um único candidato não é reranqueado

- **WHEN** a fusão retorna apenas um chunk
- **THEN** o rerank é pulado e esse chunk é retornado diretamente

### Requirement: Rerank provider behind a port

A integração com o cross-encoder SHALL ser exposta por uma porta (`RerankProvider`) em `providers/`, implementada em `dataproviders/client/http` e anotada com `@Service`. O `HybridSearchUseCase` MUST depender apenas da porta, não do `RestClient` nem do contrato HTTP do serviço Python.

#### Scenario: Use case não conhece o transporte HTTP

- **WHEN** o `HybridSearchUseCase` solicita o rerank dos candidatos
- **THEN** ele chama apenas a porta `RerankProvider`, sem conhecer `RestClient`, URL ou JSON do serviço de rerank

### Requirement: Hybrid search orchestrated in a use case

A orquestração (embeddar query, disparar as duas buscas, fundir por RRF, reranquear, truncar a `topK`) SHALL viver no `HybridSearchUseCase` anotado com `@Named`, dependendo apenas de portas, conforme `clean-project-structure`. A lógica de **RRF** SHALL ser domínio puro, sem I/O, e portanto unit-testável de forma determinística.

#### Scenario: Use case depende só de portas

- **WHEN** o `HybridSearchUseCase` é construído
- **THEN** suas dependências são apenas portas (`EmbeddingProvider`, `VectorSearchProvider`, `LexicalSearchProvider`, `RerankProvider`), sem acesso direto a banco ou HTTP

#### Scenario: RRF testável sem infraestrutura

- **WHEN** a fusão RRF é exercida em teste de unidade
- **THEN** ela é avaliada com listas em memória, sem Postgres nem serviço de rerank
