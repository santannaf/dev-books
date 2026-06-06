## Why

A change `extraction-service` produz o `document.md` no diretório compartilhado (`shared/markdown/{book}/`) e sinaliza conclusão via `status.json` = `DONE`, mas esse artefato vive apenas em disco. As próximas fases de RAG (chunking, embeddings, busca) precisam de uma fonte de verdade **consultável e estável** sobre cada livro ingerido. Esta change cria o pipeline oficial de ingestão: lê o Markdown já extraído, parseia o formato padronizado e persiste um `Document` (com suas páginas) no Postgres provisionado por `foundation-postgres-pgvector`, de forma **idempotente** (re-ingerir o mesmo livro substitui, não duplica).

## What Changes

- Criar a entidade de domínio **`Document`** (`entities/`): `id` (UUID), `book`, `sourcePdfPath`, `extractorUsed`, `pageCount`, `markdownPath`, `status`, `createdAt`, `updatedAt`; mais registros de **página** (`DocumentPage`: número + conteúdo) parseados do Markdown.
- Criar um **parser do Markdown padronizado**: lê o cabeçalho de metadados (`# título`, `<!-- extractor: ... -->`, `<!-- source: ... -->`) e o corpo por página (`## Page N`), produzindo um `Document` + suas páginas.
- Criar o use case **`IngestDocumentUseCase`** (`@Named`, ação única `execute`): dado um `book`, lê o `document.md` via porta, confirma que o `status.json` está `DONE`, parseia, e persiste (ou substitui) o `Document`.
- Tornar a ingestão **idempotente**: re-ingerir um livro já presente substitui o `Document` e suas páginas pela nova extração, sem duplicar.
- Expor o **gatilho** da ingestão (ver Decisão D2 em `design.md`): `POST /books/{book}/ingest` em `entrypoint/controller/api`, e — opcionalmente, controlado por configuração — disparo automático após a extração ficar `DONE`.
- Adicionar **portas** em `providers/`: `ReadMarkdownProvider` (reuso da ideia já introduzida em `extraction-service` para ler o `document.md`), `SaveDocumentProvider` e `FindDocumentProvider`.
- Adicionar **dataproviders**: filesystem (ler o Markdown do diretório compartilhado) e `repository/postgres` (`@Repository`) para gravar/buscar `Document` na tabela provisionada por `foundation-postgres-pgvector`.

## Capabilities

### New Capabilities

- `document-ingestion`: ler o `document.md` do diretório compartilhado, parsear o formato padronizado (cabeçalho de metadados + páginas `## Page N`) e persistir um `Document` (com páginas) no Postgres de forma idempotente — re-ingerir o mesmo livro substitui o registro anterior em vez de duplicar.
- `ingestion-trigger`: acionar a ingestão de um livro — `POST /books/{book}/ingest` (chama o use case, responde com o estado da ingestão) e disparo automático opcional, controlado por configuração, após a extração sinalizar `DONE`.

### Modified Capabilities

<!-- Nenhuma. As specs de extraction-service ainda não estão em openspec/specs/ (greenfield, change não arquivada); esta change reusa a ideia da porta ReadMarkdownProvider sem alterar requisitos de spec existentes. A tabela/datasource de Document é provisionada por foundation-postgres-pgvector, consumida aqui sem modificar seus requisitos. -->

## Impact

- **Código Java** em `src/main/java/santannaf/dev/books/`:
  - `entities/`: `Document`, `DocumentPage`, reuso de `ExtractorName` (enum MARKER/PYMUPDF já existente).
  - `usecases/`: `IngestDocumentUseCase` (`@Named`).
  - `providers/`: `ReadMarkdownProvider` (reuso/extensão da ideia de `extraction-service`), `SaveDocumentProvider`, `FindDocumentProvider`.
  - `dataproviders/filesystem/`: leitura do `document.md`/`status.json` do diretório compartilhado.
  - `dataproviders/repository/postgres/`: `@Repository` para `Document` + páginas (sobre a tabela de `foundation-postgres-pgvector`).
  - `entrypoint/controller/api/`: `BookIngestionController` com `POST /books/{book}/ingest`; opcional `entrypoint/consumer` para o gatilho automático.
  - `config/`: propriedades de ingestão (diretório compartilhado, flag de disparo automático).
- **Banco**: usa a tabela `Document` (+ páginas) e o datasource provisionados por `foundation-postgres-pgvector`; nenhuma credencial real versionada.
- **Testes**: parser do Markdown (unit), idempotência da ingestão (unit com portas mockadas), persistência com **Testcontainers Postgres** (integração).
- **Dependência**: `foundation-postgres-pgvector` (tabela `Document` + datasource) precede esta change.
- **Fora de escopo**: chunking, embeddings, busca, reranking, chat.
