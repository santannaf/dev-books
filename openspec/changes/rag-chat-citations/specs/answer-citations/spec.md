## ADDED Requirements

### Requirement: Track context chunks fed to the model

O sistema SHALL registrar, para cada pergunta, quais chunks recuperados foram colocados no prompt e qual marcador numérico cada um recebeu, preservando `book`, `page` e `score` de origem. Esse registro MUST ser a base para resolver as citações da resposta.

#### Scenario: Marcadores associados aos chunks

- **WHEN** o use case monta o prompt com N trechos
- **THEN** existe um mapa interno que liga cada marcador (`[1]`..`[N]`) ao chunk de origem com seu `book`, `page` e `score`

### Requirement: Resolve cited markers to source chunks

O sistema SHALL identificar os marcadores numéricos que o modelo citou na resposta e MUST mapeá-los de volta para os chunks de origem, produzindo uma lista de citações. Cada citação SHALL conter `book`, `page` e `score`. Marcadores citados que não correspondam a nenhum chunk recuperado MUST ser ignorados.

#### Scenario: Citações casam com chunks reais

- **WHEN** a resposta do modelo cita os marcadores `[1]` e `[3]`
- **THEN** a lista de citações contém exatamente as fontes dos chunks `[1]` e `[3]`, cada uma com `book`, `page` e `score`

#### Scenario: Marcador inexistente é descartado

- **WHEN** a resposta cita um marcador fora do intervalo dos trechos recuperados (ex.: `[9]` quando só há 4 trechos)
- **THEN** esse marcador é ignorado e não gera citação

#### Scenario: Sem marcadores citados

- **WHEN** a resposta do modelo não cita nenhum marcador
- **THEN** a lista de citações fica vazia

### Requirement: Citations returned with the answer

A resposta entregue ao chamador SHALL conter o texto gerado e a lista de citações. Cada citação MUST expor `book`, `page` e `score` para que o usuário possa rastrear a informação até o livro e a página de origem.

#### Scenario: Resposta inclui citações rastreáveis

- **WHEN** o fluxo conclui com sucesso e houve trechos citados
- **THEN** o resultado contém o texto da resposta e, para cada citação, `book`, `page` e `score`

#### Scenario: Resposta sem contexto não traz citações

- **WHEN** o fluxo responde por falta de contexto suficiente
- **THEN** o resultado não contém nenhuma citação
