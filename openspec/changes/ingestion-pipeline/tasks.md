## 1. Pré-requisitos e configuração

- [ ] 1.1 Confirmar que `foundation-postgres-pgvector` está aplicada (tabela `Document` + datasource disponíveis); identificar se a tabela de páginas já existe lá ou precisa de migração nesta change
- [ ] 1.2 Adicionar/garantir dependência de teste `org.testcontainers:postgresql` no `build.gradle` (se ainda não presente pela fundação)
- [ ] 1.3 `config/`: `IngestionProperties` (caminho do diretório compartilhado `shared/markdown`, flag `devbooks.ingestion.auto-enabled` default `false`)

## 2. Entities

- [ ] 2.1 `entities/`: `Document` (`id` UUID, `book`, `sourcePdfPath`, `extractorUsed`, `pageCount`, `markdownPath`, `status`, `createdAt`, `updatedAt`)
- [ ] 2.2 `entities/`: `DocumentPage` (`pageNumber`, `content`) associada ao `Document`; reuso de `ExtractorName` (enum MARKER/PYMUPDF já existente)
- [ ] 2.3 `exceptions/`: `MarkdownNotFoundException`, `InvalidMarkdownFormatException`, `ExtractionNotReadyException` (estendem a `BusinessException` existente)

## 3. Portas (providers)

- [ ] 3.1 `providers/`: `ReadMarkdownProvider` — lê `document.md` de um livro e confirma `status.json` = `DONE` (reuso da ideia de `extraction-service`)
- [ ] 3.2 `providers/`: `FindDocumentProvider` — busca `Document` existente por `book`
- [ ] 3.3 `providers/`: `SaveDocumentProvider` — persiste/substitui `Document` + páginas de forma transacional

## 4. Parser do Markdown (TDD)

- [ ] 4.1 Escrever teste de unidade do parser: cabeçalho (`# título`, `extractor`, `source`) extraído para `book`/`extractorUsed`/`sourcePdfPath` (TDD)
- [ ] 4.2 Escrever teste de unidade do parser: corpo fatiado em `DocumentPage` por `## Page N`, `pageCount` correto, bloco de código preservado, e erro quando não há `## Page N` (TDD)
- [ ] 4.3 Implementar o parser do Markdown padronizado (domínio puro, sem framework) até os testes 4.1–4.2 passarem

## 5. Use case (TDD)

- [ ] 5.1 Escrever teste de `IngestDocumentUseCase` com portas mockadas: lê markdown, parseia, persiste; `RUNNING`/markdown ausente → erro sem persistir (TDD)
- [ ] 5.2 Escrever teste de idempotência: re-ingestão do mesmo `book` substitui (um único `Document`, páginas não acumulam); livros distintos coexistem (TDD)
- [ ] 5.3 Implementar `IngestDocumentUseCase` (`@Named`, ação única `execute`) dependendo só das portas, até os testes 5.1–5.2 passarem

## 6. Dataproviders (TDD)

- [ ] 6.1 Escrever teste do `dataproviders/filesystem` de leitura: lê `document.md` quando `DONE`; erro se `DONE` sem arquivo; não lê em `RUNNING` (TDD)
- [ ] 6.2 Implementar `dataproviders/filesystem/SharedDirMarkdownDataProvider` (`@Component`) implementando `ReadMarkdownProvider`
- [ ] 6.3 Escrever teste de persistência com Testcontainers Postgres: salvar `Document` + páginas; re-ingestão substitui sem duplicar; recuperar por `book` (TDD)
- [ ] 6.4 Implementar `dataproviders/repository/postgres/DocumentRepositoryDataProvider` (`@Repository`) implementando `SaveDocumentProvider` + `FindDocumentProvider`, com substituição transacional

## 7. Entrypoint — endpoint (TDD)

- [ ] 7.1 Escrever teste do `BookIngestionController` (MockMvc): `POST /books/{book}/ingest` → `200` com `book`/`extractorUsed`/`pageCount`; `RUNNING` → erro; livro inexistente → erro (TDD)
- [ ] 7.2 Implementar `entrypoint/controller/api/BookIngestionController` chamando `IngestDocumentUseCase` (nunca dataprovider) e convertendo request/response

## 8. Entrypoint — gatilho automático opcional (TDD)

- [ ] 8.1 Escrever teste do disparo automático: com a flag desligada (default) `DONE` não dispara ingestão; com a flag ligada, `DONE` invoca o mesmo use case (TDD)
- [ ] 8.2 Implementar em `entrypoint/consumer` o gatilho automático condicionado a `devbooks.ingestion.auto-enabled`, invocando `IngestDocumentUseCase`

## 9. Documentação e validação

- [ ] 9.1 Documentar no README como ingerir um livro (`curl -X POST .../books/{book}/ingest`) e a flag de auto-ingestão
- [ ] 9.2 (Usuário) rodar a suíte de testes (unit + Testcontainers) e validar fim a fim: extrair um livro, ingerir via endpoint, conferir `Document` + páginas no Postgres e idempotência da re-ingestão
