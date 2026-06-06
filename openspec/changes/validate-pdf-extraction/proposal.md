## Why

O projeto **DevBooks RAG** será construído sobre livros técnicos em PDF. Antes de investir em embeddings, banco vetorial, busca híbrida ou chat, é preciso provar que conseguimos extrair o conteúdo desses PDFs em Markdown com qualidade suficiente para virar base de RAG. Os PDFs são heterogêneos (texto fora de ordem, código quebrado, tabelas, múltiplas colunas, páginas escaneadas), então esta fase é um laboratório de validação que compara extratores e decide qual usar — sem construir nada de RAG ainda.

## What Changes

- Criar um laboratório de extração isolado na raiz do repositório: pastas `input/books/` (PDFs de teste) e `output/{book}/{extractor}/` (resultados por ferramenta).
- Adicionar **4 extratores** que convertem `PDF → Markdown` seguindo um formato padronizado (cabeçalho com metadados + separação por página):
  - **PDFBox** — baseline em Java puro (sem Spring), futuro fallback.
  - **PyMuPDF** — extração página a página com mais controle de layout (Python).
  - **Docling** — candidato principal a extrator estruturado (Python).
  - **Marker** — candidato alternativo forte para PDF técnico (Python).
- Cada execução gera `document.md`, `pages/page-NNN.md` (quando possível) e um `report.json` com status e métricas.
- Adicionar scripts de orquestração: `scripts/extract_{pdfbox,pymupdf,docling,marker}.sh` e `scripts/run_all.sh`.
- Definir uma rubrica de avaliação manual (score 0–100) e registrar a escolha por livro em `output/extraction-decision.md`.
- **Sem** RAG, embeddings, PostgreSQL, pgvector, chunking, busca, chat, GraphRAG ou Clean Architecture definitiva. A app Spring Boot existente não é alterada; o extrator PDFBox é um `main` autônomo.

## Capabilities

### New Capabilities

- `pdf-markdown-extraction`: contrato comum dos 4 extratores — ler um PDF de `input/books/` e produzir `output/{book}/{extractor}/document.md` (e `pages/` quando suportado) no formato Markdown padronizado, acionável por script com o caminho do PDF como argumento.
- `extraction-quality-report`: cada execução emite um `report.json` com `status`, `pagesProcessed`, lista de `issues` heurísticas e `metrics` (tamanho, páginas vazias, blocos de código/tabelas detectados, média de caracteres por página).
- `extraction-comparison`: rubrica de pontuação manual (0–100 por critério) e `output/extraction-decision.md` que registra, por livro, o extrator vencedor, o score, o motivo e as observações.

### Modified Capabilities

<!-- Nenhuma. Projeto greenfield: não há specs existentes em openspec/specs/. -->

## Impact

- **Estrutura nova (não versionada de PDFs)**: `input/books/` e `output/` entram no `.gitignore` (PDFs e saídas geradas não vão para o repositório); `.gitkeep` preserva as pastas.
- **build.gradle**: adicionar dependência `org.apache.pdfbox:pdfbox` para o extrator baseline. A app Spring Boot existente (`santannaf.dev.books`) permanece intacta; o extrator é uma classe `main` separada e framework-free.
- **Dependências externas (host)**: Python 3 + `pymupdf`, `docling`, `marker-pdf` instalados em ambiente local/venv. Os scripts apenas orquestram; documentados no `README.md` da fase.
- **Sem impacto** em banco, rede, segredos ou serviços. Saída 100% local em arquivos.
