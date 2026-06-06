## Context

O extraction-service (Proposal 01) já roda em Clean Architecture: use cases com `@Named`, integrações atrás de portas em `providers/`, e o job store implementado em memória (`InMemoryExtractionJobDataProvider`, `ConcurrentHashMap`) por trás das portas `SaveExtractionJobProvider`/`FindExtractionJobProvider`. A própria spec `extraction-orchestration` registra que esse armazenamento deve ser **trocável por Postgres** sem alterar use cases.

O roadmap de RAG exige persistência relacional **com suporte a vetores** (pgvector) para as próximas fases (ingestão de Markdown como Documents, chunking, embeddings, busca, rerank). Esta mudança é a **fundação**: sobe Postgres 16 + pgvector, configura datasource e migrations Flyway, e — como primeiro consumidor concreto — move o job store para o banco.

Restrições e fatos relevantes:

- Stack alvo: Java 25 / Spring Boot **4.0.6**, Gradle Groovy, package raiz `santannaf.dev.books`, deploy num único host com a 4090 (Java + Python + Postgres no mesmo host/volume).
- **Spring Boot 4 não autoconfigura o Flyway** apenas pela presença do jar no classpath como nas versões anteriores; a migração precisa ser registrada/habilitada explicitamente (dependência correta + propriedade/bean).
- **H2 não suporta pgvector**; portanto qualquer teste que toque o tipo `vector` (ou valide a extensão) precisa de Postgres real via Testcontainers.
- A entidade `ExtractionJob` (em `entities/`) é imutável e identificada pelo `id` (o `jobId` compartilhado com o serviço Python, uma `String`). `save(...)` é chamado mais de uma vez para o mesmo job (RUNNING → DONE/FAILED), ou seja, é um **upsert** lógico por job id.

## Goals / Non-Goals

**Goals:**

- Subir **Postgres 16 + pgvector** via docker-compose com healthcheck e configuração por variáveis de ambiente, sem segredos reais no repositório.
- Configurar **datasource** Spring e **Flyway** (manualmente, conforme exigência do Spring Boot 4) com migrations versionadas.
- Garantir a **extensão `vector` criada** pela migration e o **tipo `vector` disponível** no schema para fases futuras.
- Persistir o extraction job no Postgres via `PostgresExtractionJobDataProvider` (`@Repository`), implementando as portas existentes, **sem alterar** use cases nem entrypoint.
- Cobertura de teste de integração com **Testcontainers (singleton)**: aplicação das migrations + `save`/`find` do dataprovider.

**Non-Goals:**

- Embeddings, chunking, ingestão de Markdown, busca, rerank, chat — todos fora desta fase.
- Tabela/coluna de embedding com lógica real ou índice vetorial (HNSW/IVFFlat) populado. Só garantir a extensão e o tipo disponíveis.
- Migração de dados legados: não há dado em memória que precise sobreviver a restart (o `status.json` em disco continua sendo a fonte reconstruível, conforme Proposal 01).
- Pooling avançado, réplicas, tuning de Postgres, autenticação/criptografia de conexão para produção.

## Decisions

### D1 — Postgres 16 + pgvector via imagem oficial `pgvector/pgvector:pg16`

O docker-compose usa `pgvector/pgvector:pg16` (Postgres 16 com a extensão pgvector já compilada), com **healthcheck** `pg_isready -U $POSTGRES_USER`, volume nomeado para os dados e credenciais via env (`POSTGRES_USER`, `POSTGRES_PASSWORD`, `POSTGRES_DB`) com **valores de desenvolvimento** explícitos (ex.: `devbooks`/`devbooks`), nunca segredos reais.

**Por quê:** a imagem oficial evita instalar a extensão manualmente num Postgres puro; a tag fixa `pg16` dá reprodutibilidade. Healthcheck garante que a app/Testcontainers só conectem quando o banco está pronto.

**Alternativa rejeitada:** `postgres:16` puro + `CREATE EXTENSION` em initdb script — exigiria empacotar/compilar pgvector e mais passos de setup; a imagem oficial já resolve isso.

### D2 — Flyway com configuração manual (Spring Boot 4)

Adicionar `org.flywaydb:flyway-core` **e** `org.flywaydb:flyway-database-postgresql` (o suporte a Postgres saiu do core nas versões recentes do Flyway). No Spring Boot 4, **não** confiar na autoconfiguração silenciosa: registrar explicitamente — preferencialmente via propriedade `spring.flyway.enabled=true` apontando `spring.flyway.locations=classpath:db/migration`, e, se a autoconfiguração não disparar a migração na subida, expor um bean/`FlywayMigrationInitializer` ou chamar `flyway.migrate()` em um `@Configuration` dedicado em `config/`. Migrations versionadas em `src/main/resources/db/migration/` no padrão `V1__create_pgvector_extension_and_extraction_jobs.sql`.

**Por quê:** o roadmap precisa de schema versionado e reproduzível; o usuário sinalizou explicitamente que o Spring Boot 4 exige cuidado manual com Flyway. Tornar a habilitação explícita evita "migrations que não rodam" silenciosamente.

**Alternativa rejeitada:** Liquibase — Flyway com SQL puro é mais simples para este schema; manter uma só ferramenta. **Alternativa rejeitada:** `spring.sql.init` (`schema.sql`) — não é versionado nem idempotente entre ambientes; inadequado para evolução do schema do RAG.

### D3 — Spring Data JDBC (não JPA), PK UUID gerada em Java via `Persistable<UUID>`

Usar `spring-boot-starter-data-jdbc`. A linha de persistência do job (`ExtractionJobRecord`) terá **PK UUID gerada em Java** e implementará `org.springframework.data.domain.Persistable<UUID>`, com `isNew()` controlado por um flag transiente e `@PersistenceCreator` no construtor de reconstrução vindo do banco. O `jobId` do serviço Python vira uma **coluna única** (`job_id`), não a PK.

**Por quê:** Spring Data JDBC é leve, sem proxies/lazy-loading nem o peso do JPA, e casa com SQL versionado por Flyway. PK UUID gerada em Java é o padrão recomendado para que o `save` de uma entidade nova seja tratado como **INSERT** (e não UPDATE) sem `RETURNING`/sequence — Spring Data JDBC, ao ver um id já preenchido, assumiria UPDATE; `Persistable<UUID>` resolve isso. Manter `job_id` como coluna única (e não PK) permite que o `save` faça **upsert por job_id** (o mesmo job é salvo em RUNNING e depois em DONE/FAILED) sem acoplar a PK ao identificador externo do Python.

**Alternativa rejeitada:** usar o `jobId` (String) como PK direta — simplifica o mapeamento, mas: (a) `save` repetido para o mesmo job vira naturalmente UPDATE só se a linha já existir, exigindo lógica de "existe? update : insert" de qualquer modo; (b) acopla a PK do banco ao identificador do serviço externo. **Alternativa rejeitada:** JPA/Hibernate — overhead desnecessário para um agregado simples; o projeto não usa JPA hoje.

### D4 — Upsert por `job_id` dentro do dataprovider

O `PostgresExtractionJobDataProvider.save(ExtractionJob)` traduz a entidade de domínio em `ExtractionJobRecord` e persiste como **upsert por `job_id`**: busca o registro existente por `job_id`; se existir, atualiza os campos mutáveis (status, extractor_used, markdown_path, error, updated_at) reutilizando a mesma linha/PK; se não, insere um novo com UUID gerado. `find(jobId)` busca por `job_id` e remonta a entidade `ExtractionJob`.

**Por quê:** preserva exatamente o contrato das portas atuais — `save` é idempotente sobre o job id e reflete as transições de estado; `find` continua por job id (String). A tradução entidade↔record vive **só** no dataprovider (infra), conforme a skill.

**Alternativa rejeitada:** `INSERT ... ON CONFLICT (job_id) DO UPDATE` em SQL manual — viável, mas misturar SQL bruto com Spring Data JDBC aqui adiciona complexidade; a busca-e-decide é suficiente para o volume desta fase (um job por vez na GPU).

### D5 — Tipo `vector` disponível agora, sem lógica de embedding

A migration V1 executa `CREATE EXTENSION IF NOT EXISTS vector` para que o tipo `vector` exista no banco desde já. **Nenhuma** tabela/coluna de embedding com semântica é criada nesta fase (sem `chunks`, sem índice HNSW/IVFFlat populado). Opcionalmente, um comentário/placeholder na migration documenta que as colunas `vector(N)` chegam em `chunking-embeddings`.

**Por quê:** o escopo proíbe lógica de embedding agora, mas habilitar a extensão na fundação evita que cada fase futura precise mexer no setup do banco; a extensão é pré-requisito de qualquer coluna `vector`.

**Alternativa rejeitada:** criar já uma tabela `chunks(embedding vector(1536))` — anteciparia decisões de dimensão/índice que pertencem à fase de embeddings e poderiam ficar erradas; fora de escopo.

### D6 — Testcontainers singleton para integração; H2 não cobre vetor

Testes de integração usam um **container Postgres singleton** (`pgvector/pgvector:pg16`) inicializado uma vez por execução (padrão singleton: container `static`, `start()` manual, propriedades injetadas via `@DynamicPropertySource`), com as migrations Flyway aplicadas. Cobrem: (1) migrations sobem limpo e a extensão `vector` existe; (2) `save`/`find` do `PostgresExtractionJobDataProvider` (incluindo o upsert RUNNING→DONE). **H2 não é usado para nada que toque pgvector**, porque não implementa o tipo.

**Por quê:** só Postgres real valida a extensão e o tipo `vector`; o singleton evita subir um container por classe de teste (custo alto). Gate por variável de ambiente (ex.: `RUN_DB_TESTS`) pode pular esses testes onde não houver Docker, mantendo o build verde no usuário (que roda os testes).

**Alternativa rejeitada:** H2 em modo PostgreSQL — quebra no primeiro `vector`/`CREATE EXTENSION`; daria falsa cobertura.

## Risks / Trade-offs

- **Flyway não migra na subida (Spring Boot 4 não autoconfigura como antes)** → habilitar explicitamente (`spring.flyway.enabled=true` + `locations`) e, se necessário, um bean dedicado em `config/` que dispara `migrate()`; validar com um teste de integração que confirma a versão aplicada do schema.
- **Falta `flyway-database-postgresql`** → erro "Unsupported Database: PostgreSQL"/no migration; declarar a dependência junto do `flyway-core`.
- **`save` repetido tratado como INSERT duplicado** (violação de unique em `job_id`) → PK UUID via `Persistable<UUID>` + upsert por `job_id` (D3/D4); teste cobre a transição RUNNING→DONE reusando a mesma linha.
- **H2 não suporta pgvector** → nenhum teste de vetor/extensão roda em H2; integração obrigatoriamente via Testcontainers; documentar no design e nas tasks.
- **Segredo de banco vazado no repositório** → docker-compose e `application.properties` usam apenas credenciais de desenvolvimento explícitas e/ou placeholders de env (`${DB_PASSWORD:devbooks}`); nada de senha de produção versionada.
- **Ambiente sem Docker no momento do teste** → gate `RUN_DB_TESTS` pula os testes de integração com mensagem clara, sem falhar o build; a validação real ocorre onde houver Docker (host da 4090).
- **Acoplamento de schema entre fases** → a migration V1 cria só `extraction_jobs` + extensão; as próximas fases adicionam suas próprias migrations versionadas (V2, V3…), sem reescrever a V1.

## Migration Plan

Aditivo e reversível; troca a implementação do job store por trás de portas estáveis.

1. **Build**: adicionar ao `build.gradle` `spring-boot-starter-data-jdbc`, `flyway-core` + `flyway-database-postgresql`, `org.postgresql:postgresql`; em teste `testcontainers:postgresql` e `testcontainers:junit-jupiter`.
2. **Infra**: criar `docker-compose.yml` com `pgvector/pgvector:pg16`, healthcheck, volume e env (dev). Documentar `docker compose up -d` e variáveis.
3. **Config**: datasource em `application.properties` (via env), habilitar Flyway explicitamente; se preciso, `config/FlywayConfig`/`DatabaseConfig`.
4. **Migration V1**: `CREATE EXTENSION IF NOT EXISTS vector` + tabela `extraction_jobs` (PK UUID, `job_id` única, colunas de estado).
5. **Persistência (TDD primeiro)**: escrever o teste de integração do `PostgresExtractionJobDataProvider` (Testcontainers singleton) cobrindo `save`/`find` e o upsert; depois implementar `ExtractionJobRecord` (`Persistable<UUID>`, `@PersistenceCreator`), o repositório Spring Data JDBC interno e o `PostgresExtractionJobDataProvider` (`@Repository`).
6. **Swap**: remover `InMemoryExtractionJobDataProvider`; garantir que só uma implementação das portas exista no contexto. Use cases e controller permanecem intactos.
7. **Validação fim a fim** (usuário, no host com Docker/4090): subir o compose, rodar a app, disparar uma extração e confirmar que o job aparece em `extraction_jobs` e que `GET /books/extract/{jobId}` lê do Postgres.

**Rollback:** reverter o `build.gradle` e restaurar o `InMemoryExtractionJobDataProvider` (memória), remover o docker-compose/migrations e as propriedades de datasource. As portas e use cases não mudaram, então o rollback é local à camada de infraestrutura.

## Open Questions

- Estratégia exata de habilitação do Flyway no Spring Boot 4: basta `spring.flyway.enabled=true` + `locations`, ou será necessário um `FlywayMigrationInitializer`/bean explícito em `config/`? (Resolver na implementação, confirmando com um teste que checa a versão do schema.)
- Nomes finais das colunas de `extraction_jobs` (`book`, `pdf_path`, `status`, `extractor_used`, `markdown_path`, `error`, `created_at`, `updated_at`) — manter snake_case alinhado aos campos da entidade.
- Gate de testes de banco: padronizar em `RUN_DB_TESTS` (como em outros projetos do usuário) ou deixar sempre ligado assumindo Docker disponível no host de execução?
- Já incluir um placeholder de tabela `chunks`/coluna `vector` comentado na V1 como documentação, ou deixar 100% para a fase `chunking-embeddings`? (Inclinação: só a extensão agora.)
