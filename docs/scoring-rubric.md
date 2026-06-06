# Manual Scoring Rubric (Extraction Lab — Proposal 00)

Cada par **(livro, extrator)** recebe uma nota de **0 a 100**, somando seis critérios.
A pontuação é **manual** — o `report.json` só dá sinais; o avaliador decide.

| Critério | Peso | O que avaliar |
| --- | --- | --- |
| Ordem de leitura | 25 | Texto na ordem correta? Sem coluna trocada, rodapé no meio do parágrafo, título depois do conteúdo. |
| Blocos de código | 20 | Indentação, quebras de linha, símbolos e generics preservados? Código separado do texto? |
| Títulos e seções | 20 | Capítulos/subtítulos viraram headings? Ou tudo virou um bloco só? |
| Páginas separadas | 15 | Conteúdo associável à página de origem (quando aplicável ao extrator)? |
| Tabelas e listas | 10 | Tabelas legíveis, colunas associadas? Listas preservadas? |
| Baixo ruído | 10 | Pouco número de página, cabeçalho/rodapé repetido, copyright, caractere estranho? |

**Total possível: 100.**

## Checklist por critério

### 1. Ordem de leitura (25)
- [ ] Sem coluna da direita antes da esquerda
- [ ] Sem rodapé no meio do parágrafo
- [ ] Sem título depois do conteúdo
- [ ] Páginas não misturadas

### 2. Blocos de código (20)
- [ ] Indentação preservada
- [ ] Quebras de linha corretas
- [ ] Código não misturado com texto
- [ ] Símbolos e generics (`<T>`, `&&`, `->`) intactos

### 3. Títulos e seções (20)
- [ ] Capítulos viraram headings
- [ ] Subtítulos preservados
- [ ] Não virou um bloco gigante único

### 4. Tabelas e listas (10)
- [ ] Colunas não misturadas
- [ ] Tabela não virou linhas soltas
- [ ] Valores mantêm associação

### 5. Ruído (10)
- [ ] Sem excesso de número de página
- [ ] Sem cabeçalhos/rodapés repetidos
- [ ] Sem copyright repetido
- [ ] Sem caracteres estranhos / texto duplicado

## Como usar

1. Rode `./scripts/run_all.sh`.
2. Abra `output/{book}/{extractor}/document.md` lado a lado.
3. Consulte `report.json` para sinais (issues, métricas).
4. Pontue cada extrator por livro nesta rubrica.
5. Registre o vencedor em `output/extraction-decision.md`.
