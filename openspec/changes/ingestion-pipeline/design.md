## Context

A change `extraction-service` já entrega o `document.md` no diretório compartilhado (`shared/markdown/{book}/`) seguindo o formato padronizado (`docs/extraction-format.md`) e o contrato de file-drop (`docs/file-drop-contract.md`), sinalizando conclusão com `status.json` = `DONE` (rename atômico). A change `foundation-postgres-pgvector` provisiona Postgres + pgvector, incluindo a tabela `Document` e o datasource.

Esta change é a **Proposal 2**: transformar o artefato em disco numa fonte de verdade consultável. Ela fica entre a extração (já pronta) e o RAG (chunking/embeddings/busca — fases futuras). O alvo de deploy é Ubuntu + RTX 4090, com Java e Python no mesmo host/volume.

A estrutura Java segue a skill `clean-project-structure`, já estabelecida por `extraction-service`: `entities/ usecases/ providers/ dataproviders/{client/http, filesystem, repository} entrypoint/{controller/api, consumer} config/ exceptions/`. Use cases com `@Named` (jakarta.inject) e ação pública única `execute`; `repository` → `@Repository`; demais dataproviders → `@Component`; controller chama use case, nunca dataprovider; código 100% em inglês.

## Goals / Non-Goals

**Goals:**

- Persistir um `Document` (com páginas) a partir do `document.md` já extraído, no Postgres de `foundation-postgres-pgvector`.
- Ingestão **idempotente**: re-ingerir o mesmo livro substitui o registro anterior, sem duplicar.
- Parsear o formato padronizado do Markdown: cabeçalho de metadados (`# título`, `extractor`, `source`) + corpo por página (`## Page N`).
- Respeitar o contrato de leitura: só ingerir quando `status.json` = `DONE`; erro claro se `DONE` mas `document.md` ausente.
- Gatilho explícito por endpoint (`POST /books/{book}/ingest`) e gatilho automático opcional, controlado por configuração.
- Use case desacoplado de infraestrutura: depende só de portas em `providers/`.

**Non-Goals:**

- Chunking, embeddings, vetores, busca híbrida, reranking, chat.
- Reprocessar/extrair PDF (responsabilidade de `extraction-service`).
- Versionamento histórico de ingestões (substituição simples nesta fase, sem trilha de versões).
- Autenticação/autorização do endpoint (rede local/host único nesta fase).
- Ingestão de Markdown estrutural sem `## Page N` (extratores estruturais) — ver Open Questions.

## Decisions

### D1 — Entidade `Document` + `DocumentPage` parseada do Markdown

`Document` carrega os metadados do livro (`id` UUID, `book`, `sourcePdfPath`, `extractorUsed`, `pageCount`, `markdownPath`, `status`, `createdAt`, `updatedAt`). O corpo do Markdown é parseado em `DocumentPage` (número + conteúdo), persistidas junto ao `Document`. **Por quê:** as fases seguintes (chunking) operam por página/seção; guardar páginas estruturadas evita re-parsear o `.md` depois. Guardamos `markdownPath` (não o conteúdo bruto inteiro na linha do `Document`) para manter a linha enxuta; o conteúdo por página fica em `DocumentPage`. **Alternativa rejeitada:** persistir só o caminho do `.md` sem páginas — adiaria todo o parsing para o chunking e reabriria o arquivo a cada fase.

### D2 — Gatilho: endpoint explícito + automático opcional por configuração

O gatilho primário é `POST /books/{book}/ingest`, que chama `IngestDocumentUseCase` e responde com o estado da ingestão. Adicionalmente, um disparo **automático** após a extração ficar `DONE` é oferecido **atrás de uma flag de configuração** (`devbooks.ingestion.auto-enabled`, default `false`), implementado em `entrypoint/consumer` (observa a conclusão da extração e invoca o **mesmo** use case). **Por quê:** o endpoint dá controle determinístico e testável (curl/integração); o automático melhora o fluxo fim a fim sem acoplar a ingestão ao serviço Python. Ambos convergem para um único use case, então a regra de negócio não se duplica. **Alternativa rejeitada:** só automático — dificulta re-ingestão manual e teste isolado; só manual — exige passo humano sempre. A flag desligada por padrão mantém a fase incremental e segura.

### D3 — Idempotência por `book` (substituição, não upsert de versões)

`book` (nome do PDF sem extensão) é a chave natural de idempotência. Ao ingerir, o use case busca um `Document` existente para aquele `book` via `FindDocumentProvider`; se existir, a persistência **substitui** o `Document` e remove/recria suas páginas; senão, cria. A operação de substituição é **transacional** no dataprovider de repositório. **Por quê:** a extração de um livro é determinística por arquivo; ingerir duas vezes não deve gerar dois `Document`. **Alternativa rejeitada:** chave por `(book, extractorUsed)` — manteria saídas concorrentes de extratores diferentes, fora do escopo (um livro tem um extrator vencedor por extração). **Alternativa rejeitada:** `INSERT ... ON CONFLICT` direto no SQL sem passar pela porta — esconderia a regra de idempotência do use case e violaria a inversão de dependência.

### D4 — Parser do Markdown isolado e testável

O parsing do formato padronizado vive numa unidade dedicada (em `usecases/` como colaborador do use case, ou um componente de domínio puro), sem dependência de framework: recebe o texto do `document.md`, extrai o cabeçalho (título, `extractor`, `source`) e fatia o corpo em páginas por `## Page N`, preservando blocos de código cercados por crases. **Por quê:** o parser é a parte com mais risco de regressão e merece testes de unidade diretos, independentes de banco e HTTP. **Alternativa rejeitada:** parsear dentro do dataprovider de filesystem — misturaria leitura de arquivo com regra de parsing e dificultaria o teste isolado.

### D5 — Portas em `providers/`, infraestrutura em `dataproviders/`

`ReadMarkdownProvider` (lê `document.md` + checa `status.json` = `DONE`) é reuso da ideia já introduzida por `extraction-service`; `SaveDocumentProvider` e `FindDocumentProvider` definem persistência. Implementações: `dataproviders/filesystem/` (`@Component`) para leitura do diretório compartilhado e `dataproviders/repository/postgres/` (`@Repository`) para `Document`/páginas. O use case conhece **só** as portas. **Por quê:** respeita a skill `clean-project-structure` e mantém o use case testável com mocks. **Alternativa rejeitada:** o use case acessar `JdbcTemplate`/`Files` diretamente — quebraria a fronteira e os testes de unidade.

### D6 — Persistência sobre a tabela de `foundation-postgres-pgvector`

O dataprovider de repositório grava na tabela `Document` (e numa tabela de páginas) provisionada por `foundation-postgres-pgvector`, usando o datasource já configurado. Esta change **não** cria datasource nem schema próprio; se a tabela de páginas não existir lá, a migração correspondente é adicionada no escopo da fundação ou como migração desta change conforme o que a fundação já definiu (ver Open Questions). **Por quê:** evita duplicar configuração de banco; mantém uma fonte única de schema. **Alternativa rejeitada:** schema isolado nesta change — divergiria da fundação.

## Risks / Trade-offs

- **`status.json` = `DONE` mas `document.md` ausente/corrompido** → `ReadMarkdownProvider` valida presença e legibilidade; o use case falha com erro claro (`MarkdownNotFoundException`), sem persistir `Document` vazio.
- **Markdown sem `## Page N` (extrator estrutural)** → nesta fase o parser assume o formato por página dos extratores PyMuPDF/Marker conforme `extraction-format.md`; entrada fora do formato gera issue/erro explícito em vez de páginas silenciosamente vazias. Tratamento estrutural fica para fase futura (Open Questions).
- **Re-ingestão concorrente do mesmo `book`** → substituição transacional no repositório; a chave por `book` evita duplicatas, mas duas ingestões simultâneas do mesmo livro devem serializar na transação (último a confirmar vence). Documentar como limitação aceitável.
- **Disparo automático acoplando ingestão à extração** → mantido atrás de flag desligada por padrão; ambos os gatilhos chamam o mesmo use case, então a regra não diverge.
- **Tamanho do `document.md` grande** → páginas persistidas individualmente; evitar carregar o livro inteiro em memória mais de uma vez (ler, parsear em streaming por seção quando viável).
- **Acoplamento de schema com a fundação** → o schema de `Document` é fonte única em `foundation-postgres-pgvector`; mudou lá, ajusta-se o mapeamento aqui.

## Migration Plan

Aditivo; nada do `extraction-service` é alterado.

1. Garantir que `foundation-postgres-pgvector` esteja aplicada (tabela `Document` + datasource disponíveis).
2. Criar `entities/` (`Document`, `DocumentPage`) e as portas em `providers/` (`ReadMarkdownProvider`, `SaveDocumentProvider`, `FindDocumentProvider`).
3. TDD do parser do Markdown e do `IngestDocumentUseCase` (idempotência com portas mockadas) **antes** da implementação.
4. Implementar os dataproviders: filesystem (leitura) e `repository/postgres` (`@Repository`), com teste de persistência via Testcontainers Postgres.
5. Implementar `BookIngestionController` (`POST /books/{book}/ingest`) e, atrás da flag, o consumer de disparo automático.
6. Documentar como ingerir um livro (curl do endpoint) e a flag de auto-ingestão.

**Rollback:** remover as classes desta change (entities/usecases/providers/dataproviders/entrypoint relativos à ingestão) e a flag de configuração; a extração e a fundação permanecem intactas. Nenhum dado destrutivo é exigido para reverter.

## Open Questions

- O schema da tabela de **páginas** (`DocumentPage`) deve viver na migração de `foundation-postgres-pgvector` ou numa migração própria desta change? (depende do que a fundação já definiu para `Document`).
- `POST /books/{book}/ingest` deve responder **síncrono** (ingere e devolve o resultado) ou **assíncrono** (registra e devolve estado)? Proposta inicial: síncrono — a ingestão a partir do `.md` é rápida (sem GPU), diferente da extração.
- Ingestão de Markdown **estrutural** (sem `## Page N`, dos extratores Docling/Marker no modo estrutural): tratar nesta fase ou adiar? Proposta: adiar; assumir formato por página agora.
- Política para `book` cujo `status.json` está `RUNNING`/`FAILED` no momento do `POST /ingest`: rejeitar com erro claro (provável) ou enfileirar?
- Reidratar o `Document.markdownPath` em re-ingestão quando o caminho do diretório compartilhado mudar entre execuções.
