## ADDED Requirements

### Requirement: Search endpoint contract

A API Java SHALL expor `POST /search` recebendo `{ query, topK, filters? }` e responder `200` com uma **lista de chunks ranqueados** por relevância final, em que cada item MUST conter `chunkId`, `book`, `page`, `score` e o `text` do trecho. O endpoint SHALL delegar a recuperação ao `HybridSearchUseCase` e aplicar `topK` ao resultado final.

#### Scenario: Busca bem-sucedida retorna chunks ranqueados

- **WHEN** chega `POST /search` com `query` válida e `topK = 10`
- **THEN** a API responde `200` com até 10 chunks ordenados por relevância, cada um com `chunkId`, `book`, `page`, `score` e `text`

#### Scenario: Sem resultados

- **WHEN** a busca não encontra nenhum chunk relevante
- **THEN** a API responde `200` com uma lista vazia

### Requirement: Search request validation

O endpoint MUST validar a entrada: `query` ausente ou em branco SHALL resultar em `400` sem executar a busca. Quando `topK` é omitido, o endpoint SHALL aplicar um valor padrão; `topK` MUST ser limitado por um teto máximo para proteger o serviço.

#### Scenario: Query ausente

- **WHEN** o corpo de `POST /search` não traz `query` ou ela está em branco
- **THEN** a API responde `400` e nenhuma busca é executada

#### Scenario: topK omitido usa o padrão

- **WHEN** `POST /search` traz `query` mas omite `topK`
- **THEN** a API aplica o `topK` padrão configurado

#### Scenario: topK acima do teto é limitado

- **WHEN** `POST /search` traz um `topK` acima do teto máximo
- **THEN** a API limita o número de resultados ao teto, sem erro

### Requirement: Filters forwarded to retrieval

Quando `POST /search` traz `filters` (p.ex. `book`), o endpoint MUST repassá-los ao `HybridSearchUseCase` para que sejam aplicados de forma coerente nas duas recuperações (vetorial e lexical) antes da fusão.

#### Scenario: Filtro por livro chega à recuperação

- **WHEN** `POST /search` traz `filters.book = "livro-x"`
- **THEN** o use case recebe o filtro e restringe vetorial e lexical ao livro `livro-x`

### Requirement: Search endpoint in the API entrypoint layer

O endpoint SHALL residir em `entrypoint/controller/api` (`SearchController`), conter apenas conversão de request/response e a chamada ao use case, sem regra de recuperação, SQL ou HTTP, conforme `clean-project-structure`.

#### Scenario: Controller só converte e delega

- **WHEN** o `SearchController` trata uma requisição
- **THEN** ele converte o request, chama o `HybridSearchUseCase` e mapeia a resposta, sem conter lógica de RRF, KNN, full-text ou chamada ao reranker
