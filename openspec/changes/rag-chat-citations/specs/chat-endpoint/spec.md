## ADDED Requirements

### Requirement: Chat endpoint

A API Java SHALL expor `POST /chat` recebendo um corpo `{ question, conversationId? }`, delegar ao use case `AnswerQuestionUseCase` e responder `200` com o texto da resposta e a lista de citações. O endpoint MUST NOT conter regra de negócio de RAG; ele apenas converte o request, chama o use case e converte a resposta.

#### Scenario: Pergunta respondida com citações

- **WHEN** chega `POST /chat` com uma `question` válida e há contexto suficiente
- **THEN** a API responde `200` com o texto da resposta e a lista de citações (cada uma com `book`, `page` e `score`)

#### Scenario: conversationId opcional propagado

- **WHEN** o corpo inclui um `conversationId`
- **THEN** a API aceita o campo e o propaga ao use case sem exigir histórico persistido

#### Scenario: Controller delega ao use case

- **WHEN** o endpoint processa uma requisição
- **THEN** ele chama `AnswerQuestionUseCase` e não executa busca, montagem de prompt ou chamada à API Anthropic diretamente

### Requirement: Reject invalid question

O endpoint MUST validar o corpo recebido e, quando `question` estiver ausente ou em branco, responder `400` sem chamar o provedor de geração.

#### Scenario: Pergunta ausente

- **WHEN** o corpo de `POST /chat` não traz `question`
- **THEN** a API responde `400` e nenhuma chamada à API Anthropic é feita

#### Scenario: Pergunta em branco

- **WHEN** `question` é uma string vazia ou só com espaços
- **THEN** a API responde `400`

### Requirement: Handle insufficient context response

Quando o use case sinalizar falta de contexto suficiente, o endpoint SHALL responder `200` com uma resposta honesta de que não sabe e com a lista de citações vazia, sem expor erro interno.

#### Scenario: Resposta honesta de "não sei"

- **WHEN** o use case indica que não há contexto suficiente para a pergunta
- **THEN** a API responde `200` com a mensagem de que não há informação suficiente e sem citações

### Requirement: Handle external provider failure

Quando a chamada à API da Anthropic falhar (timeout, erro de transporte, status de erro do provedor), o endpoint MUST responder com um status coerente de erro de dependência externa (ex.: `502` ou `503`), com mensagem objetiva, sem vazar stack trace nem a chave de API.

#### Scenario: Falha da API Anthropic

- **WHEN** o provedor de geração lança `ChatCompletionException` por falha da API externa
- **THEN** a API responde com status de erro de dependência externa e mensagem objetiva, sem stack trace nem a chave de API no corpo

#### Scenario: Timeout do provedor

- **WHEN** a chamada à API Anthropic excede o timeout configurado
- **THEN** a API responde com status de erro de dependência externa, sem travar a requisição indefinidamente
