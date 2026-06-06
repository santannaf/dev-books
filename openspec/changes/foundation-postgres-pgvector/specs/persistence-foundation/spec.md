## ADDED Requirements

### Requirement: Postgres with pgvector via docker-compose

O projeto SHALL prover um PostgreSQL 16 com a extensão **pgvector** através de `docker-compose.yml`, usando a imagem oficial `pgvector/pgvector:pg16`, com **healthcheck** e configuração por variáveis de ambiente. Credenciais reais MUST NOT ser versionadas; apenas valores de desenvolvimento explícitos ou placeholders de env.

#### Scenario: Banco sobe pronto com pgvector

- **WHEN** `docker compose up -d` é executado
- **THEN** um Postgres 16 baseado em `pgvector/pgvector:pg16` fica disponível na porta configurada, com a extensão pgvector instalável

#### Scenario: Healthcheck sinaliza prontidão

- **WHEN** o container do Postgres está iniciando
- **THEN** o healthcheck (`pg_isready`) só reporta o serviço como saudável quando o banco aceita conexões

#### Scenario: Sem segredos versionados

- **WHEN** o `docker-compose.yml` define usuário, senha e database
- **THEN** os valores são de desenvolvimento explícitos ou vêm de variáveis de ambiente, sem senha de produção no repositório

### Requirement: Spring datasource configured for Postgres

A aplicação SHALL configurar um datasource Spring apontando para o Postgres provido pelo docker-compose, com host, porta, database, usuário e senha externalizáveis por variáveis de ambiente.

#### Scenario: Aplicação conecta no Postgres

- **WHEN** a aplicação sobe com o Postgres disponível
- **THEN** ela estabelece conexão com o datasource configurado, sem credenciais reais embutidas no código

#### Scenario: Configuração por ambiente

- **WHEN** as variáveis de ambiente de conexão (host/porta/usuário/senha/database) são definidas
- **THEN** o datasource usa esses valores em vez de qualquer default versionado

### Requirement: Versioned migrations with Flyway

O schema SHALL ser gerenciado por **migrations versionadas com Flyway**, em `classpath:db/migration`. Como o Spring Boot 4 não autoconfigura o Flyway apenas pela presença no classpath, a migração MUST ser habilitada explicitamente, e as migrations MUST rodar na inicialização da aplicação.

#### Scenario: Migrations aplicadas na subida

- **WHEN** a aplicação inicia conectada a um banco vazio
- **THEN** o Flyway aplica as migrations versionadas e registra a versão do schema

#### Scenario: Flyway habilitado explicitamente

- **WHEN** o Flyway está no classpath no Spring Boot 4
- **THEN** a migração é habilitada por configuração explícita (propriedade e/ou bean), não dependendo de autoconfiguração silenciosa

#### Scenario: Idempotência entre execuções

- **WHEN** a aplicação reinicia sobre um banco já migrado
- **THEN** o Flyway não reaplica migrations já executadas e a aplicação sobe normalmente

### Requirement: pgvector extension and vector type available

A primeira migration SHALL executar `CREATE EXTENSION IF NOT EXISTS vector`, deixando o tipo `vector` disponível no schema para as fases futuras de embeddings. Nenhuma coluna ou tabela de embedding com lógica de negócio SHALL ser criada nesta fase.

#### Scenario: Extensão criada pela migration

- **WHEN** as migrations são aplicadas em um banco limpo
- **THEN** a extensão pgvector está instalada e o tipo `vector` pode ser usado em definições futuras

#### Scenario: Sem lógica de embedding nesta fase

- **WHEN** o schema desta fase é inspecionado
- **THEN** não existe tabela ou coluna de embedding populada com lógica; apenas a extensão `vector` foi habilitada

### Requirement: Vector-touching tests require Testcontainers

Como o H2 não suporta pgvector, qualquer teste que toque o tipo `vector` ou a extensão SHALL usar Postgres real via **Testcontainers**, com um container singleton reutilizado na execução. H2 MUST NOT ser usado para validar comportamento de pgvector.

#### Scenario: Integração roda contra Postgres real

- **WHEN** os testes de integração que dependem de pgvector executam
- **THEN** eles rodam contra um container Postgres (`pgvector/pgvector:pg16`) iniciado via Testcontainers, com as migrations aplicadas

#### Scenario: Container reutilizado

- **WHEN** várias classes de teste de integração rodam na mesma execução
- **THEN** elas compartilham o mesmo container Postgres singleton, sem subir um container por classe
