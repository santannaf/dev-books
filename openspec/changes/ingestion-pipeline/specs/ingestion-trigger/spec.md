## ADDED Requirements

### Requirement: Ingest book endpoint

A API Java SHALL expor `POST /books/{book}/ingest` que invoca a ingestão do livro `{book}` e responde com o estado resultante. Em sucesso, MUST responder `200` com `book`, `extractorUsed` e `pageCount`. O endpoint MUST chamar o use case de ingestão, nunca um dataprovider diretamente.

#### Scenario: Ingestão bem-sucedida

- **WHEN** chega `POST /books/Effective_Java/ingest` e o `status.json` do livro está `DONE`
- **THEN** a API ingere o livro e responde `200` com `book = Effective_Java`, `extractorUsed` e `pageCount`

#### Scenario: Re-ingestão pelo endpoint

- **WHEN** o mesmo livro é ingerido duas vezes pelo endpoint
- **THEN** ambas as chamadas respondem `200` e continua existindo exatamente um `Document` para aquele livro

### Requirement: Reject ingestion when extraction is not DONE

O endpoint de ingestão MUST recusar a ingestão quando a extração do livro não estiver concluída. Quando o `status.json` indicar `RUNNING` ou `FAILED`, ou quando não existir resultado de extração para o livro, a API MUST responder com erro (não `200`) e nenhum `Document` é persistido.

#### Scenario: Extração ainda em andamento

- **WHEN** chega `POST /books/{book}/ingest` mas o `status.json` do livro indica `RUNNING`
- **THEN** a API responde com erro indicando que a extração não concluiu e nenhum `Document` é persistido

#### Scenario: Livro sem extração

- **WHEN** chega `POST /books/{book}/ingest` para um livro que não tem diretório em `shared/markdown/`
- **THEN** a API responde com erro de livro não encontrado e nenhum `Document` é persistido

### Requirement: Optional automatic ingestion after DONE

O sistema SHALL oferecer disparo automático da ingestão após a extração de um livro sinalizar `DONE`, controlado por uma flag de configuração desligada por padrão. Quando habilitado, o disparo automático MUST invocar o mesmo use case de ingestão usado pelo endpoint, sem duplicar a regra de negócio.

#### Scenario: Auto-ingestão desabilitada por padrão

- **WHEN** a flag de auto-ingestão está desligada (default) e uma extração sinaliza `DONE`
- **THEN** nenhuma ingestão automática ocorre; a ingestão só acontece via `POST /books/{book}/ingest`

#### Scenario: Auto-ingestão habilitada

- **WHEN** a flag de auto-ingestão está ligada e uma extração de `Effective_Java` sinaliza `DONE`
- **THEN** o sistema dispara a ingestão de `Effective_Java` invocando o mesmo use case do endpoint, resultando em um `Document` persistido
