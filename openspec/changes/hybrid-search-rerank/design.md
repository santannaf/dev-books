## Context

O RAG sobre livros técnicos já tem os trechos persistidos: a fase `chunking-embeddings` criou a tabela `chunk` com o texto do trecho, sua referência (`book`, `page`) e a coluna `embedding vector(N)` com índice ANN no pgvector, populada por um `EmbeddingProvider` dedicado (modelo de embeddings, possivelmente servido pelo Python via `POST /embeddings`). Esta fase implementa a **recuperação**.

Livros técnicos misturam prosa (boa para busca semântica) com identificadores exatos — nomes de classes, flags de CLI, números de versão, símbolos — que a busca vetorial frequentemente erra porque o embedding "borra" o termo literal. A busca lexical acerta o termo exato mas perde paráfrase e sinônimo. A prática consolidada em RAG é **combinar as duas** e depois **reranquear** com um cross-encoder, que lê query e trecho juntos e é muito mais preciso que a similaridade de embeddings — porém caro, então só roda sobre poucos candidatos.

Restrições: API **Java 25 / Spring Boot 4.0.6** (pacote raiz `santannaf.dev.books`), Postgres + pgvector já provisionados, serviço **Python (GPU)** já existente para embeddings. A estrutura Java segue a skill `clean-project-structure` (use cases `@Named`; `dataproviders/repository` → `@Repository`; `dataproviders/client/http` → `@Service`; use case só conhece portas; código em inglês).

## Goals / Non-Goals

**Goals:**

- `POST /search` `{ query, topK, filters? }` → lista de chunks ranqueados com `score`, `book` e `page`.
- Busca **vetorial** (KNN cosseno no pgvector) reusando o `EmbeddingProvider` para embeddar a query.
- Busca **lexical** (full-text `tsvector`/`ts_rank` do Postgres).
- **Fusão** dos dois rankings por **RRF**, determinística e sem depender de escala de score.
- **Rerank** final do top-N por cross-encoder via `POST /rerank` no serviço Python.
- Orquestração no `HybridSearchUseCase` (`@Named`), com portas `VectorSearchProvider`, `LexicalSearchProvider`, `RerankProvider` e reuso do `EmbeddingProvider`.
- Parâmetros de busca externalizados e cobertura por testes (RRF determinístico, montagem de SQL, reranker stub, fim a fim com Testcontainers).

**Non-Goals:**

- **Geração de resposta com LLM / chat** (fase 5) — esta fase entrega só os chunks ranqueados.
- Criação ou reembedding de chunks (responsabilidade da fase 3).
- BM25 real via extensão (`pg_search`/ParadeDB) — apenas avaliado como alternativa; usamos full-text nativo.
- Autenticação/autorização do endpoint, paginação, cache de resultados, multi-tenant.
- Reescrita de query (HyDE, expansão por LLM), busca multi-vetor ou re-ranqueamento por LLM.

## Decisions

### D1 — Recuperação híbrida: vetorial + lexical fundidas por RRF

A busca roda **duas recuperações independentes** — vetorial e lexical — e funde os rankings com **Reciprocal Rank Fusion**. Cada documento recebe `score = Σ 1 / (rrfK + rank_i)` somando sobre as listas em que aparece (`rank` baseado em 1).

**Por quê:** RRF combina rankings de origens com **escalas de score incomparáveis** (distância de cosseno vs. `ts_rank`) usando só a **posição**, sem normalização frágil; é simples, robusto e o padrão de fato. Cobre as duas falhas: vetorial pega paráfrase, lexical pega o termo exato.

**Alternativas rejeitadas:**
- **Só vetorial:** mais simples, mas erra identificadores exatos e termos raros.
- **Só lexical:** acerta termo exato, perde semântica/sinônimo.
- **Soma ponderada de scores normalizados** (min-max/z-score): exige normalizar escalas heterogêneas, sensível a outliers e à distribuição por query; mais frágil que RRF.

### D2 — Constante do RRF e `k` por etapa

Constante **`rrfK = 60`** (valor canônico da literatura de RRF; amortece o peso das primeiras posições). Cada recuperação devolve seu próprio `k`: **`kVector`** e **`kLexical`** (default sugerido **50** cada) — candidatos suficientes para a fusão sem sobrecarregar a etapa seguinte. Todos configuráveis em `config`.

**Por quê:** separar `k` por etapa permite ajustar recall de cada fonte de forma independente; `rrfK` isolado e nomeado deixa o comportamento explícito e testável.

**Alternativa rejeitada:** um `k` único global — acopla o recall das duas fontes e dificulta tuning.

### D3 — Lexical via full-text nativo do Postgres (`tsvector`/`ts_rank`)

A busca lexical usa **full-text search nativo**: uma coluna/expressão `tsvector` sobre o texto do chunk, consultada com **`websearch_to_tsquery`** e ordenada por **`ts_rank`**, com índice **GIN**. A query é gerada via `websearch_to_tsquery` (sintaxe amigável: aspas, `or`, `-`).

**Por quê:** zero dependências novas, já disponível no Postgres provisionado, bom o bastante como sinal lexical para o RRF. `websearch_to_tsquery` tolera entrada livre do usuário sem erro de parsing.

**Alternativa rejeitada / comentada:** **BM25** real via `pg_search`/ParadeDB ou Elasticsearch — ranking lexical superior, mas adiciona extensão/serviço e operação; o ganho marginal não justifica nesta fase, já que o **rerank** (D5) corrige a ordenação fina. Reavaliar se a qualidade lexical se mostrar insuficiente.

### D4 — Vetorial reusa o `EmbeddingProvider`; KNN por cosseno no pgvector

A `query` é convertida em vetor pelo **mesmo `EmbeddingProvider`** da fase 3 (mesma família/dimensão do índice, senão a distância não faz sentido). O SQL ordena por **distância de cosseno** (`embedding <=> :queryVector`) com `LIMIT :kVector`, aproveitando o índice ANN. Reporta-se `score = 1 - distância` para uniformizar "maior é melhor".

**Por quê:** consistência de espaço vetorial entre indexação e consulta é obrigatória; reusar a porta evita divergência de modelo. `<=>` casa com índice de cosseno.

**Alternativa rejeitada:** novo provider de embeddings só para a query — risco de modelo/dimensão divergente do índice.

### D5 — Rerank final por cross-encoder no serviço Python (`POST /rerank`)

Após a fusão, apenas o **top-N** (`rerankTopN`, default sugerido **20**) é enviado ao serviço Python em **`POST /rerank`** `{ query, passages: [{id, text}] }`; o **cross-encoder na GPU** devolve um score por par `(query, passage)` e a lista é reordenada por esse score. O endpoint final aplica `topK` sobre o resultado reranqueado.

**Por quê:** o cross-encoder é o sinal de relevância mais forte, mas O(N) por inferência cara; rodar só sobre o top-N pós-fusão mantém o custo previsível e o ganho de precisão alto. A GPU já hospeda os modelos de extração/embedding — coeso.

**Alternativas rejeitadas:**
- **Reranquear todos os candidatos:** custo/latência altos sem ganho proporcional.
- **Rerank por LLM:** mais caro e mais lento que um cross-encoder dedicado; pertence à fase de chat, não à recuperação.

### D6 — Pular o rerank quando não agrega

O rerank é **pulado** quando: a fusão retorna **≤ 1 candidato** (nada a reordenar), ou o **serviço de rerank está indisponível** (fallback gracioso para a ordem do RRF), ou um flag de configuração o **desabilita** (`rerankEnabled=false`, útil em ambiente sem GPU/local). Nesses casos o resultado é a ordenação do RRF truncada a `topK`.

**Por quê:** recuperação não pode ficar indisponível por causa de uma etapa opcional de qualidade; degradar para RRF é aceitável e testável.

**Alternativa rejeitada:** falhar a busca inteira se o reranker cair — torna o endpoint frágil a um componente de GPU.

### D7 — Java em Clean Architecture; portas explícitas

`HybridSearchUseCase` (`@Named`) conhece apenas portas: `EmbedQueryProvider` (ou o `EmbeddingProvider` reusado), `VectorSearchProvider`, `LexicalSearchProvider`, `RerankProvider`. Implementações: `dataproviders/repository/postgres/VectorSearchDataProvider` e `LexicalSearchDataProvider` (`@Repository`); `dataproviders/client/http/RerankHttpDataProvider` (`@Service`). A **fusão RRF** é lógica de domínio pura (uma classe/serviço de domínio sem I/O), portanto **unit-testável de forma determinística**. O controller (`entrypoint/controller/api/SearchController`) converte request/response e chama o use case.

**Por quê:** respeita a inversão de dependência da skill; mantém RRF testável sem banco; cada integração isolada atrás de porta.

**Alternativa rejeitada:** colocar SQL/HTTP/fusão no controller ou no use case — viola a estrutura e impede testar a fusão isoladamente.

### D8 — Contrato do endpoint e dos `filters`

`POST /search` `{ "query": string, "topK": int, "filters"?: { "book"?: string } }`. Resposta: lista de `{ "chunkId", "book", "page", "score", "text" }` ordenada por relevância final. `filters` aplica-se **nas duas** recuperações (ex.: `WHERE book = :book` no vetorial e no lexical) antes da fusão. `topK` ausente assume um default (ex.: 10) e é limitado por um teto.

**Por quê:** filtro coerente entre as fontes evita que a fusão misture escopos diferentes; resposta carrega a referência (`book`, `page`) exigida pelo RAG.

## Risks / Trade-offs

- **Modelo/dimensão de embedding da query divergente do índice** → reusar exatamente o `EmbeddingProvider` da fase 3; teste fim a fim com Testcontainers valida o caminho real.
- **Qualidade lexical do full-text inferior a BM25** → mitigado pelo rerank (D5); BM25 fica como evolução documentada (D3) caso a precisão lexical seja insuficiente.
- **Reranker (GPU) indisponível ou lento** → fallback para a ordem do RRF (D6); timeout configurável no `RerankProvider`; nunca derruba a busca.
- **Custo do rerank cresce com `rerankTopN`** → `rerankTopN` pequeno e configurável; só o top-N pós-fusão é enviado.
- **Índice GIN de `tsvector` ausente** → full-text vira *seq scan* lento; migração aditiva cria a coluna/índice; documentar.
- **Injeção em SQL/`tsquery`** → usar **parâmetros vinculados** e `websearch_to_tsquery` (não concatenar entrada do usuário); tratar query externa como não confiável.
- **RRF mascarando ausência de overlap** → quando vetorial e lexical não compartilham documentos, RRF só intercala; aceitável, e o rerank reordena o conjunto unido.

## Migration Plan

Aditivo; nada existente é alterado em comportamento.

1. (Se necessário) Migração aditiva no Postgres: coluna/expressão `tsvector` + índice **GIN** sobre o texto de `chunk` para a busca lexical.
2. Adicionar ao serviço Python o endpoint `POST /rerank` (cross-encoder, GPU) — TDD com stub no lado Java.
3. Java: criar portas, dataproviders (repository Postgres + client HTTP), serviço de domínio RRF, use case e controller — **testes antes** (RRF determinístico → SQL KNN/full-text → reranker stub → fim a fim Testcontainers).
4. Externalizar parâmetros (`kVector`, `kLexical`, `rrfK`, `rerankTopN`, `rerankEnabled`, base URL do reranker) em `application.properties`/`config`.
5. Validar fim a fim com Postgres+pgvector semeado (usuário executa testes e a 4090 para o reranker real).

**Rollback:** remover controller/use case/providers da busca e o endpoint `POST /rerank`; a migração de `tsvector`/GIN é aditiva e pode permanecer sem efeito colateral.

## Open Questions

- Defaults finais de `kVector`/`kLexical`/`rerankTopN` e teto de `topK` — confirmar empiricamente com livros reais.
- `tsvector` materializado em coluna (mais rápido, ocupa espaço, precisa manter na ingestão) vs. expressão calculada no índice — qual adotar?
- Configuração de idioma do full-text (`english` vs. `simple` vs. detecção por livro) — livros técnicos costumam ser em inglês; assumir `english`?
- O serviço Python deve expor `POST /rerank` separado ou um endpoint combinado de embeddings+rerank? (provável: separado, modelos distintos.)
- `filters` além de `book` (ex.: por capítulo/seção) — adiar até a fase de chat pedir?
