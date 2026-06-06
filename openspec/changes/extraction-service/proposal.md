## Why

A fase 00 (lab) provou que **Marker** extrai melhor código/tabelas (cerca em ` ``` ` e preserva quebras) e **PyMuPDF** é o fallback rápido e leve. Marker depende de PyTorch/CUDA — não roda na JVM (GraalPy não suporta torch). Logo, a arquitetura oficial separa responsabilidades: um **serviço Python (GPU)** faz a extração; a **API Java 25** orquestra. Esta mudança constrói essa fronteira, substituindo os scripts do lab por um serviço real consumível pelo pipeline de RAG das próximas fases.

## What Changes

- Criar o **serviço de extração em Python (FastAPI)** com API **assíncrona** (job-id): recebe o caminho de um PDF, extrai com **Marker** (principal) e cai para **PyMuPDF** (fallback) em caso de falha, e grava o resultado num **diretório compartilhado** (`shared/markdown/{book}/`).
- Definir o **contrato de artefato em disco** (file-drop): `document.md`, `report.json` e `status.json` por livro, lidos pela API Java.
- Criar a **API de orquestração em Java 25 / Spring Boot 4** seguindo `clean-project-structure` (entities/usecases/providers/dataproviders/entrypoint/config/exceptions): dispara a extração no serviço Python, acompanha o job e lê o Markdown do diretório compartilhado.
- Java↔Python via **HTTP**; o PDF chega ao serviço por **caminho em volume compartilhado** (não upload).
- **Remover** o que não faz parte da decisão: extrator PDFBox (Java) e Docling já foram retirados; o lab passa a manter apenas `marker` e `pymupdf`.
- **Fora desta fase:** Postgres, pgvector, embeddings, chunking, busca, chat. Sem banco — estado de job em memória, trocável por persistência depois.

## Capabilities

### New Capabilities

- `pdf-extraction-service`: serviço Python FastAPI com API assíncrona de extração — `POST /extractions` (dispara job, retorna `jobId`), `GET /extractions/{jobId}` (status), executa Marker com fallback PyMuPDF, grava o resultado no diretório compartilhado.
- `extraction-artifact-contract`: contrato de file-drop no diretório compartilhado — layout `shared/markdown/{book}/` com `document.md`, `report.json` e `status.json` (estados `RUNNING`/`DONE`/`FAILED`, mais `extractorUsed`), fronteira única entre Python e Java.
- `extraction-orchestration`: API Java 25 / Spring Boot 4 que recebe `POST /books/extract` (caminho do PDF), dispara a extração no serviço Python, registra o job, expõe `GET /books/extract/{jobId}` e devolve o Markdown lido do diretório compartilhado.

### Modified Capabilities

<!-- Nenhuma. A mudança validate-pdf-extraction (lab) é uma fase separada; aqui só removemos do lab os extratores não escolhidos (impacto), sem alterar requisitos de spec existentes. -->

## Impact

- **Novo serviço Python** em `extraction-service/` (FastAPI + Marker/PyMuPDF, GPU/CUDA). Reaproveita o formato Markdown e o `report.json` do lab.
- **API Java** em `src/main/java/santannaf/dev/books/` reorganizada para Clean Architecture; novas dependências: `spring-boot-starter-web`, `jakarta.inject:jakarta.inject-api:2.0.1` (use cases via `@Named`).
- **Diretório compartilhado** `shared/markdown/` (gitignored) como ponto de integração Java↔Python.
- **Removido**: extrator PDFBox (classes Java + task Gradle + dep `pdfbox`), Docling (script + modelos HF). Marker/PyMuPDF mantidos.
- **Deploy alvo**: Ubuntu + RTX 4090 (CUDA), Java e Python no mesmo host/volume. Sem segredos, sem banco nesta fase.
