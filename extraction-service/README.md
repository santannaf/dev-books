# DevBooks Extraction Service (Proposal 01)

Serviço **Python FastAPI** que extrai `PDF → Markdown`. **Marker** principal (GPU/CUDA),
**PyMuPDF** fallback. API **assíncrona** (job-id); grava o resultado num **diretório
compartilhado** lido pela API Java. Contrato: [`../docs/file-drop-contract.md`](../docs/file-drop-contract.md).

## Setup

```bash
# na raiz do repo
python3.13 -m venv .venv            # torch/marker ainda não têm wheel p/ 3.14
source .venv/bin/activate
uv pip install -e extraction-service        # ou: pip install fastapi uvicorn pymupdf marker-pdf
```

No host da GPU (RTX 4090), instale o torch CUDA — Marker/surya usam a GPU automaticamente.

## Rodar

```bash
export DEVBOOKS_INPUT_DIR="$PWD/input/books"        # diretório permitido de PDFs
export DEVBOOKS_SHARED_DIR="$PWD/shared/markdown"   # onde os .md são gravados
uvicorn app.main:app --host 0.0.0.0 --port 8000
```

## API

| Método | Rota | Descrição |
|---|---|---|
| `POST` | `/extractions` | body `{ "pdfPath": "input/books/Livro.pdf" }` → `202 { jobId, book, status }` |
| `GET` | `/extractions/{jobId}` | `200 { status, extractorUsed, markdownPath, ... }` (`RUNNING`/`DONE`/`FAILED`); `404` se não existe |
| `GET` | `/health` | `{ "status": "ok" }` |

```bash
# disparar
curl -s -XPOST localhost:8000/extractions \
  -H 'content-type: application/json' \
  -d '{"pdfPath":"input/books/Learning_Domain_Driven_Design.pdf"}'
# consultar
curl -s localhost:8000/extractions/<jobId>
```

## Comportamento

- `pdfPath` é validado: precisa existir e estar **sob** `DEVBOOKS_INPUT_DIR` (rejeita `..`).
- Marker roda primeiro; se lançar erro, cai para PyMuPDF; `extractorUsed` registra qual venceu.
- GPU **serializada** (1 job por vez); modelos do Marker carregados **uma vez** na subida.
- Escreve `document.md` + `report.json` e **só então** marca `status.json` como `DONE` (rename atômico).

## Testes

```bash
cd extraction-service
PYTHONPATH=. ../.venv/bin/python -m unittest discover -s tests
```

Cobertura: fallback Marker→PyMuPDF, transições de status (DONE/FAILED), validação de path, API (202/404/400).
