## 1. Base — entities, exceptions e configuração

- [ ] 1.1 Criar `entities/RetrievedChunk` (texto, `book`, `page`, `score`) e `entities/Citation` (`book`, `page`, `score`, marcador)
- [ ] 1.2 Criar `entities/ChatAnswer` (texto da resposta, lista de `Citation`, flag de contexto insuficiente)
- [ ] 1.3 Criar `exceptions/ChatCompletionException` e `exceptions/InsufficientContextException` (estendendo a `BusinessException` existente)
- [ ] 1.4 Criar `config/AnthropicProperties` (base URL, `model`, `maxTokens`, `anthropic-version`, timeouts) e registrar o `RestClient` do chat no `HttpClientConfig` existente; chave lida de `ANTHROPIC_API_KEY`

## 2. Portas (providers)

- [ ] 2.1 Definir `providers/RetrieveContextProvider` (recebe a pergunta, devolve `List<RetrievedChunk>` da busca híbrida)
- [ ] 2.2 Definir `providers/ChatCompletionProvider` (recebe prompt/sistema + parâmetros, devolve o texto gerado)
- [ ] 2.3 Definir `providers/ConversationStoreProvider` (opcional, para histórico futuro) com contrato mínimo de leitura/escrita por `conversationId`

## 3. Use case — montagem de prompt e citações (TDD)

- [ ] 3.1 Escrever teste de montagem de prompt: N trechos geram N marcadores numerados com `book`/`page` e instrução de citar somente as fontes (TDD)
- [ ] 3.2 Escrever teste de mapeamento de citações: marcadores `[1]`,`[3]` citados → citações dos chunks 1 e 3 com `book`/`page`/`score`; marcador fora do intervalo é descartado; sem marcadores → lista vazia (TDD)
- [ ] 3.3 Escrever teste do guardrail sem-contexto: busca vazia → resposta "não sei", sem chamar `ChatCompletionProvider` e sem citações (TDD)
- [ ] 3.4 Implementar `usecases/AnswerQuestionUseCase` (`@Named`) usando apenas as portas; depende de 3.1–3.3 verdes

## 4. Dataprovider — cliente Anthropic (TDD)

- [ ] 4.1 Escrever teste de `AnthropicChatCompletionDataProvider` contra servidor HTTP stub: `POST /v1/messages` com header `anthropic-version` e `x-api-key`, resposta de sucesso parseada para texto (TDD)
- [ ] 4.2 Escrever teste de falhas do cliente: status de erro do provedor e timeout → `ChatCompletionException` (sem vazar a chave) (TDD)
- [ ] 4.3 Implementar `dataproviders/client/http/AnthropicChatCompletionDataProvider` (`@Service`, `RestClient`) implementando `ChatCompletionProvider`; depende de 4.1–4.2 verdes
- [ ] 4.4 Implementar o adapter de `RetrieveContextProvider` que delega à busca híbrida da fase `hybrid-search-rerank`, mapeando o resultado para `RetrievedChunk`

## 5. Entrypoint — endpoint de chat (TDD)

- [ ] 5.1 Escrever teste de `ChatController` (MockMvc): `POST /chat` com `question` válida → `200` com texto + citações; `conversationId` opcional aceito (TDD)
- [ ] 5.2 Escrever teste de validação: `question` ausente ou em branco → `400`, sem chamar o provedor (TDD)
- [ ] 5.3 Escrever teste de erros: contexto insuficiente → `200` "não sei" sem citações; `ChatCompletionException` → status de dependência externa sem stack trace (TDD)
- [ ] 5.4 Implementar `entrypoint/controller/api/ChatController` (request/response records, delega ao use case) e o tratamento de exceções para os status coerentes; depende de 5.1–5.3 verdes

## 6. Documentação e validação

- [ ] 6.1 Documentar a variável de ambiente `ANTHROPIC_API_KEY` e as propriedades de `AnthropicProperties` (modelo, timeouts) no README
- [ ] 6.2 Adicionar exemplo de `curl` para `POST /chat` (`{ question, conversationId? }`) e exemplo de resposta com citações no README
- [ ] 6.3 (Usuário) rodar a suíte de testes e validar o endpoint fim a fim com `ANTHROPIC_API_KEY` real, conferindo resposta + citações e o comportamento de guardrail sem-contexto
