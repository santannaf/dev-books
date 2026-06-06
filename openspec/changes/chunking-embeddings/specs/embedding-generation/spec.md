## ADDED Requirements

### Requirement: Dedicated embedding model, not Anthropic

Os embeddings dos chunks SHALL ser gerados por um modelo de embedding dedicado, NÃO pela API da Anthropic/Claude (que não expõe embeddings). A API Java SHALL obter embeddings exclusivamente pela porta `EmbeddingProvider`, sem acoplar o domínio a um provedor concreto. A implementação recomendada SHALL ser um modelo local na GPU exposto pelo serviço Python; uma API externa de embeddings SHALL poder substituí-la trocando apenas a implementação da porta.

#### Scenario: Embeddings vêm da porta dedicada

- **WHEN** o `GenerateEmbeddingsUseCase` precisa do vetor de um chunk
- **THEN** ele solicita o embedding pela porta `EmbeddingProvider`, sem chamar a API da Anthropic

#### Scenario: Provedor é trocável sem mudar o domínio

- **WHEN** a implementação de embeddings muda do modelo local na GPU para uma API externa
- **THEN** apenas a implementação em `dataproviders/client/http/` muda, sem alterar os use cases nem a porta

### Requirement: Embedding endpoint on the Python service

O serviço Python SHALL expor `POST /embeddings` que recebe uma lista de textos e devolve, para cada texto, um vetor de embedding de dimensão fixa, na mesma ordem da entrada. O serviço SHALL carregar o modelo de embedding uma única vez na inicialização e serializar o uso da GPU para não exceder a VRAM.

#### Scenario: Textos viram vetores na mesma ordem

- **WHEN** chega `POST /embeddings` com uma lista de N textos
- **THEN** o serviço responde com N vetores de mesma dimensão, na mesma ordem dos textos de entrada

#### Scenario: Modelo carregado uma vez

- **WHEN** duas requisições de embedding chegam em sequência
- **THEN** o modelo de embedding não é recarregado na segunda requisição

#### Scenario: GPU serializada

- **WHEN** duas requisições de embedding chegam concorrentemente
- **THEN** o serviço processa uma de cada vez na GPU, sem rodar os dois lotes em paralelo

### Requirement: Configurable vector dimension consistency

A dimensão `N` do vetor de embedding SHALL ser um parâmetro de configuração e MUST ser consistente entre o que o serviço Python produz e o `vector(N)` armazenado no Postgres. Todos os vetores produzidos para os chunks SHALL ter exatamente `N` componentes.

#### Scenario: Dimensão coerente com o schema

- **WHEN** os embeddings são gerados com a dimensão configurada `N`
- **THEN** cada vetor tem exatamente `N` componentes, compatível com a coluna `vector(N)`

#### Scenario: Dimensão inesperada é rejeitada

- **WHEN** o serviço de embedding devolve um vetor com dimensão diferente de `N`
- **THEN** a geração falha com erro claro e o vetor inconsistente não é persistido

### Requirement: Batch embedding generation

O `GenerateEmbeddingsUseCase` (`@Named`) SHALL gerar embeddings dos chunks em lotes de tamanho configurável (`batchSize`) para amortizar a chamada à GPU, e SHALL persistir os vetores pelos providers de chunk. Gerar o embedding de um chunk SHALL ser idempotente: reexecutar sobrescreve o vetor do mesmo chunk sem criar duplicatas.

#### Scenario: Chunks processados em lote

- **WHEN** um documento tem mais chunks que o `batchSize` configurado
- **THEN** os chunks são enviados ao serviço de embedding em múltiplos lotes, e todos recebem seu vetor

#### Scenario: Regeração é idempotente

- **WHEN** a geração de embeddings de um documento é executada novamente
- **THEN** os vetores dos chunks são sobrescritos, sem criar chunks ou vetores duplicados

### Requirement: Embedding failure is isolated and recoverable

Falha do serviço de embedding (rede, GPU, modelo) SHALL ser tratada sem corromper o estado: chunks já persistidos permanecem, e os chunks sem vetor SHALL poder ser reprocessados em uma nova execução. A falha MUST ser sinalizada com contexto suficiente (documento e lote afetados) e NÃO MUST registrar conteúdo sensível desnecessário.

#### Scenario: Falha não corrompe chunks existentes

- **WHEN** o serviço de embedding falha no meio do processamento de um documento
- **THEN** os chunks já persistidos continuam válidos e os chunks sem vetor podem ser reprocessados depois

#### Scenario: Reprocessa apenas o que falta

- **WHEN** a geração é reexecutada após uma falha parcial
- **THEN** os chunks que ainda não têm vetor recebem embedding, sem duplicar os já processados
