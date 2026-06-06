## ADDED Requirements

### Requirement: Per-run report emission

Cada execução de extrator SHALL emitir `output/{book}/{extractor}/report.json` com os campos `book`, `extractor`, `status`, `pagesProcessed`, `outputMarkdown`, `issues` e `metrics`.

#### Scenario: Relatório gerado em execução bem-sucedida

- **WHEN** um extrator termina de processar um PDF com sucesso
- **THEN** `report.json` é escrito com `status: "SUCCESS"`, `pagesProcessed` igual ao número de páginas convertidas e `outputMarkdown` apontando para o `document.md` gerado

#### Scenario: Relatório gerado em falha

- **WHEN** um extrator falha ao processar um PDF (ex.: dependência ausente ou PDF corrompido)
- **THEN** `report.json` é escrito com `status: "ERROR"`, e o motivo da falha é registrado em `issues`

### Requirement: Quality metrics

O `report.json` SHALL incluir um objeto `metrics` com, no mínimo, `markdownSizeBytes`, `emptyPages`, `codeBlocksDetected`, `tablesDetected` e `averageCharsPerPage`.

#### Scenario: Métricas calculadas a partir da saída

- **WHEN** o `document.md` foi gerado
- **THEN** `markdownSizeBytes` reflete o tamanho do arquivo, `codeBlocksDetected` conta os blocos cercados, `tablesDetected` conta as tabelas Markdown e `averageCharsPerPage` é derivado do total de caracteres dividido por `pagesProcessed`

#### Scenario: Páginas vazias contabilizadas

- **WHEN** uma ou mais páginas resultam em conteúdo vazio ou somente espaços
- **THEN** `emptyPages` reflete a contagem dessas páginas

### Requirement: Heuristic issue detection

O extrator SHALL popular `issues` com marcadores heurísticos quando padrões suspeitos forem detectados, como `possible_header_footer_noise`, `possible_broken_code_block` ou `no_pages_directory`.

#### Scenario: Ruído de cabeçalho/rodapé suspeito

- **WHEN** uma mesma linha curta se repete em muitas páginas (provável cabeçalho ou rodapé)
- **THEN** `issues` inclui `possible_header_footer_noise`

#### Scenario: Sem problemas detectados

- **WHEN** nenhuma heurística dispara
- **THEN** `issues` é uma lista vazia, e não um valor nulo
