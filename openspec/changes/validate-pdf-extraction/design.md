## Context

Fase 00 (validação) do **DevBooks RAG**. O repositório `dev-books` já existe como scaffold Spring Boot 4.0.6 / Java 25 / GraalVM (pacote `santannaf.dev.books`), mas esta fase **não** usa Spring nem banco — é um laboratório de extração `PDF → Markdown` para decidir qual ferramenta extrai melhor livros técnicos.

São quatro extratores com naturezas diferentes:

- **PDFBox** e **PyMuPDF** são extratores de baixo nível, inerentemente **por página** (têm o conceito de página e a posição dos glifos).
- **Docling** e **Marker** são extratores **estruturais** que produzem Markdown de documento (títulos, seções, tabelas, código) e não giram em torno de "página".

Essa diferença molda todo o design: o contrato de saída precisa ser comum o suficiente para comparar lado a lado, sem destruir o valor estrutural de Docling/Marker.

Restrições: tudo local em arquivos; nada de RAG, embeddings, DB, rede ou segredos. PDFs de entrada e saídas geradas não vão para o Git.

## Goals / Non-Goals

**Goals:**

- Converter cada PDF de `input/books/` em Markdown padronizado por extrator em `output/{book}/{extractor}/document.md`.
- Emitir `report.json` uniforme por execução, com métricas comparáveis entre extratores.
- Permitir comparação manual lado a lado e registrar a decisão em `output/extraction-decision.md`.
- Manter o extrator PDFBox em Java puro (sem framework), reutilizável numa futura integração Java.
- Orquestração trivial via shell: `run_all.sh` e `extract_<tool>.sh`.

**Non-Goals:**

- RAG, embeddings, chunking definitivo, busca, reranking, chat, GraphRAG.
- PostgreSQL, pgvector, SQL de inicialização.
- Clean Architecture definitiva ou qualquer alteração na app Spring Boot existente.
- Pipeline de produção, paralelismo, fila ou cache.
- Score automático de qualidade — a pontuação 0–100 é **manual**.

## Decisions

### D1 — Laboratório na raiz do repositório, não em subpasta própria

A proposal sugeria `devbooks-pdf-extraction-lab/`, mas já estamos dentro do repo `dev-books`, que é o projeto. As pastas `input/`, `output/`, `scripts/` ficam na raiz; o extrator Java vai em `src/main/java`. **Alternativa rejeitada:** subdiretório isolado — adicionaria um repo-no-repo sem ganho, já que esta é a fase 00 do próprio `dev-books`.

### D2 — PDFBox como classe `main` autônoma, executada por Gradle `JavaExec`

Adicionar `org.apache.pdfbox:pdfbox` ao `build.gradle` e uma task `JavaExec` (ex.: `extractPdfBox`) que roda uma `main` framework-free. O script `extract_pdfbox.sh` chama `./gradlew -q extractPdfBox --args "<pdf>"`. **Por quê:** sem Spring, sem montar classpath manual, sem fat-jar. **Alternativa rejeitada:** fat-jar via shadow plugin (mais rápido por arquivo, mas adiciona plugin e passo de build para um lab); `bootRun` (arrastaria o contexto Spring, violando o "sem framework").

### D3 — Cálculo do `report.json` centralizado em um único helper Python

Um helper compartilhado `scripts/lib/make_report.py` lê o `document.md` (e `pages/`) já produzido e calcula métricas + heurísticas de `issues`, gravando `report.json`. **Todos** os scripts o invocam — inclusive o do PDFBox, depois que o Java gera o Markdown. **Por quê:** uma única fonte de verdade para as heurísticas garante métricas comparáveis entre os quatro extratores (comparação justa). **Alternativa rejeitada:** cada extrator calcular o próprio relatório (Java faria o seu, cada script Python o seu) — duplicação e divergência inevitável das métricas, quebrando a comparabilidade.

### D4 — PDFBox/PyMuPDF: Markdown por página; Docling/Marker: Markdown estrutural nativo

O cabeçalho de metadados (`# título`, `<!-- extractor -->`, `<!-- source -->`) é **sempre** injetado. Para PDFBox e PyMuPDF, o `document.md` é montado com `## Page N` + `---` por página, e `pages/page-NNN.md` é emitido. Para Docling e Marker, preserva-se o Markdown estrutural nativo (que é justamente o que queremos avaliar); `pages/` é emitido só se a ferramenta expuser proveniência de página, senão registra-se o issue `no_pages_directory`. **Por quê:** forçar `## Page N` em Docling/Marker destruiria a estrutura que os torna candidatos. O requisito de "separar por página" no spec é o **fallback** para extratores sem estrutura — coerente com extratores por página.

### D5 — Detecção de código/tabela/ruído por heurística textual

`codeBlocksDetected` = contagem de blocos cercados por crases; `tablesDetected` = contagem de tabelas Markdown (linhas com `|` e separador `---`); `possible_header_footer_noise` = mesma linha curta repetida em fração alta de páginas; `possible_broken_code_block` = nº ímpar de cercas ou cerca não fechada. **Por quê:** barato, suficiente para sinalizar problemas na avaliação manual. **Alternativa rejeitada:** parsing AST/linguagem-específico — exagero para um lab.

### D6 — Pacote Java mínimo e plano

Extrator em `santannaf.dev.books.extraction` (ex.: `PdfBoxMarkdownExtractor`), estrutura plana. **Por quê:** projeto pequeno e de validação — a skill `clean-project-structure` favorece estrutura simples quando não há complexidade de domínio real; nenhuma camada Service/Repository/UseCase se justifica aqui.

### D7 — Entradas e saídas fora do Git

`input/books/**` (PDFs) e `output/**` (gerado) entram no `.gitignore`; `.gitkeep` preserva as pastas vazias. **Por quê:** PDFs de livros têm direitos autorais e são grandes; saídas são reproduzíveis.

## Risks / Trade-offs

- **Marker é pesado (modelos de ML, possível download de pesos / uso de GPU)** → documentar instalação e tempo no `README`; permitir rodar extratores individualmente para não bloquear a comparação se Marker não estiver disponível. `run_all.sh` continua mesmo se um extrator falhar (registra `status: "ERROR"`).
- **Dependências Python externas (pymupdf, docling, marker-pdf) podem não estar instaladas** → cada script verifica a ferramenta/venv e falha com mensagem clara e exit code ≠ 0, sem gravar saída parcial.
- **Comparabilidade desigual entre extratores por página e estruturais** → métricas em `report.json` são uniformes (mesmo helper), mas a leitura do score considera a natureza de cada um; isso é explicitado na rubrica de avaliação manual.
- **Heurísticas de `issues` geram falsos positivos/negativos** → são apenas sinais para orientar a revisão humana, não gates automáticos; a decisão final é manual.
- **Overhead do Gradle por arquivo no PDFBox** → aceitável num lab; se incomodar, evoluir para fat-jar (D2, alternativa) numa próxima iteração.

## Migration Plan

Mudança puramente aditiva, sem estado e sem rollback complexo.

1. Adicionar `.gitignore` para `input/books/**` e `output/**`; criar `.gitkeep` nas pastas.
2. Adicionar dependência PDFBox e task `JavaExec` no `build.gradle` (app Spring existente intocada).
3. Implementar `PdfBoxMarkdownExtractor` (Java) e o helper `scripts/lib/make_report.py`.
4. Implementar os scripts dos extratores + `run_all.sh`.
5. Escrever `README.md` da fase (setup do venv, como rodar, como avaliar).

**Rollback:** remover os arquivos do lab e reverter o `build.gradle`; nenhum DB, migração ou serviço afetado.

## Open Questions

- Quais PDFs específicos compõem o conjunto de teste inicial? (usuário coloca em `input/books/`)
- Fixar versões das ferramentas (pymupdf, docling, marker-pdf) para reprodutibilidade, ou usar as mais recentes nesta fase exploratória?
- Docling/Marker devem rodar com OCR habilitado por padrão, ou só quando um livro for detectado como escaneado?
- Vale gerar um índice comparativo agregando os `report.json` (ex.: `output/summary.md`) além do `extraction-decision.md` manual?
