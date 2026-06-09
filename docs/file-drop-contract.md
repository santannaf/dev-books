# File-Drop Contract (extraction-service → chapter-translated-extraction)

Fronteira **única** entre o serviço Python (escreve) e a API Java (lê). Mudou aqui, muda nos dois lados.

## Layout no diretório compartilhado

```text
shared/markdown/{book}/
  document.md     # PT-BR, organizado por capítulo (cabeçalho + ## Capítulo N + corpo traduzido)
  document.en.md  # Markdown original em inglês (mesma estrutura por capítulo)
  report.json     # métricas + issues + provider/idioma/capítulos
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
  "language": "pt-BR",
  "pdfPath": "input/books/Learning_Domain_Driven_Design.pdf",
  "error": null,
  "markdownPath": "shared/markdown/Learning_Domain_Driven_Design/document.md",
  "updatedAt": "<ISO-8601>"
}
```

## Regras de ordem e atomicidade

1. Ao iniciar, o serviço grava `status.json` com `status: "RUNNING"`, `extractorUsed: null`.
2. Em sucesso: grava `document.md` (PT-BR), `document.en.md` (original) e `report.json` **primeiro**, e **só então** atualiza `status.json` para `DONE` com `extractorUsed` e `language`.
3. Em falha (extração ou tradução): `status: "FAILED"` com `error` descritivo; nenhum `document.md` é sinalizado como pronto.
4. Toda escrita de `status.json` é **atômica**: grava em arquivo temporário no mesmo diretório e faz `os.replace()` (rename atômico).

## Contrato de leitura (Java)

- O Java **só** lê `document.md` quando `status.json.status == "DONE"`.
- Se `DONE` mas `document.md` ausente → erro de leitura (não retornar sucesso vazio).
- `RUNNING` → não tenta ler o markdown.

## document.md (PT-BR, por capítulo)

Cabeçalho de metadados + sequência de capítulos:

```markdown
# Título do Livro

<!-- extractor: marker -->
<!-- source: input/books/<livro>.pdf -->
<!-- language: pt-BR -->
<!-- translated-from: en -->

---

## Capítulo 1: Introdução <!-- pages: 21-42 -->

<corpo traduzido em PT-BR; blocos de código cercados em ``` preservados em inglês>

## Capítulo 2: ... <!-- pages: 43-56 -->
...
```

- A unidade é o **capítulo** (`## Capítulo N: <título>` ou `## Prefácio: <título>`), achatado (sem as "Parts").
- O comentário `<!-- pages: a-b -->` guarda a faixa de páginas de origem (citação por página no futuro).
- Apenas capítulos reais; cruft (capa, copyright, TOC, Self-Assessment, Index, About the Authors, Colophon) é descartado.
- `document.en.md` segue a **mesma** estrutura, com o corpo no inglês original.

## report.json (novo formato)

```json
{
  "book": "...", "extractor": "marker", "status": "SUCCESS",
  "language": "pt-BR", "translationProvider": "anthropic | openai",
  "segmentation": "toc | headings",
  "chaptersDetected": 25, "chaptersTranslated": 25,
  "outputMarkdown": ".../document.md",
  "issues": [], "metrics": { "markdownSizeBytes": 0, "codeBlocksDetected": 0, "tablesDetected": 0 }
}
```
