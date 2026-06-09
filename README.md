# DevBooks RAG

RAG sobre livros técnicos de programação (PDF). Este repo é um **monorepo** com dois processos:

- **API Java 25 / Spring Boot 4** (`src/`) — orquestra: recebe o livro, dispara a extração, lê o Markdown.
- **Serviço Python FastAPI** (`extraction-service/`) — extrai `PDF → Markdown` na GPU: **Marker** principal, **PyMuPDF** fallback.

Integração: **HTTP** (assíncrono, job-id) + **diretório compartilhado** (`shared/markdown/`).
Por que separado: Marker usa PyTorch/CUDA — não roda na JVM. GraalVM Native aplica-se só ao lado Java.

## Arquitetura

```text
POST /books/extract {pdfPath}                 (Java :8080)
   └─ RequestBookExtractionUseCase
        └─ TriggerExtractionProvider ──HTTP──▶ POST /extractions          (Python :8000)
                                                  └─ Marker → falha? PyMuPDF
                                                  └─ grava shared/markdown/{book}/
                                                       document.md · report.json · status.json
GET /books/extract/{jobId}                     (Java)
   └─ GetExtractionResultUseCase
        ├─ GetExtractionStatusProvider ─HTTP─▶ GET /extractions/{jobId}    (Python)
        └─ lê document.md  (só quando status.json = DONE)
```

Estrutura Java (skill `clean-project-structure`): `entities/ usecases/ providers/ dataproviders/ entrypoint/ config/ exceptions/`.
Contrato de disco: [`docs/file-drop-contract.md`](docs/file-drop-contract.md).

## Rodar (scripts)

Quatro scripts na raiz. Os `upp_*` carregam `ANTHROPIC_API_KEY`/`OPEN_AI_API_KEY` do `~/.zshrc`
(seguro p/ launch via IDE; **nunca** imprimem o valor):

```bash
./upp_python.sh    # serviço Python (GPU) :8000 — Marker + tradução + embeddings locais (bge-m3)
./upp_java.sh      # API Java :8080 (outro terminal)
./add_books.sh     # ingere PDFs de input/books/ (menor-primeiro): extrai → ingest → chunk
./progress.sh      # monitor AO VIVO (3º terminal, só leitura): estágio por livro + chunks no banco
```

`add_books.sh` roda em janela (`MAX_INFLIGHT=2`): a GPU é serializada só na fase Marker e a tradução
é nuvem, então o Marker de um livro sobrepõe a tradução de outro. Para livros grandes, a
**tradução (Haiku, ~90k tokens/min) é o gargalo**, não a GPU.

**Fatos de runtime (não óbvios pelo código):**
- **Postgres na porta `5433`** (container `devbooks-postgres`), não 5432.
- **Embeddings locais** por padrão (`devbooks.embedding.provider=local`, bge-m3, 1024 dims) — offline.
- O **estágio** (`extracting`/`translating`) no `progress.sh`/heartbeat vem do `status.json`;
  alterações no Python só valem após **reiniciar** `./upp_python.sh`.
- **Resiliência da extração** (change `resilient-chapter-extraction`): se o TOC **sub-segmentar**
  (poucos capítulos para um PDF grande — `UNDER_SEG_MIN_PAGES`/`UNDER_SEG_MAX_CHAPTERS`), o serviço
  cai para o fallback de headings e registra `issue: under_segmentation` no `report.json`. A tradução
  faz **checkpoint por capítulo** em `shared/markdown/{book}/chapters/NN.json` (re-extração reaproveita
  capítulos já traduzidos com o mesmo corpo-fonte), e uma falha pontual num capítulo vira
  `issue: chapter_translation_failed` em vez de derrubar o livro (`status` segue `DONE` com `issues`).

Configuração Java (`application.properties`): `devbooks.extraction.service-base-url=http://localhost:8000`
e `devbooks.extraction.shared-dir=shared/markdown`.

```bash
# disparo manual (alternativa ao add_books.sh)
curl -XPOST localhost:8080/books/extract -H 'content-type: application/json' \
  -d '{"pdfPath":"input/books/Learning_Domain_Driven_Design.pdf"}'
curl localhost:8080/books/extract/<jobId>
```

## Banco de dados (Postgres 16 + pgvector)

O job store e (nas próximas fases) o RAG usam **Postgres + pgvector**. Subir via Docker:

```bash
docker compose up -d        # sobe pgvector/pgvector:pg16 com healthcheck
docker compose down         # para (volume devbooks_pgdata persiste os dados)
```

Conexão externalizada por env (defaults de **desenvolvimento**, sem segredos no repo):
`DB_HOST` (localhost) · `DB_PORT` (5432) · `DB_NAME`/`DB_USER`/`DB_PASSWORD` (devbooks) —
e no compose `POSTGRES_USER`/`POSTGRES_PASSWORD`/`POSTGRES_DB`/`POSTGRES_PORT`.

O schema é versionado com **Flyway** (`src/main/resources/db/migration/`). Spring Boot 4 **não**
autoconfigura o Flyway só pela presença no classpath: a migração é habilitada por um bean explícito
em `config/DatabaseConfig` (`migrate()` na subida). `V1` habilita a extensão `vector` e cria
`extraction_jobs`; `V2` cria `document` + `document_chapter` (ingestão). A app conecta no Postgres
na subida (`./gradlew bootRun`).

## Ingestão (document.md → Postgres)

Depois que um livro é extraído (`document.md` por capítulo, `status.json` = `DONE`), ingerir para o
Postgres como `Document` + `DocumentChapter` (idempotente por livro):

```bash
curl -X POST localhost:8080/books/<livro>/ingest      # 200 com book, extractorUsed, chapterCount
```

Disparo automático após `DONE` (opcional, desligado por padrão): `devbooks.ingestion.auto-enabled=true`.
Diretório de origem: `devbooks.ingestion.shared-dir` (default `shared/markdown`).

## Chunking + embeddings (Document → pgvector)

Depois de ingerido, quebrar o livro em chunks por capítulo e gerar embeddings:

```bash
curl -X POST localhost:8080/books/<livro>/chunk       # 200 com book, chunkCount, embedded
```

Grava na tabela `chunk` (`embedding vector(1024)`, índice HNSW cosine). Blocos de código cercados
nunca são cortados; cada chunk herda heading/página do capítulo.

**Provedor de embeddings (selecionável):** `devbooks.embedding.provider` —
- `local` (**default**): modelo na GPU (**`BAAI/bge-m3`**, 1024 dims) servido pelo serviço Python em
  `POST /embeddings` (offline, sem custo, sem chave). Requer o serviço Python no ar (`service-url`,
  default `http://localhost:8000`).
- `openai`: `text-embedding-3-small` (1536) — exige `OPEN_AI_API_KEY` **e** mudar `dimension=1536` +
  uma migration de `vector(1536)` (a `V5` fixou a coluna em 1024 para o bge-m3).

Config `devbooks.embedding.*`: `provider` (local), `service-url`, `dimension` (1024), `model`
(`BAAI/bge-m3`), `batch-size`; `devbooks.chunking.*` (`maxTokens` 512, `overlapTokens` 64). Trocar de
modelo/dimensão depois de haver dados exige **re-embed** (runbook na migration `V5`).

## Busca híbrida (POST /search)

Recuperação vetorial (KNN cosseno no pgvector) + lexical (full-text PT-BR) fundidas por **RRF** e
reranqueadas por LLM (OpenAI `gpt-4o-mini`, opcional):

```bash
curl -X POST localhost:8080/search -H 'content-type: application/json' \
  -d '{"query":"arquitetura de microsserviços","topK":10,"filters":{"book":"<livro>"}}'
# → [{ chunkId, book, page, score, text }, ...]
```

Config `devbooks.search.*`: `kVector`/`kLexical` (50), `rrfK` (60), `rerankTopN` (20),
`rerankEnabled` (true), `rerankModel` (`gpt-4o-mini`), `topKDefault` (10), `topKMax`. O rerank é
opcional: se desligado/indisponível, cai para a ordem do RRF. Migration V4 cria o índice GIN de
full-text. Reusa `OPEN_AI_API_KEY`.

**Recuperação multi-intent (opt-in, change `multi-intent-retrieval`):** perguntas que misturam um
conceito + um domínio específico (ex.: *"seguindo DDD, como construir uma API de ordens em renda
variável?"*) falham na busca single-query — o intent dominante (Spring/finanças) enterra o secundário
(o livro de DDD). Com `devbooks.search.multiQueryEnabled=true`, a pergunta é **decomposta** em
sub-queries por intent (LLM barato, Anthropic `claude-haiku-4-5` — não usa OpenAI), cada uma roda a busca híbrida, os rankings são
fundidos por **RRF** e o top-K final é selecionado por **MMR** (diversidade) — assim ambos os intents
entram. Config: `multiQueryEnabled` (default **false**), `maxSubQueries` (3), `mmrLambda` (0.6,
relevância × diversidade). Desabilitado ou em falha de decomposição → cai para a busca single-query
atual (sem custo extra). Vale para `/search` e `/chat`.

## Chat RAG com citações (POST /chat)

Pergunta → recupera contexto pela busca híbrida → Claude (Anthropic) responde **apoiado só nos
trechos**, com **citações rastreáveis** (`[n]` → livro/página/score). Sem contexto suficiente,
responde honestamente que não sabe (sem alucinar):

```bash
export ANTHROPIC_API_KEY=sk-ant-...                     # chave da Anthropic (só via env)
curl -X POST localhost:8080/chat -H 'content-type: application/json' \
  -d '{"question":"O que é um agregado em DDD?","conversationId":"opcional"}'
# → { answer, conversationId, insufficientContext, citations:[{ marker, book, page, score }] }
```

Cliente via `RestClient` em `POST /v1/messages` (sem SDK), headers `x-api-key` + `anthropic-version`.
Config `devbooks.anthropic.*`: `model` (default `claude-opus-4-8`; `claude-sonnet-4-6` p/ custo),
`maxTokens` (1024), `version` (`2023-06-01`), `connectTimeoutMs`/`readTimeoutMs`, `contextTopK` (8).
Falha da API Anthropic → `502` sem vazar a chave; pergunta vazia → `400`.

## Persistência de conversas (GET /conversations)

O chat **deixou de ser stateless**: cada turno de `/chat` e `/chat/stream` é gravado de forma durável
no Postgres (migration **V7**: tabelas `conversation` e `chat_message`, citações em `JSONB`). O
`conversationId` (UUID cunhado no cliente, ecoado nas respostas) agora **sobrevive a reinícios e ao
fechamento da janela/app**. O streaming grava **só no `done` bem-sucedido** (nunca turnos
parciais/abortados); o turno "não sei" (contexto insuficiente) também é registrado.

```bash
curl localhost:8080/conversations                        # lista (keyset): { conversations:[{ conversationId, title, updatedAt }], nextCursor }
curl 'localhost:8080/conversations?cursor=<c>&limit=20'  # próxima página por seek (sem OFFSET)
curl localhost:8080/conversations/<conversationId>       # 200 { conversationId, title, messages:[{ role, content, citations, insufficientContext, createdAt }] } | 404
```

Listagem por **keyset-pagination** em `(updated_at DESC, id DESC)` com cursor opaco (Base64) —
conversas ativas sobem na lista; o título é derivado da 1ª pergunta (truncado). App **local
single-user**: sem auth nem escopo por usuário (non-goal). Camadas (clean-project-structure): port
`ConversationStoreProvider` + `dataproviders/repository/postgres` (Spring Data JDBC), use cases
`SaveChatTurnUseCase`/`ListConversationsUseCase`/`GetConversationUseCase`, `ConversationController`.

## UI web de chat + streaming (POST /chat/stream)

Interface de chat em **HTML/CSS/JS puro** (sem framework/build/npm) servida pelo próprio Spring a
partir de `src/main/resources/static/` — **mesma origem**, sem CORS. Suba a app e abra:

```bash
export ANTHROPIC_API_KEY=sk-ant-...
./gradlew bootRun          # requer Postgres (docker compose up -d)
# abra http://localhost:8080/  → faça perguntas em PT-BR; a resposta chega token a token
```

A resposta é transmitida por **SSE** (`POST /chat/stream`): eventos `token` (delta) → `citations`
→ `done`; `error` terminal em falha após o início. O backend consome o streaming da Anthropic via
JDK `HttpClient` (o `RestClient` bufferizante segue só no `/chat` não-streaming) numa virtual thread
(`SseEmitter`); as citações são mapeadas sobre o texto completo e enviadas no frame `citations`. A
chave fica **só no servidor**. A UI faz render de Markdown seguro (escape-first, XSS impossível),
painel de citações clicável (`[n]` ↔ fonte), histórico multi-turno **durável no servidor** (recarrega
ao reabrir; botão **Conversas** lista e reabre conversas anteriores) e estados honestos (resposta /
"não sei" / erro com "Tentar novamente" / "Parar"). Testes puros do front em
`http://localhost:8080/tests.html`. Hospedar a UI em outra origem é possível adicionando um bean CORS
(documentado no design da change `chat-web-ui`).

## Resumo de livro pelo chat ("resuma o livro X")

Sumarização do **livro inteiro** não tem endpoint nem UI próprios — a entrada é a **mesma** do chat
(`/chat` e `/chat/stream`). Basta **pedir**: quando a mensagem pede para resumir um livro/os capítulos
(ex.: "resuma cada capítulo de Domain-Driven Design"), o `AnswerQuestionUseCase` detecta a intenção,
resolve qual livro ingerido foi citado e roteia para a sumarização **estrutural** — percorre
`document_chapter` em ordem e resume **cada** capítulo a partir do seu próprio conteúdo (**map**) +
uma síntese geral (**reduce**), cobrindo **100% dos capítulos**. Isso difere do RAG por similaridade
top-K do chat normal, que não cobriria todos os capítulos numa meta-pergunta de "resuma tudo". Para
**perguntas pontuais**, o mesmo chat segue fazendo RAG com citações.

```bash
export ANTHROPIC_API_KEY=sk-ant-...
curl -X POST localhost:8080/chat -H 'content-type: application/json' \
  -d '{"question":"resuma cada capítulo do livro <livro>"}'
# → a resposta traz a visão geral + um bloco por capítulo, em Markdown (o /chat/stream entrega o mesmo via SSE)
```

Se o livro não for identificado, o chat responde honestamente pedindo o nome e **lista os livros
disponíveis** — sem alucinar. Capítulo sem conteúdo é marcado como "sem conteúdo suficiente".

**Cache e custo (idempotente):** os resumos são cacheados em Postgres por livro/capítulo (tabelas
`chapter_summary` e `book_summary`), invalidados por **hash do conteúdo** (re-ingerir o livro
recomputa). O 1º pedido faz **~1 chamada LLM por capítulo** (concorrência limitada, default 4 em
paralelo) + 1 de síntese; pedidos seguintes vêm do cache. Capítulos muito grandes são resumidos **por
partes + re-síntese (fold)**, sem truncar silenciosamente. Usa a `ANTHROPIC_API_KEY` e o mesmo modelo
de `devbooks.anthropic.model`. Config `devbooks.summarization.*`: `concurrency` (4),
`min-chapter-tokens`, `map-max-tokens`, `fold-part-tokens`.

## App desktop (Electron)

A **mesma UI** acima, numa janela nativa do Ubuntu (estilo Spotify), com ícone e entrada no menu de
aplicativos. O shell vive em [`desktop/`](desktop/) e **carrega a URL viva** `http://localhost:8080/`
— não reembala os estáticos, então `src/main/resources/static/` continua sendo a fonte única (mexeu,
reabriu, refletiu). O app **pressupõe os backends já rodando** e **nunca** os inicia/encerra: faz
health-check de `:8080` e mostra uma tela de espera com "tentar novamente" enquanto a API não responde,
carregando a UI sozinho assim que ela sobe. Janela segura por padrão (`contextIsolation`, sem
`nodeIntegration`, navegação travada em `localhost` — links externos vão ao navegador do sistema) e
tamanho/posição persistidos entre sessões. Nenhuma chave fica no pacote (a `ANTHROPIC_API_KEY` segue só
no servidor).

**Pré-requisito**: Node.js + npm (toolchain isolada em `desktop/`; **não** afeta o build Gradle nem a
filosofia "frontend sem build" — o `package.json` é só do shell).

```bash
# 1) suba os backends como de costume (outros terminais)
./upp_java.sh        # API Java :8080 (serve a UI)
./upp_python.sh      # serviço Python :8000 (opcional p/ abrir; necessário p/ usar de fato)

# 2) app desktop
cd desktop
npm install          # baixa Electron + electron-builder (uma vez)
npm start            # modo dev: abre a janela apontando p/ http://localhost:8080
npm run dist         # gera instalável Linux x64 em desktop/dist/ (AppImage + .deb)
```

A URL é configurável por env: `DEVBOOKS_URL=http://localhost:8080 npm start`. O ícone é gerado por
`desktop/build/make_icon.py` (regenere após mudar a identidade visual). Detalhes em
`openspec/changes/desktop-app-electron/`.

**Visual de terminal (frameless, sólido)**: a janela é **sem moldura** e de **tamanho fixo**
(travada, `resizable:false` — sem reflow ao redimensionar; clampa ao monitor e centra na 1ª abertura,
posição persistida). A janela tem um **leve respiro de transparência** (vê o desktop suavemente atrás) — ajuste no
`GLASS_ALPHA` do `main.js` (`0.9` = ~10% transparente; menor = mais). O gatilho dos erros de
shared-image do GPU (`SharedImageManager ... non-existent mailbox`) **não** era a transparência em si,
e sim **transparência + `box-shadow` grande** nos painéis — por isso os painéis usam só borda (sem
sombra). Sempre com **GPU nativa** (`npm start`): render por software (`--disable-gpu`) também
*reintroduz* esses erros, então não desligue a GPU. Sem barra nativa: **arraste pela `.topbar`**, controles `– ✕` no canto
superior direito, **Ctrl+W/Ctrl+Q** fecham e **Ctrl+M** minimiza. Em **dev** o app limpa o cache HTTP
no start (a UI local muda com frequência e a janela não tem "hard reload"); o app empacotado mantém o
cache. A conversa e o painel de fontes ficam em painéis com borda leve (`--border`), superfície quase
sólida e elevação suave; a conversa + barra de input formam uma coluna (`--reading-w`) — ajuste
em `src/main/resources/static/styles.css`.

> **Sandbox em dev**: rodando solto no Ubuntu 24+/26, o Chromium aborta porque o `chrome-sandbox` do
> `node_modules` não é setuid root e o AppArmor restringe user namespaces
> (`kernel.apparmor_restrict_unprivileged_userns=1`). Por isso o script `npm start` já passa o flag na
> linha de comando (`electron --no-sandbox .`) — o helper setuid é lançado antes do `main.js`, então o
> flag precisa estar no launch. Se preferir **manter o sandbox em dev**, em vez disso ajuste o helper
> (reverte a cada `npm install`): `sudo chown root:root node_modules/electron/dist/chrome-sandbox &&
> sudo chmod 4755 node_modules/electron/dist/chrome-sandbox` e rode `electron .`. O app empacotado
> (`.deb`/AppImage) **não** usa o script `start`: traz seu próprio `chrome-sandbox` setuid + perfil
> AppArmor e mantém o sandbox ligado — recomendado o `.deb` no Ubuntu 26
> (`sudo dpkg -i dist/devbooks-desktop_1.0.0_amd64.deb`).

## Testes

```bash
./gradlew test                                                   # API Java (use cases, dataproviders, controller, integração Postgres via Testcontainers)
cd extraction-service && PYTHONPATH=. ../.venv/bin/python -m unittest discover -s tests   # serviço Python
```

Os testes de integração do banco usam **Testcontainers** (`pgvector/pgvector:pg16`), pois o H2 não
suporta pgvector — exigem **Docker** disponível.

## Roadmap

- **P00 — validação de extração** (✅ feito): lab comparou extratores; decisão **Marker + PyMuPDF**. Ver `openspec/changes/validate-pdf-extraction/` e o lab em `scripts/`.
- **P01 — extraction-service** (este): serviço Python + API Java orquestradora.
- **Próximas** (já propostas em `openspec/changes/`, aplicar nesta ordem):
  1. `foundation-postgres-pgvector` — Postgres + pgvector + Flyway; job store → Postgres
  2. `ingestion-pipeline` — `document.md` → `Document` no Postgres (idempotente)
  3. `chunking-embeddings` — chunking + embeddings (modelo dedicado) no pgvector
  4. `hybrid-search-rerank` — busca vetorial + lexical + RRF + rerank
  5. `rag-chat-citations` — chat RAG com Claude e citações

Cada uma tem `proposal.md` / `design.md` / `specs/` / `tasks.md`. Implementar com `/opsx:apply <nome>`.

> O lab da fase 00 (`scripts/`, `output/`) permanece para comparação manual; mantém só `marker` e `pymupdf`.
