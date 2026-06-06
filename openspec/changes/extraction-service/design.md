## Context

Após o lab (fase 00), a decisão é: **Marker** (principal) + **PyMuPDF** (fallback), serviço Python na GPU, **API Java 25 / Spring Boot 4** como orquestrador. Marker usa PyTorch/CUDA — inviável embutir na JVM (GraalPy não roda torch). Deploy alvo: Ubuntu + Ryzen 9950X3D + RTX 4090, Java e Python no mesmo host e volume.

Restrições desta fase: sem Postgres/pgvector, sem embeddings, sem chat. Integração Java↔Python por **HTTP + diretório compartilhado**. Decisões do usuário: execução **assíncrona** (job-id), PDF por **caminho compartilhado** (não upload), conduzir via **openspec**.

A estrutura Java segue a skill `clean-project-structure` (entities/usecases/providers/dataproviders/entrypoint/config/exceptions; use cases com `@Named`; dataprovider HTTP com `@Service`; código em inglês).

## Goals / Non-Goals

**Goals:**

- Serviço Python FastAPI assíncrono: `POST /extractions` → `jobId`; `GET /extractions/{jobId}` → status; Marker com fallback PyMuPDF; grava `document.md`/`report.json`/`status.json` no diretório compartilhado.
- API Java orquestra o ciclo do job (dispara → acompanha → lê o `.md`) e expõe `POST /books/extract` + `GET /books/extract/{jobId}`.
- Contrato de file-drop estável e único entre as duas partes.
- Marker usa CUDA na 4090; modelos carregados uma vez.

**Non-Goals:**

- Banco de dados, pgvector, embeddings, chunking, busca, reranking, chat.
- Autenticação entre Java e Python (rede local/host único nesta fase).
- Upload multipart, escalonamento multi-GPU, fila distribuída.
- UI.

## Decisions

### D1 — API assíncrona com job-id

`POST /extractions` registra o job, dispara o trabalho em background e responde `202` com `jobId`. `GET /extractions/{jobId}` devolve `RUNNING`/`DONE`/`FAILED`. **Por quê:** Marker em livro grande leva minutos mesmo na 4090; segurar a conexão HTTP é frágil. **Alternativa rejeitada:** síncrono (mais simples, mas timeouts/conexões presas em livros longos).

### D2 — File-drop no diretório compartilhado como fronteira

O serviço grava `shared/markdown/{book}/document.md`, `report.json` e `status.json`. O Java lê esses arquivos. `status.json` é o **sinal de conclusão**: o serviço escreve `document.md` primeiro e só então marca `status: DONE` (escrita do status por arquivo temporário + rename atômico). **Por quê:** desacopla os processos, sobrevive a restart, evita corpos HTTP gigantes, e o artefato em disco já é o que as próximas fases (chunking) vão consumir. **Alternativa rejeitada:** devolver o Markdown no corpo HTTP (acopla, ruim para arquivos grandes).

### D3 — Fallback Marker→PyMuPDF dentro do serviço Python

O serviço tenta Marker; se falhar, usa PyMuPDF; `status.json.extractorUsed` registra qual venceu. **Por quê:** coesão (a extração e sua estratégia de fallback vivem juntas) e um único job assíncrono. O Java orquestra o **ciclo de vida** do job, não a escolha do extrator. **Alternativa rejeitada:** fallback no Java com dois providers — exigiria coordenar dois jobs assíncronos e duplicar polling. Extensão futura: parâmetro opcional `only=marker|pymupdf` para forçar um extrator.

### D4 — PDF por caminho em volume compartilhado

`POST /extractions` recebe `{ "pdfPath": "...", ... }`; o serviço lê do volume comum. **Por quê:** Java e Python no mesmo host/volume (4090); evita trafegar PDFs de 20MB+. O serviço **valida** que o caminho está sob o diretório de entrada permitido (anti path traversal). **Alternativa rejeitada:** upload multipart — necessário só se as partes ficarem em hosts/containers separados; adiável.

### D5 — Java em Clean Architecture; job store em memória

Use cases (`RequestBookExtractionUseCase`, `GetExtractionResultUseCase`) com `@Named`. Estado do job num provider com implementação **em memória** (`ConcurrentHashMap`), atrás de uma porta — trocável por Postgres na fase seguinte sem tocar nos use cases. **Por quê:** sem banco nesta fase; respeita a inversão de dependência da skill.

### D6 — HTTP via RestClient; configuração externalizada

`dataproviders/client/http/ExtractionServiceHttpDataProvider` (`@Service`) implementa as portas de disparo e consulta de status, usando `RestClient`. `config/ExtractionProperties` traz a base URL do serviço, o caminho do diretório compartilhado e os parâmetros de polling/timeout.

### D7 — Serviço Python reaproveita o lab e mantém modelos quentes

`extraction-service/app/` reusa o formato Markdown (`markdown_format.py`, herdado de `md_common.py`) e o `report.json` (`make_report.py`). Os modelos do Marker são carregados **uma vez** na subida do serviço e reusados; o processamento na GPU é **serializado** (um job por vez via semáforo) para não estourar a VRAM. **Por quê:** recarregar modelo por request é caro; concorrência sem limite na GPU quebra.

## Risks / Trade-offs

- **Marker lento / VRAM** → modelos quentes na subida; concorrência de GPU limitada a 1 (semáforo/fila); `report.json` expõe páginas vazias (sinal de OCR).
- **Race de leitura no diretório compartilhado** → `status.json` (rename atômico) é o único sinal de "pronto"; Java nunca lê `document.md` antes de `status: DONE`.
- **Estado do job em memória perdido em restart do Java** → aceitável nesta fase; o `status.json` em disco permite reconstruir/reconsultar; documentar limitação.
- **Caminho de PDF não confiável** → validar prefixo do diretório permitido; rejeitar traversal (`..`).
- **Acoplamento de versão do contrato** → `extraction-artifact-contract` é a spec única; mudou o layout, muda os dois lados.

## Migration Plan

Aditivo; o lab continua funcionando como fallback manual durante a transição.

1. Criar `extraction-service/` (FastAPI + extractors + contrato de file-drop) e seus testes.
2. Reorganizar o Java para Clean Architecture; adicionar `spring-boot-starter-web` e `jakarta.inject`.
3. Implementar portas, dataproviders (HTTP + filesystem + job store em memória), use cases, controller — TDD primeiro.
4. `shared/markdown/` no `.gitignore`; documentar como subir os dois (`uvicorn` + `bootRun`/nativo).
5. Validar fim a fim com um livro real na 4090 (usuário executa).

**Rollback:** remover `extraction-service/` e reverter o `build.gradle`/pacotes Java; o lab (`scripts/`) permanece intacto.

## Open Questions

- Limite de concorrência de GPU = 1 nesta fase; vale uma fila configurável depois?
- Manter os modelos do Marker sempre quentes (consome VRAM ociosa) ou carregar sob demanda?
- Política de limpeza de `shared/markdown/` (TTL? por job?).
- `GET /books/extract/{jobId}` deve devolver o conteúdo do Markdown inline ou só o caminho + metadados? (provável: caminho + status; conteúdo sob `?include=content`).
