## 1. Scaffolding do laboratório

- [x] 1.1 Criar pastas `input/books/`, `output/`, `scripts/`, `scripts/lib/` com `.gitkeep` nas vazias
- [x] 1.2 Adicionar ao `.gitignore`: `input/books/**` (exceto `.gitkeep`) e `output/**` (exceto `.gitkeep`)
- [x] 1.3 Definir o contrato de formato padronizado do `document.md` (cabeçalho `# título` + `<!-- extractor -->` + `<!-- source -->` + `## Page N`/`---`) como referência única citada pelos extratores

## 2. Extrator baseline PDFBox (Java, framework-free)

- [x] 2.1 Escrever teste (unit/integração) que, dado um PDF de fixture, valida que `PdfBoxMarkdownExtractor` gera `document.md` com cabeçalho de metadados e separação `## Page N` (TDD — antes da implementação)
- [x] 2.2 Adicionar dependência `org.apache.pdfbox:pdfbox` ao `build.gradle`
- [x] 2.3 Adicionar task Gradle `JavaExec` (`extractPdfBox`) que roda a `main` autônoma, sem contexto Spring
- [x] 2.4 Implementar `santannaf.dev.books.extraction.PdfBoxMarkdownExtractor`: PDF → `document.md` por página + `pages/page-NNN.md` em `output/{book}/pdfbox/`
- [x] 2.5 Validar `book`/`{extractor}` derivados do nome do PDF e tratamento de argumento ausente/PDF inexistente (exit ≠ 0, sem saída parcial)

## 3. Helper compartilhado de relatório (Python)

- [x] 3.1 Escrever teste para `scripts/lib/make_report.py` cobrindo contagem de blocos de código, tabelas, páginas vazias, `averageCharsPerPage` e heurísticas de `issues` (TDD — antes da implementação)
- [x] 3.2 Implementar `make_report.py`: lê `document.md` (+ `pages/`) e grava `report.json` com `book`, `extractor`, `status`, `pagesProcessed`, `outputMarkdown`, `issues`, `metrics`
- [x] 3.3 Implementar heurísticas: `possible_header_footer_noise`, `possible_broken_code_block`, `no_pages_directory`; garantir `issues` como lista vazia (nunca nulo) quando nada dispara
- [x] 3.4 Garantir caminho de falha: `status: "ERROR"` com motivo em `issues` quando a extração não produzir `document.md`

## 4. Extratores Python (estruturais e por página)

- [x] 4.1 Implementar extração PyMuPDF (por página): texto ordenado por blocos → `document.md` + `pages/page-NNN.md` no formato padronizado
- [x] 4.2 Implementar extração Docling: Markdown estrutural nativo como `document.md` + injeção do cabeçalho de metadados; `pages/` só se houver proveniência de página, senão issue `no_pages_directory`
- [x] 4.3 Implementar extração Marker: Markdown estrutural nativo como `document.md` + cabeçalho de metadados; mesma regra de `pages/` best-effort
- [x] 4.4 Cada extrator Python verifica a presença da ferramenta/venv e falha com mensagem clara (exit ≠ 0) se ausente

## 5. Scripts de orquestração

- [x] 5.1 `scripts/extract_pdfbox.sh <pdf>`: chama o Gradle `extractPdfBox` e depois `make_report.py`
- [x] 5.2 `scripts/extract_pymupdf.sh <pdf>`, `extract_docling.sh <pdf>`, `extract_marker.sh <pdf>`: rodam o extrator e depois `make_report.py`
- [x] 5.3 Validação de argumento em todos os scripts (caminho ausente/arquivo inexistente → erro claro, exit ≠ 0)
- [x] 5.4 `scripts/run_all.sh`: itera todos os PDFs de `input/books/` por todos os extratores; falha de um extrator não interrompe os demais

## 6. Avaliação e decisão

- [x] 6.1 Documentar a rubrica de pontuação manual (0–100, pesos: leitura 25, código 20, títulos 20, páginas 15, tabelas/listas 10, ruído 10, somando 100)
- [x] 6.2 Criar template de `output/extraction-decision.md` (por livro: melhor extrator, score, motivo, observações)
- [x] 6.3 (Opcional) Gerar `output/summary.md` agregando os `report.json` para apoiar a comparação

## 7. Documentação da fase

- [x] 7.1 Escrever `README.md`: objetivo da fase, setup do venv Python e instalação das ferramentas, como rodar (`run_all.sh` e individuais), como avaliar e onde ficam as saídas
- [x] 7.2 Documentar limitações conhecidas (peso do Marker, possível OCR, dependências externas) e as 8 perguntas que a fase deve responder

## 8. Validação fim a fim

> Pendente do usuário: requer PDFs reais, ferramentas Python instaladas no venv e `./gradlew`.
> A ligação do harness (formato padronizado → `report.json`) já foi validada de ponta a ponta
> com páginas sintéticas usando os módulos reais `md_common` + `make_report`.

- [ ] 8.1 Colocar 1–2 PDFs reais em `input/books/` e rodar `run_all.sh` (usuário executa)
- [ ] 8.2 Conferir que cada extrator gerou `document.md` e `report.json` em pasta separada e comparável
- [ ] 8.3 Preencher `extraction-decision.md` para os livros de teste, encerrando a validação e respondendo se Docling serve como padrão e se há necessidade de fallback/OCR
