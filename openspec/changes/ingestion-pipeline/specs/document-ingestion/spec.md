## ADDED Requirements

### Requirement: Read Markdown only when extraction is DONE

A ingestão SHALL ler o `document.md` de um livro a partir do diretório compartilhado (`shared/markdown/{book}/`) somente quando o `status.json` correspondente indicar `DONE`. Quando `status.json` indicar `DONE` mas `document.md` não existir ou não for legível, o sistema MUST falhar com erro claro e NÃO persistir um `Document`.

#### Scenario: Ingestão lê o Markdown concluído

- **WHEN** o `status.json` de `Effective_Java` indica `DONE` e existe `shared/markdown/Effective_Java/document.md`
- **THEN** a ingestão lê o conteúdo do `document.md` para parsing

#### Scenario: Extração ainda em andamento

- **WHEN** o `status.json` indica `RUNNING`
- **THEN** a ingestão não lê o `document.md` e responde com erro indicando que a extração ainda não concluiu

#### Scenario: Markdown ausente apesar de DONE

- **WHEN** o `status.json` indica `DONE` mas `document.md` não existe no diretório do livro
- **THEN** a ingestão falha com erro claro e nenhum `Document` é persistido

### Requirement: Parse standardized Markdown header

O parser SHALL extrair do cabeçalho padronizado do `document.md` o título do livro (`# título`), o extrator usado (`<!-- extractor: ... -->`) e o caminho de origem (`<!-- source: ... -->`), preenchendo `book`, `extractorUsed` e `sourcePdfPath` do `Document`.

#### Scenario: Cabeçalho completo

- **WHEN** o `document.md` começa com `# Effective Java`, `<!-- extractor: marker -->` e `<!-- source: input/books/Effective_Java.pdf -->`
- **THEN** o `Document` resultante tem `extractorUsed = marker` e `sourcePdfPath = input/books/Effective_Java.pdf`

#### Scenario: Extrator inválido ou ausente no cabeçalho

- **WHEN** o cabeçalho não traz um `extractor` reconhecido (`marker`/`pymupdf`)
- **THEN** a ingestão falha com erro de cabeçalho inválido e nenhum `Document` é persistido

### Requirement: Parse Markdown body into pages

O parser SHALL fatiar o corpo do `document.md` em páginas a partir dos marcadores `## Page N`, produzindo um `DocumentPage` por página com seu número e conteúdo, preservando blocos de código cercados por crases. O `pageCount` do `Document` MUST refletir o número de páginas parseadas.

#### Scenario: Múltiplas páginas

- **WHEN** o corpo contém `## Page 1`, `## Page 2` e `## Page 3` com conteúdo
- **THEN** são produzidos 3 `DocumentPage` (números 1, 2, 3) e o `Document.pageCount` é 3

#### Scenario: Bloco de código preservado

- **WHEN** uma página contém um bloco ` ```java ` com indentação
- **THEN** o `DocumentPage` daquela página mantém o bloco de código cercado e a indentação original

#### Scenario: Corpo sem marcadores de página

- **WHEN** o corpo do `document.md` não contém nenhum `## Page N`
- **THEN** a ingestão sinaliza erro de formato (não cria um `Document` com zero páginas silenciosamente)

### Requirement: Persist Document with metadata and pages

A ingestão SHALL persistir um `Document` com `id` (UUID), `book`, `sourcePdfPath`, `extractorUsed`, `pageCount`, `markdownPath`, `status`, `createdAt` e `updatedAt`, junto de suas páginas (`DocumentPage`), na base provisionada por `foundation-postgres-pgvector`.

#### Scenario: Documento persistido com páginas

- **WHEN** a ingestão de `Effective_Java` conclui com sucesso
- **THEN** existe um `Document` com `book = Effective_Java`, `extractorUsed` e `pageCount` preenchidos, e suas `DocumentPage` persistidas e recuperáveis

#### Scenario: Carimbos de tempo definidos

- **WHEN** um `Document` é criado pela primeira vez
- **THEN** `createdAt` e `updatedAt` são preenchidos

### Requirement: Idempotent ingestion per book

A ingestão SHALL ser idempotente por `book`: re-ingerir um livro já presente MUST substituir o `Document` existente e suas páginas pela nova extração, sem criar um segundo `Document` para o mesmo livro.

#### Scenario: Re-ingestão substitui

- **WHEN** `Effective_Java` já foi ingerido e é ingerido novamente
- **THEN** continua existindo exatamente um `Document` para `Effective_Java`, com os dados da extração mais recente

#### Scenario: Páginas substituídas, não acumuladas

- **WHEN** a segunda ingestão de um livro tem um número de páginas diferente da primeira
- **THEN** as páginas persistidas refletem apenas a segunda ingestão, sem páginas órfãs da primeira

#### Scenario: Livros distintos coexistem

- **WHEN** dois livros diferentes são ingeridos
- **THEN** cada um tem seu próprio `Document`, sem que a ingestão de um remova ou sobrescreva o outro

### Requirement: Use case depends only on provider ports

A regra de ingestão SHALL viver em um use case (`IngestDocumentUseCase`) anotado com `@Named`, com ação pública única `execute`, dependendo apenas de portas em `providers/` (`ReadMarkdownProvider`, `SaveDocumentProvider`, `FindDocumentProvider`). O use case MUST NOT conhecer sistema de arquivos, SQL ou cliente HTTP diretamente.

#### Scenario: Use case não conhece infraestrutura

- **WHEN** o `IngestDocumentUseCase` executa a ingestão de um livro
- **THEN** ele invoca apenas portas de `providers/`, sem referenciar `Files`, `JdbcTemplate`/repositório concreto ou `RestClient`

#### Scenario: Persistência trocável

- **WHEN** a implementação de `SaveDocumentProvider` ou `FindDocumentProvider` muda em `dataproviders/`
- **THEN** o `IngestDocumentUseCase` não precisa de alteração
