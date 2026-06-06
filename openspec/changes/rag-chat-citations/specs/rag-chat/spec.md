## ADDED Requirements

### Requirement: Retrieve context before answering

O fluxo de chat SHALL recuperar o contexto da pergunta através da porta `RetrieveContextProvider` (que reaproveita a busca híbrida da fase `hybrid-search-rerank`) antes de gerar qualquer resposta. Cada trecho recuperado MUST trazer o texto do chunk, o livro de origem (`book`), a página (`page`) e o score de relevância.

#### Scenario: Recuperação precede a geração

- **WHEN** o use case recebe uma pergunta
- **THEN** ele chama `RetrieveContextProvider` para obter os chunks relevantes antes de chamar o provedor de geração

#### Scenario: Trechos carregam origem e score

- **WHEN** a busca devolve trechos relevantes
- **THEN** cada trecho recebido pelo use case contém `book`, `page` e `score` além do texto

### Requirement: Build prompt with numbered context

O use case SHALL montar o prompt de geração inserindo cada trecho recuperado com um **marcador numérico estável** (`[1]`, `[2]`, …) acompanhado de seu `book` e `page`, e SHALL instruir o modelo a responder apoiado **somente** nesses trechos, citando os marcadores usados.

#### Scenario: Trechos numerados no prompt

- **WHEN** o use case monta o prompt a partir de N trechos recuperados
- **THEN** o prompt contém N marcadores numerados (`[1]`..`[N]`), cada um associado ao `book` e `page` do trecho correspondente

#### Scenario: Instrução de citação presente

- **WHEN** o prompt é montado
- **THEN** ele instrui o modelo a usar apenas o conteúdo dos trechos e a citar os marcadores das fontes utilizadas

### Requirement: Generate answer via Anthropic Claude

O fluxo SHALL gerar a resposta chamando a porta `ChatCompletionProvider`, cuja implementação consome a API da Anthropic (Claude). O modelo, o limite de tokens e a versão da API SHALL ser configuráveis; a chave de acesso MUST vir da variável de ambiente `ANTHROPIC_API_KEY` e nunca estar no código ou no repositório.

#### Scenario: Resposta gerada a partir do contexto

- **WHEN** há contexto suficiente e o provedor de geração responde com sucesso
- **THEN** o use case devolve a resposta textual do modelo junto com as citações das fontes

#### Scenario: Chave fora do código

- **WHEN** o cliente da API Anthropic é configurado
- **THEN** a chave de acesso é lida de `ANTHROPIC_API_KEY` e não está presente em código-fonte, configuração versionada ou logs

### Requirement: No-context guardrail

Quando a recuperação não devolver contexto suficiente (nenhum trecho relevante acima do limiar mínimo), o fluxo MUST responder honestamente que não sabe, sem chamar o modelo e sem inventar conteúdo.

#### Scenario: Sem trechos relevantes

- **WHEN** a busca não devolve nenhum trecho relevante para a pergunta
- **THEN** o use case responde que não há informação suficiente nos livros para responder e não chama o provedor de geração

#### Scenario: Resposta honesta sem citações falsas

- **WHEN** o fluxo responde por falta de contexto
- **THEN** a resposta não contém citações, pois nenhum trecho a sustentou

### Requirement: Use case depends only on ports

A regra de orquestração SHALL viver em `AnswerQuestionUseCase` anotado com `@Named`, dependendo apenas de portas em `providers/` (`RetrieveContextProvider`, `ChatCompletionProvider` e, opcionalmente, `ConversationStoreProvider`). O use case MUST NOT conhecer `RestClient`, o formato do corpo da API Anthropic, SQL ou qualquer detalhe de infraestrutura.

#### Scenario: Use case não conhece infraestrutura

- **WHEN** o use case orquestra a resposta a uma pergunta
- **THEN** ele interage somente com portas em `providers/`, não com `RestClient`, sistema de arquivos ou banco diretamente

#### Scenario: Geração trocável sem tocar o use case

- **WHEN** a implementação do provedor de geração é substituída
- **THEN** apenas a classe em `dataproviders/` muda, sem alterar `AnswerQuestionUseCase`
