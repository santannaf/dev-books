## ADDED Requirements

### Requirement: Chunk table linked to document

O sistema SHALL persistir os chunks numa tabela `chunk` ligada ao `Document` por `document_id` (chave estrangeira para `document`), com `ordinal`, `heading` (nulo se ausente), `content`, `page_from` e `page_to` (nuláveis), `token_count` e `embedding vector(N)`. A exclusão de um `Document` SHALL remover seus chunks em cascata (`ON DELETE CASCADE`).

#### Scenario: Chunk persiste com seus metadados

- **WHEN** um chunk de um documento é salvo
- **THEN** existe uma linha em `chunk` com o `document_id` correto, `ordinal`, `content`, `token_count` e, quando disponíveis, `heading`, `page_from` e `page_to`

#### Scenario: Exclusão do documento remove os chunks

- **WHEN** um `Document` é excluído
- **THEN** todos os chunks com aquele `document_id` são removidos em cascata

### Requirement: Vector column with configured dimension

A coluna `embedding` SHALL ser do tipo `vector(N)` do pgvector, com `N` igual à dimensão configurada de embedding. O vetor de um chunk MUST ser gravado e lido preservando todos os `N` componentes, e a extensão `pgvector` SHALL estar habilitada (provida pela fundação).

#### Scenario: Vetor é persistido e recuperado intacto

- **WHEN** um chunk com um vetor de dimensão `N` é salvo e depois lido
- **THEN** o vetor recuperado tem os mesmos `N` componentes, sem perda

#### Scenario: Dimensão incompatível é rejeitada pelo banco

- **WHEN** se tenta gravar um vetor com dimensão diferente de `N`
- **THEN** a operação falha por incompatibilidade com a coluna `vector(N)`

### Requirement: ANN index for similarity search

A tabela `chunk` SHALL ter um índice ANN sobre a coluna `embedding` para suportar busca por similaridade nas fases seguintes, usando **HNSW** como índice preferido. A migração SHALL documentar **IVFFlat** como alternativa e a função de distância adotada (ex.: cosine) coerente com o modelo de embedding.

#### Scenario: Índice ANN existe sobre o vetor

- **WHEN** a migração da tabela `chunk` é aplicada
- **THEN** existe um índice HNSW sobre a coluna `embedding` apto a acelerar busca por similaridade

#### Scenario: Alternativa de índice documentada

- **WHEN** a migração é revisada
- **THEN** ela registra IVFFlat como alternativa ao HNSW e a função de distância usada pelo índice

### Requirement: Read chunks by document

O sistema SHALL ler os chunks de um documento pela porta `FindChunksByDocumentProvider`, retornando-os ordenados por `ordinal`. A persistência SHALL ficar atrás de portas (`SaveChunkProvider`, `FindChunksByDocumentProvider`) implementadas em `dataproviders/repository/` (`@Repository`), sem que os use cases conheçam JDBC ou SQL.

#### Scenario: Chunks retornam em ordem

- **WHEN** os chunks de um documento são lidos por `FindChunksByDocumentProvider`
- **THEN** eles voltam ordenados por `ordinal` crescente

#### Scenario: Use case não conhece a persistência

- **WHEN** um use case salva ou lê chunks
- **THEN** ele depende apenas das portas em `providers/`, sem referenciar JDBC, SQL ou pgvector diretamente

### Requirement: Re-chunking replaces a document's chunks

Reexecutar o chunking de um documento SHALL substituir os chunks daquele `document_id` (remover os anteriores e inserir os novos), de modo que não restem chunks órfãos nem duplicados de uma execução anterior.

#### Scenario: Re-chunk substitui o conjunto anterior

- **WHEN** o chunking de um documento já chunkado é executado novamente
- **THEN** os chunks antigos daquele `document_id` são removidos e apenas o novo conjunto permanece, sem duplicatas
