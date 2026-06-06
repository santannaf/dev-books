# Extraction Decision

Registro **manual** do melhor extrator por livro. Preencher após rodar `./scripts/run_all.sh`
e avaliar com a rubrica em `docs/scoring-rubric.md`.

> Template abaixo. Duplicar a seção "Livro" para cada PDF avaliado.

---

## Livro: <nome-do-livro>

### Scores

| Extrator | Leitura (25) | Código (20) | Títulos (20) | Páginas (15) | Tabelas/Listas (10) | Ruído (10) | Total (100) |
|----------|--------------|-------------|--------------|--------------|---------------------|------------|-------------|
| pdfbox   |              |             |              |              |                     |            |             |
| pymupdf  |              |             |              |              |                     |            |             |
| docling  |              |             |              |              |                     |            |             |
| marker   |              |             |              |              |                     |            |             |

### Melhor extrator

<docling | marker | pymupdf | pdfbox>

### Motivo

<por que esse extrator venceu para este livro>

### Observações

- <código preservado? tabelas? ordem de leitura? ruído?>
- <precisa de OCR? camada textual boa?>

---

## Conclusão da fase

Responder ao final, com base em todos os livros avaliados:

1. Qual extrator funciona melhor para meus PDFs? **<...>**
2. Meus livros têm camada textual boa? **<...>**
3. Os blocos de código são preservados? **<...>**
4. Os capítulos e páginas são identificáveis? **<...>**
5. Vale usar Docling como padrão? **<...>**
6. Preciso manter fallback com Marker ou PyMuPDF? **<...>**
7. Algum livro exige OCR? **<...>**
8. O Markdown gerado é bom o suficiente para virar base de RAG? **<...>**

### Decisão final

- **Extrator padrão:** <...>
- **Fallback:** <...>
- **Livros que exigem OCR:** <...>
