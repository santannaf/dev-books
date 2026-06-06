## ADDED Requirements

### Requirement: Full-text lexical search over chunk text

A busca lexical SHALL recuperar os `kLexical` chunks mais relevantes para a `query` usando **full-text search nativo do Postgres** sobre o texto dos chunks, com a query convertida por **`websearch_to_tsquery`** e o resultado ordenado por **`ts_rank`**. Cada chunk retornado MUST trazer sua referência (`book`, `page`), o texto e o `score` lexical (maior é melhor).

#### Scenario: Termo exato é recuperado

- **WHEN** a `query` contém um identificador exato presente em alguns chunks (p.ex. um nome de classe ou flag)
- **THEN** a busca lexical retorna esses chunks ordenados por `ts_rank` decrescente, com `book`, `page`, texto e `score`

#### Scenario: Consulta usa websearch_to_tsquery, ts_rank e o limite k

- **WHEN** o SQL de full-text é montado para a query
- **THEN** ele usa `websearch_to_tsquery` para gerar a `tsquery`, ordena por `ts_rank` e limita o resultado a `kLexical`, vinculando a query como parâmetro

#### Scenario: Sem correspondência lexical

- **WHEN** nenhum chunk casa com a `tsquery` da busca
- **THEN** a busca lexical retorna uma lista vazia, sem erro

### Requirement: Lexical query input is treated as untrusted

A busca lexical MUST tratar a `query` do usuário como entrada não confiável: o texto SHALL ser passado por parâmetro vinculado a `websearch_to_tsquery`, nunca concatenado no SQL, e entradas livres (aspas, operadores) MUST ser toleradas sem erro de parsing nem injeção.

#### Scenario: Entrada com operadores não quebra a consulta

- **WHEN** a `query` contém aspas, `or` e o operador de negação `-`
- **THEN** `websearch_to_tsquery` interpreta a entrada como busca, sem erro de sintaxe e sem permitir injeção de SQL

### Requirement: Lexical search honors filters

Quando a busca recebe `filters` (p.ex. `book`), a recuperação lexical MUST aplicá-los na consulta full-text antes de retornar os candidatos.

#### Scenario: Filtro por livro

- **WHEN** a busca lexical recebe `filters.book = "livro-x"`
- **THEN** somente chunks cujo `book` é `livro-x` entram no resultado da busca lexical

### Requirement: Lexical search behind a port

A recuperação lexical SHALL ser exposta por uma porta (`LexicalSearchProvider`) em `providers/`, implementada em `dataproviders/repository` e anotada com `@Repository`. O `HybridSearchUseCase` MUST depender apenas da porta, não do mecanismo concreto de full-text.

#### Scenario: Use case não conhece o full-text

- **WHEN** o `HybridSearchUseCase` executa a recuperação lexical
- **THEN** ele chama apenas a porta `LexicalSearchProvider`, sem conhecer `tsvector`, `ts_rank` ou o índice GIN diretamente
