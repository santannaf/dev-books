## Why

As fases anteriores entregaram ingestão, chunking/embeddings e busca híbrida com rerank, que devolve trechos ranqueados de livros com referência a livro e página. Falta a ponta que entrega valor ao usuário: **responder perguntas em linguagem natural sobre os livros**, usando os trechos recuperados como contexto e citando de onde cada informação veio. Esta mudança fecha o fluxo RAG — recuperar contexto, gerar resposta com a API da Anthropic (Claude) e devolver **citações rastreáveis** aos chunks de origem (livro + página).

## What Changes

- Criar o **fluxo RAG de chat**: receber pergunta → recuperar contexto via busca híbrida (fase `hybrid-search-rerank`) → montar prompt com os trechos numerados → chamar a **API da Anthropic (Claude)** → responder.
- Devolver **citações rastreáveis**: a resposta inclui a lista de chunks que sustentaram o conteúdo, cada um com `book`, `page` e `score`. O modelo referencia os trechos por marcador numérico; o use case mapeia os marcadores citados de volta para os chunks de origem.
- Aplicar um **guardrail anti-alucinação**: quando não houver contexto suficiente, responder honestamente que não sabe, em vez de inventar.
- Expor o endpoint **`POST /chat`** com corpo `{ question, conversationId? }` (entrypoint `controller/api`), atendido pelo use case `AnswerQuestionUseCase` (`@Named`).
- Adicionar a porta `ChatCompletionProvider` (cliente HTTP da API Anthropic, em `dataproviders/client/http`, `@Service`) e a porta `RetrieveContextProvider` (reaproveita a busca da fase `hybrid-search-rerank`).
- Tratar a chave da API via variável de ambiente **`ANTHROPIC_API_KEY`** — nunca no código ou no repositório. Tratar timeouts e erros da API externa com falha controlada.
- Histórico de conversa **opcional** nesta fase: o `conversationId` é aceito e propagado, mas a persistência fica atrás de uma porta opcional (`ConversationStoreProvider`); o comportamento padrão é stateless (sem histórico).

## Capabilities

### New Capabilities

- `rag-chat`: orquestração do fluxo pergunta→resposta — recupera contexto via busca híbrida, monta o prompt com os trechos numerados, chama a API da Anthropic (Claude), aplica o guardrail anti-alucinação e produz a resposta.
- `answer-citations`: rastreamento e devolução de citações — registra quais chunks entraram no prompt, identifica quais foram citados na resposta e devolve cada citação com `book`, `page` e `score`.
- `chat-endpoint`: fronteira HTTP de chat — `POST /chat` recebe `{ question, conversationId? }`, delega ao use case e devolve resposta + citações, com status HTTP coerentes para pergunta inválida e falha do provedor externo.

### Modified Capabilities

<!-- Nenhuma. Esta fase consome a busca da fase hybrid-search-rerank por uma porta, sem alterar requisitos de specs já existentes. -->

## Impact

- **API Java** em `src/main/java/santannaf/dev/books/`: novos pacotes/classes seguindo `clean-project-structure` — `entities/` (`ChatAnswer`, `Citation`, `RetrievedChunk`), `usecases/` (`AnswerQuestionUseCase` com `@Named`), `providers/` (`RetrieveContextProvider`, `ChatCompletionProvider`, `ConversationStoreProvider` opcional), `dataproviders/client/http/` (`AnthropicChatCompletionDataProvider` com `@Service`), `entrypoint/controller/api/` (`ChatController`), `config/` (`AnthropicProperties`), `exceptions/` (`ChatCompletionException`, `InsufficientContextException`).
- **Configuração**: `config/AnthropicProperties` com base URL, model id (ex.: `claude-sonnet-4-6` para custo/latência ou `claude-opus-4-8` para qualidade), `maxTokens` e timeouts; chave por env var `ANTHROPIC_API_KEY`.
- **HTTP**: cliente da API Anthropic via `RestClient` (consistente com Spring Boot 4 / Jackson 3.x do projeto), endpoint `POST /v1/messages`, header `anthropic-version`.
- **Dependências**: nenhuma nova obrigatória além do que o projeto já usa (`spring-boot-starter-web`, `jakarta.inject`); integração com a Anthropic é via `RestClient`, sem SDK adicional.
- **Depende de**: `hybrid-search-rerank` (porta de recuperação de contexto).
- **Fora desta fase**: UI/frontend, streaming da resposta (registrado como open question), fine-tuning, GraphRAG, avaliação automática de qualidade e persistência obrigatória de histórico.
