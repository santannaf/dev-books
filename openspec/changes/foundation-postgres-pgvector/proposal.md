## Why

O extraction-service guarda o estado dos jobs **em memória** (`ConcurrentHashMap`), atrás das portas `SaveExtractionJobProvider`/`FindExtractionJobProvider` — projetadas desde o início para serem trocadas por banco. O roadmap de RAG (ingestão de Markdown, chunking, embeddings, busca) precisa de persistência relacional **com vetores**: Postgres 16 + a extensão **pgvector**. Esta mudança constrói essa fundação de persistência e, como primeiro consumidor real, move o job store para o Postgres, sem tocar nos use cases. Nenhuma lógica de embedding entra agora — só a infraestrutura (extensão, datasource, migrations) que habilita as fases seguintes.

## What Changes

- Adicionar **PostgreSQL 16 + pgvector** ao projeto:
  - `docker-compose.yml` com a imagem oficial `pgvector/pgvector:pg16`, **healthcheck** (`pg_isready`), porta e credenciais por **variáveis de ambiente** (sem segredos reais — valores de desenvolvimento claramente identificados).
  - **datasource** Spring (`spring.datasource.*`) apontando para esse Postgres.
  - **migrations versionadas com Flyway**. **ATENÇÃO:** o Spring Boot 4 **não** autoconfigura o Flyway só por estar no classpath; é preciso registrar a dependência e habilitar/configurar a migração explicitamente.
- Criar a primeira migration que: habilita `CREATE EXTENSION IF NOT EXISTS vector`, cria a tabela `extraction_jobs` e deixa o **tipo `vector` disponível** para as próximas fases (sem nenhuma coluna/tabela de embedding com lógica agora — apenas garantir a extensão criada).
- **Substituir** o `InMemoryExtractionJobDataProvider` por um novo `dataproviders/repository/postgres/PostgresExtractionJobDataProvider` anotado com `@Repository`, implementando as **mesmas** portas `SaveExtractionJobProvider` e `FindExtractionJobProvider`. Os use cases (`RequestBookExtractionUseCase`, `GetExtractionResultUseCase`) **não mudam**.
- Usar **Spring Data JDBC** com chave primária **UUID gerada em Java** (padrão `Persistable<UUID>` + `@PersistenceCreator`), mantendo o `jobId` do serviço Python como coluna de negócio única.
- **Testes** de integração com Postgres real via **Testcontainers** (singleton container), cobrindo `save`/`find` do novo dataprovider e a aplicação das migrations. **H2 não suporta pgvector**, então testes que tocam o tipo `vector` exigem Testcontainers.

## Capabilities

### New Capabilities

- `persistence-foundation`: fundação de persistência relacional com vetores — Postgres 16 + extensão pgvector via docker-compose (healthcheck, env vars, sem segredos), datasource Spring, migrations versionadas com Flyway (configuração manual exigida pelo Spring Boot 4) e o tipo `vector` disponível no schema para fases futuras.
- `extraction-job-persistence`: o estado do extraction job passa a ser persistido no Postgres — `PostgresExtractionJobDataProvider` (`@Repository`, Spring Data JDBC, PK UUID via `Persistable<UUID>`) implementa as portas `SaveExtractionJobProvider`/`FindExtractionJobProvider` existentes sobre a tabela `extraction_jobs`, substituindo o armazenamento em memória sem alterar os use cases.

### Modified Capabilities

<!-- Nenhuma. As portas Save/Find e os use cases do extraction-service permanecem com os mesmos requisitos; apenas a implementação concreta do job store muda (de memória para Postgres). A capability extraction-orchestration já prevê esse swap ("Job store trocável"), então não há mudança de requisito de spec a registrar como MODIFIED. -->

## Impact

- **Novo serviço de infraestrutura**: `docker-compose.yml` com Postgres 16 + pgvector e healthcheck; variáveis de ambiente para porta, usuário, senha e database (dev only).
- **Build (`build.gradle`)**: novas dependências `org.springframework.boot:spring-boot-starter-data-jdbc`, `org.flywaydb:flyway-core` (+ `flyway-database-postgresql`), driver `org.postgresql:postgresql`; em teste `org.testcontainers:postgresql` e `org.testcontainers:junit-jupiter`.
- **Config Java** (`config/`): propriedades de datasource e configuração explícita do Flyway (Spring Boot 4 não autoconfigura).
- **`src/main/resources/db/migration/`**: migrations Flyway versionadas (extensão pgvector + tabela `extraction_jobs`).
- **`dataproviders/repository/postgres/`**: novo `PostgresExtractionJobDataProvider` (`@Repository`) + modelo de persistência Spring Data JDBC; **remoção** do `dataproviders/repository/memory/InMemoryExtractionJobDataProvider`.
- **Use cases e entrypoint**: inalterados — dependem só das portas em `providers/`.
- **Deploy**: o Postgres sobe junto da stack (mesmo host/volume da 4090); sem segredos no repositório. Habilita as próximas fases `ingestion-pipeline` (grava Documents) e `chunking-embeddings` (grava vetores).
