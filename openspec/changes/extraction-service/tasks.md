## 1. Scaffolding e contrato

- [x] 1.1 Criar `extraction-service/` (app/, extractors/, pyproject.toml) e `shared/markdown/` (gitignored)
- [x] 1.2 Documentar o contrato de file-drop (`document.md`, `report.json`, `status.json`; estados RUNNING/DONE/FAILED; rename atômico) como referência única
- [x] 1.3 Adicionar `spring-boot-starter-web` e `jakarta.inject:jakarta.inject-api:2.0.1` ao `build.gradle`

## 2. Serviço Python — extratores (reaproveita o lab)

- [x] 2.1 Mover/adaptar `markdown_format.py` (ex-`md_common.py`) e `report.py` (ex-`make_report.py`) para `extraction-service/app/`
- [x] 2.2 Escrever teste do fallback: dado Marker que lança erro, o orquestrador usa PyMuPDF e marca `extractorUsed=pymupdf` (TDD)
- [x] 2.3 Implementar `marker_extractor.py` (modelos quentes, CUDA) e `pymupdf_extractor.py` atrás de uma interface comum
- [x] 2.4 Implementar a estratégia Marker→PyMuPDF + escrita de `document.md`/`report.json`/`status.json` (status atômico via tmp+rename)

## 3. Serviço Python — API assíncrona

- [x] 3.1 Escrever teste de API (TestClient): `POST /extractions` retorna 202+jobId; `GET /extractions/{id}` retorna RUNNING→DONE; 404 para job inexistente (TDD)
- [x] 3.2 Implementar FastAPI: `POST /extractions` (background task), `GET /extractions/{jobId}`
- [x] 3.3 Validação do `pdfPath` (existe + sob diretório permitido; rejeita travessia) → 400
- [x] 3.4 Carregar modelos do Marker na subida (lifespan) e serializar GPU (semáforo, 1 job por vez)

## 4. Java — base Clean Architecture

- [x] 4.1 Criar pacotes `entities/ usecases/ providers/ dataproviders/{client/http,filesystem,repository/memory} entrypoint/controller/api config/ exceptions/`
- [x] 4.2 `entities/`: `ExtractionJob`, `ExtractionStatus` (enum RUNNING/DONE/FAILED), `ExtractorName` (enum MARKER/PYMUPDF)
- [x] 4.3 `exceptions/`: `BusinessException`, `ExtractionFailedException`, `MarkdownNotFoundException`
- [x] 4.4 `config/`: `ExtractionProperties` (base URL do serviço, diretório compartilhado, polling/timeout) e `HttpClientConfig` (`RestClient`)

## 5. Java — portas (providers)

- [x] 5.1 `TriggerExtractionProvider` (dispara extração no serviço Python, retorna jobId remoto)
- [x] 5.2 `GetExtractionStatusProvider` (consulta status do serviço Python)
- [x] 5.3 `ReadMarkdownProvider` (lê `document.md` do diretório compartilhado)
- [x] 5.4 `SaveExtractionJobProvider` / `FindExtractionJobProvider` (armazenamento do job)

## 6. Java — dataproviders + testes

- [x] 6.1 Escrever teste do `ExtractionServiceHttpDataProvider` com servidor HTTP stub (dispara/consulta) (TDD)
- [x] 6.2 Implementar `dataproviders/client/http/ExtractionServiceHttpDataProvider` (`@Service`) — `RestClient`, implementa Trigger + GetStatus
- [x] 6.3 Implementar `dataproviders/filesystem/SharedDirMarkdownDataProvider` (`@Component`) — lê o `.md`; erro claro se ausente apesar de DONE
- [x] 6.4 Implementar `dataproviders/repository/memory/InMemoryExtractionJobDataProvider` (`@Component`) — `ConcurrentHashMap`, implementa Save/Find

## 7. Java — use cases (TDD)

- [x] 7.1 Escrever teste de `RequestBookExtractionUseCase` (mock das portas): valida path, dispara, registra job, retorna jobId (TDD)
- [x] 7.2 Implementar `RequestBookExtractionUseCase` (`@Named`)
- [x] 7.3 Escrever teste de `GetExtractionResultUseCase`: RUNNING não lê md; DONE lê md; DONE sem md → erro (TDD)
- [x] 7.4 Implementar `GetExtractionResultUseCase` (`@Named`)

## 8. Java — entrypoint

- [x] 8.1 Escrever teste de `ExtractionController` (MockMvc): `POST /books/extract` → 202+jobId; `GET /books/extract/{id}` → status; 400 sem pdfPath (TDD)
- [x] 8.2 Implementar `entrypoint/controller/api/ExtractionController` (chama use cases, converte request/response)

## 9. Integração, docs e validação fim a fim

- [x] 9.1 `README` do `extraction-service` (setup CUDA, `uvicorn`, env do diretório compartilhado) e atualização do README raiz (subir os dois)
- [x] 9.2 Atualizar `.gitignore` (`shared/markdown/**`) e remover do lab referências aos extratores descartados
- [ ] 9.3 (Usuário, na 4090) subir serviço + API e validar fim a fim com um livro real: `POST /books/extract` → polling → `document.md` no diretório compartilhado
- [ ] 9.4 Conferir fallback: simular falha do Marker e verificar `extractorUsed=pymupdf` no `status.json` (lógica já coberta por teste unitário em `test_service.py`)
