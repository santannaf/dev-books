## Context

`ingestion-pipeline` persiste cada livro como um `Document` no Postgres, com o Markdown completo (saída do serviço de extração Marker/PyMuPDF). `foundation-postgres-pgvector` provê Postgres com a extensão **pgvector** habilitada. Para fazer RAG, o Markdown precisa virar **chunks** recuperáveis e cada chunk precisa de um **embedding** no pgvector — base para a busca semântica das fases seguintes.

Restrições e decisões já dadas:

- A API Java 25 / Spring Boot 4 segue `clean-project-structure`: use cases com `@Named` (jakarta.inject) que conhecem **apenas portas** em `providers/`; implementações em `dataproviders/` (`repository/` → `@Repository`, `client/http/` → `@Service`, demais → `@Component`); código em inglês.
- O serviço Python (GPU) já existe (extração) e tem modelos carregados na subida; é o lugar natural para hospedar também o modelo de embedding.
- **Anthropic/Claude não gera embeddings.** É preciso um modelo de embedding dedicado; essa é a decisão central desta fase (D5).
- Deploy alvo: Ubuntu + RTX 4090; Java e Python no mesmo host/rede local.

Fora de escopo: busca/recuperação, reranking, chat. Esta fase produz e armazena chunks+vetores; não os consulta por similaridade ainda.

## Goals / Non-Goals

**Goals:**

- Chunking **determinístico e consciente de estrutura**: respeita headings, nunca corta um bloco de código cercado em ` ``` `, limita por tokens com overlap configurável e preserva a página de origem (`page_from`/`page_to`).
- Gerar embeddings dos chunks via um modelo de embedding dedicado, exposto pelo serviço Python em `POST /embeddings` (modelo local na GPU recomendado), com dimensão de vetor configurável.
- Persistir chunks e vetores na tabela `chunk` com índice ANN (HNSW) no pgvector, e ler chunks por documento.
- Portas e use cases que isolam chunking (puro) da geração de embeddings (HTTP) e da persistência (Postgres).

**Non-Goals:**

- Busca por similaridade, recuperação top-k, reranking, chat e citações.
- Re-chunking incremental sofisticado ou versionamento de estratégias de chunking (re-chunk é full por documento nesta fase).
- Escolha definitiva do modelo de embedding em produção — recomenda-se um, mas a dimensão e o provedor ficam parametrizáveis.
- Treinar/afinar modelo de embedding; autenticação entre Java e Python.

## Decisions

### D1 — Chunking determinístico e consciente de estrutura

A quebra é feita por um algoritmo determinístico (mesma entrada → mesmos chunks), em três níveis: (1) segmenta por **headings** Markdown (`#`..`######`), mantendo o heading corrente como contexto do chunk; (2) trata **blocos de código cercados** (` ``` `) como unidades indivisíveis — um bloco nunca é dividido entre chunks, mesmo que estoure o limite de tokens; (3) dentro de uma seção, agrupa parágrafos até o **limite de tokens** (`maxTokens`), aplicando **overlap** (`overlapTokens`) entre chunks consecutivos para preservar contexto. **Por quê:** RAG sobre livros técnicos depende de não fragmentar exemplos de código nem misturar seções; determinismo torna o chunking testável por unidade sem GPU/banco. **Alternativas rejeitadas:** quebra por janela fixa de caracteres (quebra código e frases); splitter baseado em LLM (não-determinístico, caro, desnecessário aqui).

### D2 — Contagem de tokens aproximada e desacoplada

`maxTokens`/`overlapTokens` usam um contador de tokens atrás de uma porta/estratégia (`TokenCounter`), com implementação padrão por heurística (aprox. palavras/sub-palavras) — sem acoplar a um tokenizer específico de modelo. **Por quê:** o limite de tokens precisa ser estável e testável; o tokenizer exato do modelo de embedding pode mudar (D5). **Alternativa rejeitada:** importar o tokenizer do modelo na JVM — acopla o domínio ao provedor e complica testes; pode ser introduzido depois sem mudar a porta.

### D3 — Página de origem derivada de marcadores no Markdown

Cada chunk guarda `page_from`/`page_to`. A origem de página vem de marcadores que o serviço de extração insere no Markdown (ex.: comentário `<!-- page: N -->` por quebra de página). Se o Markdown não tiver marcadores, `page_from`/`page_to` ficam nulos e o chunk ainda é válido. **Por quê:** citações por página são objetivo das fases de chat; capturar a página no chunking evita reprocessar o PDF depois. **Alternativa rejeitada:** reabrir o PDF para mapear offset→página — reintroduz dependência de PDF no Java, já evitada pela arquitetura.

### D4 — Chunking puro no domínio; sem infraestrutura

A estratégia de chunking é um serviço de domínio puro (sem Spring/IO): recebe o Markdown e `ChunkingOptions`, devolve `List<Chunk>`. `ChunkDocumentUseCase` (`@Named`) carrega o `Document` por uma porta (`FindDocumentByIdProvider`), chama o chunker e persiste via `SaveChunkProvider`. **Por quê:** a skill manda isolar regra de negócio de infra; chunking determinístico é testável por unidade sem mocks de IO. **Alternativa rejeitada:** porta `ChunkingProvider` com implementação em `dataproviders/` — adiciona indireção sem ganho, já que não há IO; mantém-se como classe de domínio injetável.

### D5 — Embeddings por modelo dedicado; recomendação = modelo local na GPU via serviço Python (DECISÃO CHAVE)

**Anthropic/Claude não expõe API de embeddings.** Portanto o embedding vem de um modelo dedicado, atrás da porta `EmbeddingProvider`. **Recomendado:** hospedar um **modelo de embedding local na GPU** (RTX 4090) dentro do serviço Python já existente, exposto por `POST /embeddings` (recebe textos, devolve vetores). Modelos candidatos multilíngues (livros podem ter conteúdo em pt/en): **BAAI/bge-m3** (denso, 1024 dims) ou **intfloat/multilingual-e5-large** (1024 dims). A dimensão `N` do vetor é **parâmetro de configuração** e fixa o `vector(N)` da tabela (D6).

Trade-offs entre as opções:

| Critério | Local na GPU (recomendado) | API externa (Voyage/OpenAI/Cohere) |
| --- | --- | --- |
| Custo | Sem custo por token; usa hardware já disponível | Pago por token; recorrente conforme volume de livros |
| Privacidade | Conteúdo dos livros não sai do host | Texto trafega para terceiros (licenciamento/privacidade) |
| Dimensão do vetor | Definida pelo modelo (ex.: 1024) e fixa | Definida pelo provedor (ex.: OpenAI `text-embedding-3-small` = 1536; Voyage varia) |
| Latência | Sem ida à internet; limitada pela GPU; lote local | Rede + fila do provedor; rate limits |
| Operação | Requer VRAM/coabitação com Marker, versionar o modelo | Sem GPU para embeddings; depende de chave/quota |
| Reprodutibilidade | Versão do modelo fixada localmente | Sujeita a mudanças do provedor |

**Por quê o local:** privacidade do acervo, custo zero por token e GPU já provisionada. **Alternativa registrada (não rejeitada):** API externa via mesma porta `EmbeddingProvider` — vale se a GPU ficar saturada pela extração ou se a operação preferir não versionar modelos; troca-se só a implementação em `dataproviders/client/http/` e o parâmetro de dimensão. A coabitação GPU embedding+Marker é serializada como já feito na extração (semáforo), evitando estouro de VRAM.

### D6 — Schema `chunk` com `vector(N)` e índice HNSW

Tabela `chunk`: `id`, `document_id` (FK → `document`, `ON DELETE CASCADE`), `ordinal` (ordem no documento), `heading` (texto do heading de contexto, nulo se ausente), `content` (texto do chunk), `page_from`/`page_to` (nuláveis), `token_count`, `embedding vector(N)`, `created_at`. Índice ANN **HNSW** sobre `embedding` para futura busca por similaridade; **IVFFlat** fica como alternativa comentada na migração (HNSW dá melhor recall/latência sem treinar listas, ao custo de mais memória/tempo de build — adequado ao volume de livros). A **distância** (cosine vs L2) acompanha o modelo escolhido em D5 e fica registrada na migração (cosine como padrão para os candidatos). **Por quê:** `vector(N)` casa com a dimensão do modelo; HNSW é o índice recomendado do pgvector para recall alto. **Alternativa rejeitada:** uma coluna por dimensão / array `float[]` sem pgvector — perde os operadores de distância e o índice ANN.

### D7 — Portas e dataproviders (Clean Architecture)

- `EmbeddingProvider` (porta) → `dataproviders/client/http/EmbeddingServiceHttpDataProvider` (`@Service`, `RestClient`) chamando `POST /embeddings` do serviço Python.
- `SaveChunkProvider` e `FindChunksByDocumentProvider` (portas) → `dataproviders/repository/...` (`@Repository`, JDBC/Postgres) gravando/lendo `chunk`, serializando o vetor para `vector(N)`.
- `FindDocumentByIdProvider` (porta) → implementação em `dataproviders/repository/...` (`@Repository`) lendo o `Document` (entidade de `ingestion-pipeline`).
- Use cases `ChunkDocumentUseCase` e `GenerateEmbeddingsUseCase` (`@Named`) dependem só dessas portas. `GenerateEmbeddingsUseCase` lê chunks sem embedding, chama `EmbeddingProvider` em lote e persiste os vetores via `SaveChunkProvider` (update). **Por quê:** respeita a inversão de dependência da skill; cada integração isolada e testável.

### D8 — Geração em lote e idempotência

`GenerateEmbeddingsUseCase` processa chunks em **lotes** (`batchSize` configurável) para amortizar a chamada à GPU. Re-executar o chunking de um documento **substitui** os chunks daquele `document_id` (delete + insert) para evitar duplicatas; gerar embeddings é idempotente por chunk (sobrescreve o vetor). **Por quê:** livros grandes geram muitos chunks; lote reduz overhead HTTP/GPU; substituição total evita estado inconsistente entre re-runs. **Alternativa rejeitada:** merge incremental por hash de conteúdo — útil depois, desnecessário agora.

## Risks / Trade-offs

- **GPU compartilhada (embedding + Marker)** → serializar o uso da GPU (semáforo, como na extração); embeddings em lote; documentar VRAM mínima do modelo escolhido.
- **Dimensão do vetor fixa no schema** → mudar de modelo com outra dimensão exige migração (`vector(N)` novo) e re-embedding; mitigação: `N` centralizado em config e migração versionada; re-embedding é full por documento (D8).
- **Markdown sem marcadores de página** → `page_from`/`page_to` ficam nulos; citações por página degradam graciosamente; mitigação: extração passa a emitir marcadores de página (acompanhar `extraction-artifact-contract`).
- **Bloco de código maior que `maxTokens`** → o chunk excede o limite por ser indivisível (D1); mitigação: aceitar o overflow e registrar `token_count` real; o limite é alvo, não invariante rígido para código.
- **Contador de tokens heurístico diverge do tokenizer do modelo** → limites aproximados; mitigação: porta `TokenCounter` trocável por um tokenizer real sem mudar use cases (D2).
- **Custo/privacidade se optar por API externa** → trafega conteúdo dos livros e gera custo por token; mitigação: opção local é o padrão; a porta permite trocar sem tocar no domínio (D5).
- **Build do índice HNSW em volume grande** → custo de memória/tempo; mitigação: criar o índice após carga inicial; IVFFlat documentado como alternativa de menor memória (D6).

## Migration Plan

Aditivo sobre as fases anteriores; nenhuma quebra de contrato existente.

1. **Banco:** migração versionada criando a tabela `chunk` (`embedding vector(N)`, FK para `document` com cascade) e o índice HNSW; deixar IVFFlat comentado. Requer a extensão `pgvector` (já de `foundation-postgres-pgvector`).
2. **Serviço Python:** adicionar `POST /embeddings` carregando o modelo de embedding na subida (lifespan) e serializando a GPU; documentar o modelo e a dimensão.
3. **Java (TDD primeiro):** entidades (`Chunk`, `ChunkingOptions`, `Embedding`), serviço de domínio de chunking, portas, dataproviders (HTTP de embedding + repository de chunk/document), use cases, configuração (`ChunkingProperties`, `EmbeddingProperties` com a dimensão `N`).
4. **Validação:** unit de chunking (código/headings/overlap/página), integração de persistência com Testcontainers Postgres+pgvector, client de embedding com stub HTTP; ponta a ponta num livro real (usuário, na 4090).

**Rollback:** dropar a tabela `chunk` (não referenciada por outras fases ainda) e reverter o endpoint `POST /embeddings` e os pacotes Java novos; `Document` e o pgvector permanecem intactos.

## Open Questions

- Modelo de embedding definitivo e sua dimensão `N` (bge-m3 1024 vs multilingual-e5-large 1024 vs externo)? Fixa `vector(N)` e a distância do índice.
- Distância padrão do índice HNSW: cosine (padrão para os candidatos) ou L2/IP conforme o modelo final?
- `maxTokens`/`overlapTokens` iniciais (ex.: 512/64) — calibrar com os livros reais.
- O serviço Python deve manter o modelo de embedding sempre quente junto do Marker (mais VRAM ociosa) ou carregar sob demanda?
- O chunking deve ser disparado automaticamente ao final da ingestão (evento) ou por endpoint/comando explícito por `document_id` nesta fase?
- Política de re-chunk/re-embedding quando o Markdown de um livro for re-extraído (full replace já decidido em D8 — confirmar gatilho).
