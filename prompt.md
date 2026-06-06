# Prompt — iniciar sessão no Ubuntu (RTX 4090)

Copie o bloco abaixo e cole numa **nova sessão do Claude Code**, já dentro do repositório
clonado no Ubuntu. Ele dá o contexto da Proposal 01 (extraction-service) e o passo a passo
para rodar e validar tudo fim a fim na GPU.

---

```text
Contexto: projeto DevBooks RAG, monorepo recém-clonado do GitHub. Estou no Ubuntu com
Ryzen 9 9950X3D, RTX 4090 (24GB VRAM), 64GB RAM. Quero rodar e validar fim a fim a
Proposal 01 (extraction-service), que já está implementada e foi desenvolvida num Mac.

Arquitetura (já no repo):
- API Java 25 / Spring Boot 4 em src/ (Clean Architecture: entities/usecases/providers/
  dataproviders/entrypoint/config/exceptions). Orquestra: POST /books/extract {pdfPath} ->
  202+jobId; GET /books/extract/{jobId} -> status; lê o .md só quando status.json=DONE.
- Serviço Python FastAPI em extraction-service/ : POST /extractions -> 202+jobId,
  GET /extractions/{jobId}. Marker (principal, GPU) com fallback PyMuPDF. Grava
  shared/markdown/{book}/ com document.md + report.json + status.json (rename atômico).
- Contrato de integração: docs/file-drop-contract.md. Decisões: openspec/changes/extraction-service/.

O que NÃO está no repo (precisa instalar/baixar aqui): venv Python, torch CUDA, modelos do
Marker/surya (~5GB, baixam na 1ª execução), PDFs de teste.

Tarefas (peça confirmação antes de comandos pesados; eu rodo gradle/instalação):
1. Checar ambiente: `nvidia-smi` (driver/CUDA), `java -version` (precisa Java 25),
   python disponível (use 3.11/3.12/3.13 — NÃO 3.14, torch não tem wheel p/ 3.14), `uv` se houver.
2. Criar venv: `python3.13 -m venv .venv && source .venv/bin/activate`.
   Instalar: `pip install marker-pdf pymupdf fastapi uvicorn` (no Linux o torch default já é CUDA).
   Validar GPU: `python -c "import torch; print(torch.cuda.is_available())"` deve dar True.
   Nota: no Linux os modelos do surya/marker vão p/ ~/.cache/datalab/ e ~/.cache/huggingface/.
3. Rodar os testes que NÃO precisam de GPU primeiro:
   - Python: `cd extraction-service && PYTHONPATH=. ../.venv/bin/python -m unittest discover -s tests` (esperado: 11 OK)
   - Java: `./gradlew test` (use cases, dataproviders HTTP com MockRestServiceServer, controller MockMvc)
4. Colocar 1 PDF real em input/books/ (ex.: um livro técnico com código).
5. Subir o serviço Python (baixa modelos na 1ª vez, pode demorar):
   `export DEVBOOKS_INPUT_DIR="$PWD/input/books" DEVBOOKS_SHARED_DIR="$PWD/shared/markdown"`
   `uvicorn app.main:app --app-dir extraction-service --host 0.0.0.0 --port 8000`
6. Subir a API Java noutro terminal: `./gradlew bootRun` (porta 8080;
   config em application.properties: devbooks.extraction.service-base-url=http://localhost:8000,
   shared-dir=shared/markdown).
7. E2E (task 9.3): `curl -XPOST localhost:8080/books/extract -H 'content-type: application/json'
   -d '{"pdfPath":"input/books/<livro>.pdf"}'`, pegar o jobId, dar polling em
   `GET localhost:8080/books/extract/{jobId}` até DONE. Conferir:
   - shared/markdown/<livro>/status.json com status=DONE e extractorUsed=marker
   - shared/markdown/<livro>/document.md com código cercado em ``` (qualidade do Marker)
   - tempo por página muito menor que na CPU (confirma uso da GPU).
8. Fallback (task 9.4): forçar erro do Marker (ex.: renomear/quebrar temporariamente o modelo
   ou passar um PDF que o Marker rejeite) e confirmar que o status.json sai com extractorUsed=pymupdf.
9. Ao validar, marcar 9.3/9.4 em openspec/changes/extraction-service/tasks.md e rodar
   `/opsx:archive extraction-service`. Depois seguir pra próxima proposal (Postgres + pgvector).

Gotchas conhecidos: Python <3.14 (torch); rodar uvicorn com --app-dir extraction-service;
variáveis DEVBOOKS_INPUT_DIR e DEVBOOKS_SHARED_DIR; GPU serializada (1 job por vez) e modelos
do Marker carregados 1x na subida (lifespan).
```


/opsx:apply foundation-postgres-pgvector
/opsx:apply ingestion-pipeline
/opsx:apply chunking-embeddings
/opsx:apply hybrid-search-rerank
/opsx:apply rag-chat-citations