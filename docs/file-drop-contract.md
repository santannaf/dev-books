# File-Drop Contract (Proposal 01 — extraction-service)

Fronteira **única** entre o serviço Python (escreve) e a API Java (lê). Mudou aqui, muda nos dois lados.

## Layout no diretório compartilhado

```text
shared/markdown/{book}/
  document.md     # markdown padronizado (cabeçalho + conteúdo)
  report.json     # métricas + issues (mesmo formato da fase 00)
  status.json     # estado do job (sinal de conclusão)
```

`{book}` = nome do PDF sem extensão.

## status.json

```json
{
  "jobId": "b1f3...",
  "book": "Learning_Domain_Driven_Design",
  "status": "RUNNING | DONE | FAILED",
  "extractorUsed": "marker | pymupdf | null",
  "pdfPath": "input/books/Learning_Domain_Driven_Design.pdf",
  "error": null,
  "updatedAt": "<ISO-8601>"
}
```

## Regras de ordem e atomicidade

1. Ao iniciar, o serviço grava `status.json` com `status: "RUNNING"`, `extractorUsed: null`.
2. Em sucesso: grava `document.md` e `report.json` **primeiro**, e **só então** atualiza `status.json` para `DONE` com `extractorUsed`.
3. Em falha de ambos os extratores: `status: "FAILED"` com `error` descritivo; nenhum `document.md` é sinalizado como pronto.
4. Toda escrita de `status.json` é **atômica**: grava em arquivo temporário no mesmo diretório e faz `os.replace()` (rename atômico).

## Contrato de leitura (Java)

- O Java **só** lê `document.md` quando `status.json.status == "DONE"`.
- Se `DONE` mas `document.md` ausente → erro de leitura (não retornar sucesso vazio).
- `RUNNING` → não tenta ler o markdown.

## document.md

Mesmo formato padronizado de [`extraction-format.md`](extraction-format.md): cabeçalho
`# título` + `<!-- extractor: ... -->` + `<!-- source: ... -->`, depois o conteúdo.
