# DevBooks RAG

RAG sobre livros técnicos de programação (PDF). Este repo é um **monorepo** com dois processos:

- **API Java 25 / Spring Boot 4** (`src/`) — orquestra: recebe o livro, dispara a extração, lê o Markdown.
- **Serviço Python FastAPI** (`extraction-service/`) — extrai `PDF → Markdown` na GPU: **Marker** principal, **PyMuPDF** fallback.

Integração: **HTTP** (assíncrono, job-id) + **diretório compartilhado** (`shared/markdown/`).
Por que separado: Marker usa PyTorch/CUDA — não roda na JVM. GraalVM Native aplica-se só ao lado Java.

## Arquitetura

```text
POST /books/extract {pdfPath}                 (Java :8080)
   └─ RequestBookExtractionUseCase
        └─ TriggerExtractionProvider ──HTTP──▶ POST /extractions          (Python :8000)
                                                  └─ Marker → falha? PyMuPDF
                                                  └─ grava shared/markdown/{book}/
                                                       document.md · report.json · status.json
GET /books/extract/{jobId}                     (Java)
   └─ GetExtractionResultUseCase
        ├─ GetExtractionStatusProvider ─HTTP─▶ GET /extractions/{jobId}    (Python)
        └─ lê document.md  (só quando status.json = DONE)
```

Estrutura Java (skill `clean-project-structure`): `entities/ usecases/ providers/ dataproviders/ entrypoint/ config/ exceptions/`.
Contrato de disco: [`docs/file-drop-contract.md`](docs/file-drop-contract.md).

## Rodar (dois processos)

```bash
# 1) serviço Python (GPU) — ver extraction-service/README.md
source .venv/bin/activate
export DEVBOOKS_INPUT_DIR="$PWD/input/books" DEVBOOKS_SHARED_DIR="$PWD/shared/markdown"
uvicorn app.main:app --app-dir extraction-service --host 0.0.0.0 --port 8000

# 2) API Java (outro terminal)
./gradlew bootRun
```

Configuração Java (`application.properties`): `devbooks.extraction.service-base-url=http://localhost:8000`
e `devbooks.extraction.shared-dir=shared/markdown`.

```bash
# disparar e acompanhar
curl -XPOST localhost:8080/books/extract -H 'content-type: application/json' \
  -d '{"pdfPath":"input/books/Learning_Domain_Driven_Design.pdf"}'
curl localhost:8080/books/extract/<jobId>
```

## Testes

```bash
./gradlew test                                                   # API Java (use cases, dataproviders, controller)
cd extraction-service && PYTHONPATH=. ../.venv/bin/python -m unittest discover -s tests   # serviço Python
```

## Roadmap

- **P00 — validação de extração** (✅ feito): lab comparou extratores; decisão **Marker + PyMuPDF**. Ver `openspec/changes/validate-pdf-extraction/` e o lab em `scripts/`.
- **P01 — extraction-service** (este): serviço Python + API Java orquestradora.
- **Próximas** (já propostas em `openspec/changes/`, aplicar nesta ordem):
  1. `foundation-postgres-pgvector` — Postgres + pgvector + Flyway; job store → Postgres
  2. `ingestion-pipeline` — `document.md` → `Document` no Postgres (idempotente)
  3. `chunking-embeddings` — chunking + embeddings (modelo dedicado) no pgvector
  4. `hybrid-search-rerank` — busca vetorial + lexical + RRF + rerank
  5. `rag-chat-citations` — chat RAG com Claude e citações

Cada uma tem `proposal.md` / `design.md` / `specs/` / `tasks.md`. Implementar com `/opsx:apply <nome>`.

> O lab da fase 00 (`scripts/`, `output/`) permanece para comparação manual; mantém só `marker` e `pymupdf`.
