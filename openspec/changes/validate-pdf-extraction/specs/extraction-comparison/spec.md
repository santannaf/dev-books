## ADDED Requirements

### Requirement: Manual scoring rubric

O laboratório SHALL definir uma rubrica de avaliação manual que atribui a cada par (livro, extrator) uma nota de 0 a 100, distribuída em seis critérios com pesos fixos que somam 100: ordem de leitura (25), blocos de código (20), títulos/seções (20), páginas separadas corretamente (15), tabelas/listas (10) e baixo ruído (10).

#### Scenario: Pesos somam 100

- **WHEN** a rubrica é aplicada a um par (livro, extrator)
- **THEN** a soma máxima dos seis critérios é exatamente 100

#### Scenario: Nota por extrator registrada

- **WHEN** um avaliador pontua os quatro extratores para um livro
- **THEN** cada extrator recebe uma nota de 0 a 100 que pode ser comparada diretamente com os demais para aquele livro

### Requirement: Extraction decision record

Ao final da avaliação, o laboratório SHALL produzir `output/extraction-decision.md` que registra, por livro, o extrator vencedor, seu score, o motivo da escolha e observações relevantes.

#### Scenario: Decisão registrada por livro

- **WHEN** todos os extratores de um livro foram pontuados
- **THEN** `extraction-decision.md` contém uma seção para esse livro com o melhor extrator, o score, o motivo e observações

#### Scenario: Cobertura de todos os livros avaliados

- **WHEN** múltiplos livros foram processados e pontuados
- **THEN** `extraction-decision.md` contém uma seção de decisão para cada livro avaliado

### Requirement: Phase outcome questions answered

A avaliação SHALL permitir responder, ao final da fase, se os livros têm boa camada textual, se blocos de código são preservados, se páginas/capítulos são identificáveis, se Docling serve como padrão, se é preciso fallback (Marker/PyMuPDF), se algum livro exige OCR e se o Markdown é bom o suficiente para virar base de RAG.

#### Scenario: Conclusão acionável da fase

- **WHEN** a comparação e o arquivo de decisão estão completos
- **THEN** é possível afirmar qual extrator será o padrão e quais (se algum) servirão de fallback, encerrando a fase de validação antes de iniciar a Proposal 01
