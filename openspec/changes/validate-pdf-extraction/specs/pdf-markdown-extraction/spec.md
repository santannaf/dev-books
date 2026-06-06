## ADDED Requirements

### Requirement: Input and output directory contract

O laboratório SHALL ler PDFs de `input/books/` e escrever resultados em `output/{book}/{extractor}/`, onde `{book}` é o nome do arquivo PDF sem extensão e `{extractor}` é um de `pdfbox`, `pymupdf`, `docling`, `marker`.

#### Scenario: PDF presente gera pasta dedicada por extrator

- **WHEN** existe `input/books/effective-java.pdf` e um extrator é executado sobre ele
- **THEN** o resultado é escrito em `output/effective-java/{extractor}/` sem afetar a saída de outros extratores ou de outros livros

#### Scenario: Nome do livro derivado do arquivo

- **WHEN** o arquivo de entrada é `input/books/java-concurrency-in-practice.pdf`
- **THEN** `{book}` resolve para `java-concurrency-in-practice` e a pasta de saída usa esse nome

### Requirement: Standardized Markdown document format

Cada extrator SHALL produzir `output/{book}/{extractor}/document.md` iniciando com um título `# <nome do livro>`, comentários de metadados `<!-- extractor: <name> -->` e `<!-- source: <input path> -->`, e o conteúdo separado por página usando cabeçalhos `## Page N` delimitados por linhas `---`.

#### Scenario: Cabeçalho de metadados presente

- **WHEN** um extrator conclui a conversão de um PDF
- **THEN** as primeiras linhas de `document.md` contêm o título do livro, `<!-- extractor: ... -->` e `<!-- source: ... -->`

#### Scenario: Separação por página sempre presente

- **WHEN** o extrator não consegue identificar capítulos ou estrutura de seções
- **THEN** `document.md` MUST ainda assim separar o conteúdo por página com cabeçalhos `## Page N`

#### Scenario: Blocos de código cercados

- **WHEN** o extrator identifica um trecho de código
- **THEN** o trecho é emitido em bloco cercado por crases triplas, preservando indentação e quebras de linha

### Requirement: Per-page Markdown output (best-effort)

Quando o extrator suportar extração em nível de página, ele SHALL também escrever um arquivo por página em `output/{book}/{extractor}/pages/page-NNN.md`, com `NNN` zero-padded a 3 dígitos.

#### Scenario: Extrator com suporte a páginas

- **WHEN** o extrator processa um PDF de 2 páginas e suporta granularidade por página
- **THEN** são criados `pages/page-001.md` e `pages/page-002.md`

#### Scenario: Extrator sem granularidade por página

- **WHEN** o extrator só produz o documento agregado
- **THEN** `document.md` é gerado e a ausência de `pages/` é registrada como observação no relatório, sem falhar a execução

### Requirement: Script-based execution

Cada extrator SHALL ser acionável por `scripts/extract_<tool>.sh <caminho-do-pdf>` recebendo o caminho do PDF como argumento, e `scripts/run_all.sh` SHALL executar todos os extratores sobre todos os PDFs em `input/books/`.

#### Scenario: Execução individual

- **WHEN** o usuário roda `./scripts/extract_pdfbox.sh input/books/effective-java.pdf`
- **THEN** apenas o PDFBox processa apenas esse PDF e grava em `output/effective-java/pdfbox/`

#### Scenario: Execução em lote

- **WHEN** o usuário roda `./scripts/run_all.sh`
- **THEN** todos os extratores são executados para cada PDF em `input/books/`, e a falha de um extrator não interrompe os demais

#### Scenario: Argumento ausente ou PDF inexistente

- **WHEN** um script de extração é chamado sem caminho ou com um arquivo que não existe
- **THEN** o script encerra com código de saída diferente de zero e uma mensagem de erro clara, sem gravar saída parcial

### Requirement: Four candidate extractors

O laboratório SHALL fornecer quatro extratores: `pdfbox` (baseline em Java puro, sem framework), `pymupdf`, `docling` e `marker`, todos aderindo ao mesmo contrato de formato de saída.

#### Scenario: PDFBox é Java framework-free

- **WHEN** o extrator PDFBox é construído
- **THEN** ele é uma classe `main` autônoma usando Apache PDFBox, sem depender de Spring ou de outro framework de aplicação

#### Scenario: Mesma estrutura de saída entre extratores

- **WHEN** os quatro extratores processam o mesmo PDF
- **THEN** cada um grava `document.md` no mesmo formato padronizado em sua própria pasta, permitindo comparação direta lado a lado
