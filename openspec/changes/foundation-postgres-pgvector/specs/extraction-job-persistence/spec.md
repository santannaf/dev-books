## ADDED Requirements

### Requirement: Extraction job persisted in Postgres

O estado do extraction job SHALL ser persistido na tabela `extraction_jobs` no Postgres por um `PostgresExtractionJobDataProvider` anotado com `@Repository`, que implementa as portas `SaveExtractionJobProvider` e `FindExtractionJobProvider` existentes. A implementação em memória do job store MUST ser removida.

#### Scenario: Job salvo é recuperável

- **WHEN** um job é salvo via `SaveExtractionJobProvider` e depois buscado via `FindExtractionJobProvider` pelo seu job id
- **THEN** o provider devolve um `ExtractionJob` com os mesmos `book`, `pdfPath` e `status` persistidos no Postgres

#### Scenario: Job inexistente retorna vazio

- **WHEN** `FindExtractionJobProvider.find` é chamado com um job id que não existe na tabela
- **THEN** o provider retorna `Optional.empty()`

#### Scenario: Sem job store em memória

- **WHEN** o contexto da aplicação é inicializado
- **THEN** a única implementação das portas de armazenamento do job é a baseada em Postgres, e não há mais `InMemoryExtractionJobDataProvider`

### Requirement: Save is an upsert by job id

`SaveExtractionJobProvider.save` SHALL ser idempotente sobre o job id: salvar o mesmo job mais de uma vez (transições `RUNNING` → `DONE`/`FAILED`) MUST atualizar a mesma linha em `extraction_jobs`, sem criar registros duplicados e refletindo os campos mais recentes (`status`, `extractorUsed`, `markdownPath`, `error`).

#### Scenario: Transição RUNNING para DONE atualiza a linha

- **WHEN** um job é salvo como `RUNNING` e depois salvo novamente como `DONE` com `extractorUsed` e `markdownPath`
- **THEN** existe uma única linha para aquele job id em `extraction_jobs`, com `status = DONE`, `extractorUsed` e `markdownPath` atualizados

#### Scenario: Sem duplicação por job id

- **WHEN** o mesmo job id é salvo múltiplas vezes
- **THEN** a tabela `extraction_jobs` mantém exatamente uma linha para esse job id

### Requirement: Spring Data JDBC with Java-generated UUID key

A persistência SHALL usar **Spring Data JDBC** com chave primária **UUID gerada em Java**, seguindo o padrão `Persistable<UUID>` (com `@PersistenceCreator` no construtor de reconstrução), de modo que um registro novo seja tratado como INSERT e um existente como UPDATE. O job id do serviço Python SHALL ser armazenado como coluna única (`job_id`), distinta da chave primária.

#### Scenario: Registro novo é inserido

- **WHEN** um job ainda não persistido é salvo
- **THEN** uma nova linha é inserida com uma PK UUID gerada em Java, e `job_id` recebe o identificador do serviço Python

#### Scenario: job_id é único e distinto da PK

- **WHEN** o schema de `extraction_jobs` é inspecionado
- **THEN** a chave primária é um UUID e existe uma restrição de unicidade sobre `job_id`, que é uma coluna separada da PK

### Requirement: Use cases unchanged by persistence swap

A troca do armazenamento em memória por Postgres MUST NOT alterar os use cases nem o entrypoint do extraction-service: eles SHALL continuar dependendo apenas das portas em `providers/`, sem conhecer Spring Data JDBC, Flyway ou o Postgres.

#### Scenario: Use cases dependem só das portas

- **WHEN** os use cases `RequestBookExtractionUseCase` e `GetExtractionResultUseCase` salvam ou buscam um job
- **THEN** eles invocam apenas `SaveExtractionJobProvider`/`FindExtractionJobProvider`, sem referência a classes de persistência concretas

#### Scenario: Comportamento de orquestração preservado

- **WHEN** uma extração é disparada e consultada após o swap para Postgres
- **THEN** o ciclo de vida do job (registrar `RUNNING`, atualizar para `DONE`/`FAILED`, ler o Markdown apenas quando `DONE`) permanece o mesmo de antes
