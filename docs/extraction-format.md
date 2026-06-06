# Standardized Markdown Format (Extraction Lab — Proposal 00)

Contrato único do `document.md` produzido por **todos** os extratores. Todo extrator
(PDFBox, PyMuPDF, Docling, Marker) e o leitor de relatórios (`make_report.py`) referenciam
este documento. Mudou aqui, mudou em todos.

## Cabeçalho (obrigatório, sempre)

As primeiras linhas de `document.md` são, nesta ordem:

```md
# <Book Name>

<!-- extractor: <pdfbox|pymupdf|docling|marker> -->
<!-- source: <caminho do PDF de origem> -->

---
```

- `<Book Name>`: nome do PDF sem extensão, com `-`/`_` trocados por espaço e iniciais maiúsculas.
- O comentário `extractor` e `source` permitem rastrear a origem da saída.

## Corpo

### Extratores por página (PDFBox, PyMuPDF)

Conteúdo separado por página, uma seção por página, delimitada por `---`:

```md
## Page 1

<conteúdo da página 1>

---

## Page 2

<conteúdo da página 2>

---
```

- Blocos de código identificados vão cercados por crases triplas, preservando indentação:

  ````md
  ```java
  public class Example { }
  ```
  ````

- Cada página também é gravada em `pages/page-NNN.md` (`NNN` zero-padded a 3 dígitos),
  contendo apenas o `## Page N` e seu conteúdo.

### Extratores estruturais (Docling, Marker)

Preservam o Markdown estrutural nativo (títulos `##`/`###`, listas, tabelas, blocos de código)
como corpo de `document.md`, **após** o cabeçalho obrigatório acima. Não forçam `## Page N`,
pois a estrutura de seções é justamente o que será avaliado.

- `pages/` é best-effort: emitido só se a ferramenta expuser proveniência de página.
  Quando ausente, o relatório registra o issue `no_pages_directory`.

## Tabelas

Tabelas em sintaxe Markdown padrão (GFM):

```md
| Col A  | Col B |
| ---    | ---   |
| v1     | v2    |
```

## Diretório de saída

```text
output/{book}/{extractor}/
  document.md
  pages/
    page-001.md
    page-002.md
  report.json
```

`{book}` = nome do PDF sem extensão. `{extractor}` ∈ {`pdfbox`, `pymupdf`, `docling`, `marker`}.
