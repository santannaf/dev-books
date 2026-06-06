## ADDED Requirements

### Requirement: Shared directory layout

O serviço Python e a API Java SHALL trocar resultados via diretório compartilhado, com o layout `shared/markdown/{book}/` contendo `document.md`, `report.json` e `status.json`, onde `{book}` é o nome do PDF sem extensão.

#### Scenario: Artefatos por livro

- **WHEN** um job para `Effective_Java.pdf` conclui
- **THEN** existem `shared/markdown/Effective_Java/document.md`, `report.json` e `status.json`

#### Scenario: Isolamento entre livros

- **WHEN** dois livros diferentes são extraídos
- **THEN** cada um tem sua própria pasta sob `shared/markdown/`, sem sobrescrever o outro

### Requirement: Completion signaled by status.json

`status.json` SHALL conter `jobId`, `book`, `status` (`RUNNING`/`DONE`/`FAILED`), `extractorUsed` e, em falha, `error`. O serviço MUST escrever `document.md` antes de marcar `status: "DONE"`, e a gravação de `status.json` MUST ser atômica (arquivo temporário + rename).

#### Scenario: status.json é o sinal de pronto

- **WHEN** `status.json` indica `DONE`
- **THEN** `document.md` já está completo e legível no mesmo diretório

#### Scenario: Falha registrada

- **WHEN** o job falha
- **THEN** `status.json` tem `status: "FAILED"` e um campo `error` descritivo, e não há `document.md` parcial sinalizado como pronto

### Requirement: Standardized Markdown and report

`document.md` SHALL seguir o formato padronizado (cabeçalho `# título` + `<!-- extractor: ... -->` + `<!-- source: ... -->`), e `report.json` SHALL trazer `status`, `pagesProcessed`, `issues` e `metrics`, consistente com o gerado na fase de validação.

#### Scenario: Cabeçalho e relatório presentes

- **WHEN** um job conclui com sucesso
- **THEN** `document.md` começa com o cabeçalho de metadados e `report.json` traz métricas (tamanho, blocos de código, tabelas, páginas)
