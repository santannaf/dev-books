## ADDED Requirements

### Requirement: Deterministic structure-aware chunking

A estratégia de chunking SHALL ser determinística: o mesmo Markdown e as mesmas `ChunkingOptions` MUST produzir exatamente os mesmos chunks, na mesma ordem. A quebra SHALL ser consciente de estrutura, segmentando por headings Markdown (`#`..`######`) e mantendo o heading corrente como contexto (`heading`) de cada chunk derivado da seção.

#### Scenario: Mesma entrada produz os mesmos chunks

- **WHEN** o mesmo Markdown é dividido duas vezes com as mesmas `ChunkingOptions`
- **THEN** a lista de chunks resultante é idêntica em quantidade, ordem, conteúdo e `heading`

#### Scenario: Heading vira contexto da seção

- **WHEN** uma seção começa com um heading Markdown (ex.: `## Generics`)
- **THEN** os chunks gerados a partir dessa seção carregam esse heading no campo `heading`

### Requirement: Fenced code blocks kept intact

Blocos de código cercados por ` ``` ` SHALL ser tratados como unidades indivisíveis: um bloco de código MUST NOT ser dividido entre dois chunks, mesmo que exceda o limite de tokens configurado. Quando um bloco de código sozinho ultrapassa `maxTokens`, o chunk correspondente SHALL conter o bloco inteiro e seu `token_count` SHALL refletir o tamanho real.

#### Scenario: Bloco de código não é cortado

- **WHEN** o Markdown contém um bloco cercado em ` ``` ` que caberia em mais de um chunk pelo limite de tokens
- **THEN** o bloco de código inteiro permanece em um único chunk, sem corte no meio

#### Scenario: Bloco maior que o limite é mantido

- **WHEN** um único bloco de código excede `maxTokens`
- **THEN** o chunk contém o bloco completo e `token_count` reporta o tamanho real, ainda que acima de `maxTokens`

### Requirement: Token limit with configurable overlap

Dentro de uma seção, o chunker SHALL agrupar conteúdo (parágrafos e blocos) até atingir o limite `maxTokens` definido em `ChunkingOptions`, e SHALL aplicar um overlap de `overlapTokens` entre chunks consecutivos para preservar contexto. `maxTokens` e `overlapTokens` SHALL ser configuráveis, com `overlapTokens` menor que `maxTokens`. A contagem de tokens SHALL vir de um `TokenCounter` desacoplado de qualquer tokenizer específico de modelo.

#### Scenario: Respeita o limite de tokens

- **WHEN** uma seção de texto corrido excede `maxTokens`
- **THEN** ela é dividida em múltiplos chunks, cada um com `token_count` dentro de `maxTokens` (exceto blocos de código indivisíveis)

#### Scenario: Aplica overlap entre chunks consecutivos

- **WHEN** dois chunks consecutivos derivam da mesma seção contínua e `overlapTokens` é maior que zero
- **THEN** o início do chunk seguinte repete aproximadamente `overlapTokens` tokens do final do chunk anterior

#### Scenario: Overlap inválido é rejeitado

- **WHEN** `ChunkingOptions` é criado com `overlapTokens` maior ou igual a `maxTokens`
- **THEN** a criação falha com erro de validação e nenhum chunking é executado

### Requirement: Source page preserved per chunk

Cada chunk SHALL preservar a página de origem em `page_from` e `page_to`, derivada de marcadores de página presentes no Markdown (ex.: `<!-- page: N -->`). Quando o Markdown não contiver marcadores de página, `page_from` e `page_to` SHALL ser nulos e o chunk ainda SHALL ser válido. Quando um chunk abranger conteúdo de mais de uma página, `page_from` SHALL ser a primeira e `page_to` a última.

#### Scenario: Página única capturada

- **WHEN** o conteúdo de um chunk está inteiramente sob o marcador da página 42
- **THEN** o chunk tem `page_from = 42` e `page_to = 42`

#### Scenario: Chunk abrange múltiplas páginas

- **WHEN** um chunk contém conteúdo que cruza dos marcadores da página 42 para a 43
- **THEN** o chunk tem `page_from = 42` e `page_to = 43`

#### Scenario: Markdown sem marcadores de página

- **WHEN** o Markdown não contém nenhum marcador de página
- **THEN** os chunks têm `page_from` e `page_to` nulos e permanecem válidos

### Requirement: Stable chunk ordering

O chunker SHALL atribuir a cada chunk de um documento um `ordinal` sequencial iniciando em zero, na ordem de leitura do Markdown, sem lacunas. O `ordinal` SHALL refletir a posição do chunk no documento de origem.

#### Scenario: Ordinais sequenciais sem lacunas

- **WHEN** um documento é dividido em N chunks
- **THEN** os `ordinal` vão de `0` a `N-1`, em ordem de leitura, sem repetição nem lacuna

### Requirement: Pure domain chunking without infrastructure

A estratégia de chunking SHALL ser um serviço de domínio puro: recebe o Markdown e `ChunkingOptions` e devolve a lista de chunks, sem acessar banco de dados, sistema de arquivos, rede ou GPU. O `ChunkDocumentUseCase` (`@Named`) SHALL carregar o `Document` por uma porta, invocar o chunker e persistir os chunks por uma porta, sem que o use case conheça detalhes de infraestrutura.

#### Scenario: Chunking testável sem infraestrutura

- **WHEN** o chunker é exercitado com um Markdown de exemplo em um teste de unidade
- **THEN** ele produz os chunks sem nenhuma dependência de banco, arquivo, rede ou GPU

#### Scenario: Use case depende apenas de portas

- **WHEN** o `ChunkDocumentUseCase` divide um documento
- **THEN** ele usa apenas portas em `providers/` para carregar o `Document` e salvar os chunks, sem conhecer a persistência concreta
