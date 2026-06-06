## ADDED Requirements

### Requirement: Trigger extraction endpoint

A API Java SHALL expor `POST /books/extract` recebendo o caminho de um PDF, disparar a extração no serviço Python, registrar um job local e responder `202` com um `jobId`, sem aguardar a conclusão.

#### Scenario: Disparo registra job e retorna

- **WHEN** chega `POST /books/extract` com um `pdfPath`
- **THEN** a API dispara a extração no serviço Python, registra o job e responde `202` com `jobId`

#### Scenario: Caminho ausente ou inválido

- **WHEN** o corpo não traz `pdfPath` ou ele é inválido
- **THEN** a API responde `400` sem registrar job

### Requirement: Query extraction result endpoint

A API Java SHALL expor `GET /books/extract/{jobId}` que devolve o estado do job (`RUNNING`/`DONE`/`FAILED`); quando `DONE`, MUST incluir o `extractorUsed` e o caminho do `document.md`.

#### Scenario: Resultado pronto

- **WHEN** o serviço Python concluiu (`status.json` = `DONE`) e o cliente consulta `GET /books/extract/{jobId}`
- **THEN** a API responde `200` com `status: "DONE"`, `extractorUsed` e o caminho do Markdown

#### Scenario: Ainda processando

- **WHEN** o job ainda está em andamento
- **THEN** a API responde `200` com `status: "RUNNING"` e sem caminho de Markdown

### Requirement: Read Markdown only when DONE

A API Java MUST ler `document.md` somente quando o `status.json` correspondente indicar `DONE`; nunca antes.

#### Scenario: Não lê antes de concluir

- **WHEN** o status ainda é `RUNNING`
- **THEN** a API não tenta ler `document.md`

#### Scenario: Markdown ausente apesar de DONE

- **WHEN** `status.json` diz `DONE` mas `document.md` não existe
- **THEN** a API sinaliza erro de leitura (não retorna sucesso vazio)

### Requirement: Clean Architecture and swappable job store

A orquestração SHALL ser organizada conforme `clean-project-structure`: a regra de orquestração vive em use cases anotados com `@Named`, as integrações (HTTP com o serviço Python, leitura do diretório, armazenamento do job) ficam atrás de portas em `providers/` implementadas em `dataproviders/`. O armazenamento do job SHALL ter implementação em memória nesta fase, sem que use cases conheçam o mecanismo concreto.

#### Scenario: Use case não conhece infraestrutura

- **WHEN** um use case dispara ou consulta uma extração
- **THEN** ele depende apenas de portas em `providers/`, não de `RestClient`, sistema de arquivos ou do mapa em memória

#### Scenario: Job store trocável

- **WHEN** a fase seguinte substituir o armazenamento em memória por Postgres
- **THEN** apenas a implementação em `dataproviders/` muda, sem alterar os use cases
