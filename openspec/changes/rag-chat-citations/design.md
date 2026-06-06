## Context

Esta é a fase final do produto: um chatbot RAG sobre livros técnicos em PDF. As fases anteriores entregaram a fundação Postgres/pgvector, o pipeline de ingestão, o chunking/embeddings e a busca híbrida com rerank. A fase `hybrid-search-rerank` já devolve, para uma consulta, uma lista de chunks ranqueados — cada um com o texto do trecho, o livro de origem, a página e um score de relevância.

Falta a ponta de geração: dada uma pergunta do usuário, recuperar os trechos mais relevantes, montar um prompt com esse contexto e pedir a um modelo **Claude (Anthropic)** que responda **apoiado exclusivamente nos trechos**, devolvendo **citações rastreáveis** (livro + página + score) para cada informação usada. Quando o contexto não sustentar a pergunta, o sistema deve dizer honestamente que não sabe, em vez de alucinar.

Restrições e decisões herdadas do projeto:

- API em **Java 25 / Spring Boot 4.0.6**, pacote raiz `santannaf.dev.books`, organizada pela skill `clean-project-structure` (entities/usecases/providers/dataproviders/entrypoint/config/exceptions; use cases com `@Named`; dataprovider HTTP com `@Service`; código em inglês).
- Spring Boot 4.x usa **Jackson 3.x** (`tools.jackson.*`); a recomendação do projeto é usar **`RestClient`** para HTTP/JSON em vez de manipular `ObjectMapper` diretamente.
- A chave da API da Anthropic vem **somente** da variável de ambiente `ANTHROPIC_API_KEY`; nunca no código, README, exemplos ou testes.
- Testes não chamam a API real da Anthropic; o cliente HTTP é exercitado contra um servidor stub.

## Goals / Non-Goals

**Goals:**

- Fluxo RAG completo: pergunta → recuperação de contexto (porta que reusa `hybrid-search-rerank`) → montagem de prompt → chamada à API Anthropic (Claude) → resposta.
- Citações rastreáveis: devolver a lista de chunks que sustentaram a resposta, cada um com `book`, `page` e `score`, ligados aos marcadores que o modelo citou.
- Guardrail anti-alucinação: sem contexto suficiente, responder que não sabe.
- Endpoint `POST /chat` com `{ question, conversationId? }`, retornando resposta + citações, com status HTTP coerentes.
- Integração externa resiliente: timeouts e erros da API Anthropic tratados com falha controlada e mensagem clara (sem vazar stack trace nem a chave).
- Organização em Clean Architecture: use case conhece apenas portas; o controller chama o use case.

**Non-Goals:**

- UI/frontend.
- Streaming da resposta (token a token) nesta fase — registrado como open question.
- Persistência obrigatória de histórico de conversa; o `conversationId` é aceito e propagado, mas o padrão é stateless.
- Fine-tuning, GraphRAG, avaliação automática de qualidade (faithfulness, etc.).
- Reescrever ou alterar a busca híbrida; ela é consumida por uma porta, sem mudar suas specs.

## Decisions

### D1 — Use case orquestra; portas isolam recuperação e geração

`AnswerQuestionUseCase` (`@Named`) coordena o fluxo: chama `RetrieveContextProvider` para obter os chunks, monta o prompt, chama `ChatCompletionProvider` para gerar a resposta e mapeia as citações. O use case depende **apenas de portas** em `providers/`; não conhece `RestClient`, SQL, nem o formato do corpo da API Anthropic. **Por quê:** respeita a inversão de dependência da skill e mantém a regra de negócio (montagem de prompt, guardrail, mapeamento de citações) testável por unidade com mocks. **Alternativa rejeitada:** colocar a chamada HTTP e a montagem do prompt no controller — acopla transporte a regra de negócio e dificulta teste.

### D2 — `RetrieveContextProvider` reaproveita `hybrid-search-rerank`

A recuperação de contexto é uma **porta** cuja implementação delega à busca híbrida já existente. O use case recebe os chunks recuperados (texto + `book` + `page` + `score`) sem saber se vieram de vetor, texto ou rerank. **Por quê:** a fase 4 já é a fonte de verdade da recuperação; reimplementar acoplaria as duas fases. **Alternativa rejeitada:** o use case chamar diretamente o repositório de busca — quebraria o limite entre as capabilities e duplicaria lógica de ranqueamento.

### D3 — Cliente Anthropic via `RestClient` no `POST /v1/messages`, sem SDK

`dataproviders/client/http/AnthropicChatCompletionDataProvider` (`@Service`) implementa `ChatCompletionProvider` usando `RestClient`, chamando o endpoint `POST /v1/messages` da API Anthropic com o header `anthropic-version` e a chave em `x-api-key`. **Por quê:** consistente com a diretriz do projeto (Spring Boot 4 / Jackson 3.x → `RestClient`), evita acoplar uma nova dependência de SDK e mantém o corpo da requisição/resposta sob controle explícito. **Alternativa rejeitada:** Anthropic Java SDK (`com.anthropic:anthropic-java`) — traz transporte próprio (OkHttp) e mais superfície de API do que o necessário; a equipe já padronizou `RestClient` para chamadas HTTP/JSON.

### D4 — Citações por marcadores numéricos + mapa de origem

No prompt, cada trecho recuperado recebe um marcador estável (ex.: `[1]`, `[2]`, …) com seu `book`/`page`. O modelo é instruído a citar os marcadores que usou. O use case então **mapeia os marcadores citados de volta** para os chunks recuperados, produzindo a lista de `Citation` (`book`, `page`, `score`, mais o índice/marcador). **Por quê:** marcadores numéricos são robustos para extrair e ligar de volta à origem, sem depender de o modelo repetir livro/página corretamente. **Alternativa rejeitada:** pedir ao modelo que escreva `livro, página` em texto livre — frágil para parsing e sujeito a o modelo errar a referência. **Alternativa adiável:** usar a feature nativa de *citations* da API Anthropic (blocos `document` + `citations`) — registrada como open question; o mapa por marcadores é suficiente e desacoplado nesta fase.

### D5 — Guardrail anti-alucinação na instrução + verificação de contexto

Duas camadas: (a) a **instrução do sistema** diz ao modelo para responder somente com base nos trechos e, se eles não bastarem, declarar que não sabe; (b) o use case trata o caso de **recuperação vazia** (nenhum chunk acima de um limiar mínimo) respondendo diretamente "não sei" sem chamar o modelo, sinalizado por `InsufficientContextException` ou por um `ChatAnswer` marcado como sem-contexto. **Por quê:** combinar instrução e verificação de contexto reduz alucinação e economiza uma chamada quando não há o que responder. **Alternativa rejeitada:** confiar apenas na instrução do modelo — não cobre o caso de contexto vazio e ainda gastaria uma chamada externa.

### D6 — Histórico de conversa opcional atrás de porta; padrão stateless

`conversationId` é aceito no corpo e propagado pelo use case. A persistência fica atrás de `ConversationStoreProvider` (porta opcional, implementação em `dataproviders/repository`, `@Repository`). Nesta fase o comportamento padrão é **stateless**: se nenhuma implementação de store estiver ativa, cada pergunta é independente. **Por quê:** mantém o escopo enxuto e a porta pronta para evolução, sem obrigar um modelo de dados de conversa agora. **Alternativa rejeitada:** embutir histórico no use case desde já — amplia o escopo e o modelo de dados sem necessidade clara nesta fase.

### D7 — Configuração externalizada e segredo por env var

`config/AnthropicProperties` traz base URL, `model` (id como `claude-sonnet-4-6` para custo/latência ou `claude-opus-4-8` para qualidade), `maxTokens`, `anthropic-version` e timeouts (connect/read). A **chave** vem de `ANTHROPIC_API_KEY` (env var), nunca de arquivo versionado. **Por quê:** segue as regras de configuração/segurança do projeto; troca de modelo e de timeouts sem recompilar. **Alternativa rejeitada:** hardcode de modelo/chave — viola segurança e dificulta operação.

## Risks / Trade-offs

- **Alucinação mesmo com contexto** → guardrail em duas camadas (instrução + verificação de contexto vazio); citações permitem ao usuário auditar a origem de cada afirmação.
- **Latência/erros da API Anthropic** → timeouts de connect/read configuráveis; erros mapeados para `ChatCompletionException` e traduzidos para um status HTTP coerente (ex.: 502/503), sem vazar stack trace nem a chave.
- **Vazamento de segredo em logs** → nunca logar a chave nem o payload completo; logs estruturados registram apenas metadados (tamanho do contexto, modelo, latência, presença de citações).
- **Marcador citado sem chunk correspondente** (modelo inventa `[9]`) → o mapeamento ignora marcadores fora do intervalo recuperado; a resposta só expõe citações que casam com chunks reais.
- **Acoplamento de contrato com a busca** → `RetrieveContextProvider` é a fronteira; mudanças no formato de chunk da fase 4 são absorvidas na implementação da porta, não no use case.
- **Custo por chamada** → escolha de modelo configurável (`claude-sonnet-4-6` como padrão de custo/latência); `maxTokens` limitado; sem streaming nesta fase reduz complexidade.

## Migration Plan

Aditivo; não altera specs nem comportamento das fases anteriores.

1. Definir entidades (`ChatAnswer`, `Citation`, `RetrievedChunk`) e exceções (`ChatCompletionException`, `InsufficientContextException`).
2. Definir as portas em `providers/` (`RetrieveContextProvider`, `ChatCompletionProvider`, `ConversationStoreProvider` opcional).
3. TDD do use case: testes de montagem de prompt, mapeamento de citações e guardrail sem-contexto antes da implementação de `AnswerQuestionUseCase`.
4. TDD do cliente Anthropic: teste do `AnthropicChatCompletionDataProvider` contra servidor HTTP stub (sucesso, timeout, erro 4xx/5xx) antes da implementação.
5. TDD do endpoint: teste de `ChatController` com MockMvc (200 com citações; 400 sem `question`; falha do provedor → status coerente) antes da implementação.
6. `config/AnthropicProperties` + leitura de `ANTHROPIC_API_KEY`; documentar env vars e exemplo de `curl` para `POST /chat`.

**Rollback:** remover os pacotes/classes desta fase e a configuração `AnthropicProperties`; as fases anteriores permanecem intactas, pois nada delas é modificado.

## Open Questions

- **Streaming** da resposta (SSE, token a token) — fora do escopo inicial; vale habilitar depois para melhorar a percepção de latência?
- Usar a **feature nativa de citations** da API Anthropic (blocos `document` + `citations`) em vez do mapa por marcadores numéricos, quando os trechos forem grandes?
- **Prompt caching** do bloco de instruções do sistema para reduzir custo/latência em alto volume?
- Limiar mínimo de score para considerar "contexto suficiente" — fixo, configurável ou relativo ao top-1?
- Persistência de histórico: a partir de quando o `ConversationStoreProvider` deixa de ser opcional e qual o modelo de dados de conversa?
- Número de chunks a injetar no prompt (top-k) — fixo ou ajustável por `maxTokens` do modelo escolhido?
