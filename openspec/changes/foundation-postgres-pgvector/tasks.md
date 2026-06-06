## 1. Dependências e build

- [ ] 1.1 Adicionar ao `build.gradle`: `spring-boot-starter-data-jdbc`, `org.flywaydb:flyway-core`, `org.flywaydb:flyway-database-postgresql` e o driver `org.postgresql:postgresql`
- [ ] 1.2 Adicionar dependências de teste: `org.testcontainers:postgresql` e `org.testcontainers:junit-jupiter` (testImplementation)

## 2. Infraestrutura — docker-compose

- [ ] 2.1 Criar `docker-compose.yml` com a imagem `pgvector/pgvector:pg16`, porta, volume nomeado e credenciais por variáveis de ambiente (valores de desenvolvimento explícitos, sem segredos reais)
- [ ] 2.2 Adicionar healthcheck `pg_isready -U $POSTGRES_USER` ao serviço Postgres
- [ ] 2.3 Documentar no README como subir/parar o banco (`docker compose up -d` / `down`) e as variáveis de ambiente de conexão

## 3. Datasource e Flyway (Spring Boot 4)

- [ ] 3.1 Configurar o datasource em `application.properties` com host/porta/usuário/senha/database externalizados por variáveis de ambiente (com defaults de desenvolvimento)
- [ ] 3.2 Habilitar o Flyway explicitamente (`spring.flyway.enabled=true`, `spring.flyway.locations=classpath:db/migration`); se a autoconfiguração do Spring Boot 4 não disparar a migração, adicionar um `config/DatabaseConfig`/`FlywayConfig` que garante `migrate()` na subida
- [ ] 3.3 Criar a migration `src/main/resources/db/migration/V1__create_pgvector_extension_and_extraction_jobs.sql`: `CREATE EXTENSION IF NOT EXISTS vector` e a tabela `extraction_jobs` (PK UUID, `job_id` única, `book`, `pdf_path`, `status`, `extractor_used`, `markdown_path`, `error`, `created_at`, `updated_at`)

## 4. Teste de integração da fundação (Testcontainers, TDD)

- [ ] 4.1 Criar o suporte de Testcontainers singleton (`pgvector/pgvector:pg16`): container `static`, `start()` manual e `@DynamicPropertySource` injetando as propriedades de datasource
- [ ] 4.2 Escrever teste de integração que sobe a aplicação contra o container, confirma que as migrations foram aplicadas e que a extensão `vector` existe no banco

## 5. Persistência do extraction job no Postgres (TDD)

- [ ] 5.1 Escrever teste de integração do `PostgresExtractionJobDataProvider` (Testcontainers singleton): `save` + `find` recuperam o mesmo job; `find` de id inexistente retorna `Optional.empty()`; salvar `RUNNING` e depois `DONE` mantém uma única linha com os campos atualizados (upsert por `job_id`)
- [ ] 5.2 Implementar o modelo de persistência `ExtractionJobRecord` (Spring Data JDBC) com PK UUID gerada em Java, `Persistable<UUID>` (flag de novo) e `@PersistenceCreator` no construtor de reconstrução; `job_id` como coluna única
- [ ] 5.3 Implementar o repositório interno Spring Data JDBC e o `dataproviders/repository/postgres/PostgresExtractionJobDataProvider` (`@Repository`) implementando `SaveExtractionJobProvider`/`FindExtractionJobProvider`, com tradução `ExtractionJob` ↔ `ExtractionJobRecord` e upsert por `job_id`
- [ ] 5.4 Garantir que os testes existentes dos use cases (`RequestBookExtractionUseCaseTest`, `GetExtractionResultUseCaseTest`) continuam passando sem alteração (dependem apenas das portas)

## 6. Swap e remoção do job store em memória

- [ ] 6.1 Remover `dataproviders/repository/memory/InMemoryExtractionJobDataProvider` e garantir que apenas a implementação Postgres das portas existe no contexto da aplicação
- [ ] 6.2 Rodar a suíte de testes e confirmar que use cases e entrypoint permanecem inalterados e verdes

## 7. Validação fim a fim

- [ ] 7.1 (Usuário, em host com Docker/4090) `docker compose up -d`, subir a aplicação e confirmar que as migrations aplicaram e a app conecta no Postgres
- [ ] 7.2 (Usuário) Disparar `POST /books/extract`, fazer polling em `GET /books/extract/{jobId}` e confirmar que o job é persistido/atualizado na tabela `extraction_jobs` (RUNNING → DONE)
