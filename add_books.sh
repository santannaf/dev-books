#!/usr/bin/env bash
# Adiciona livros ao acervo RAG. Para cada PDF de input/books/: extrai (Marker + tradução PT-BR),
# ingere (document + document_chapter) e faz chunk + embeddings locais (bge-m3).
#
# Pipeline com janela: mantém até MAX_INFLIGHT extrações em voo ao mesmo tempo. Como a GPU é
# serializada só na fase Marker e a tradução é nuvem, o Marker de um livro sobrepõe a tradução
# de outro — mais throughput sem estourar a VRAM.
#
# Uso:
#   ./add_books.sh                  # todos os PDFs ainda não ingeridos
#   ./add_books.sh "AI Engineering" KUBERNETES   # só esses (nome = arquivo sem .pdf; aspas se tiver espaço)
#   ./add_books.sh --all            # todos, reprocessando
#   MAX_INFLIGHT=3 API=http://host:8080 ./add_books.sh
#
# Requer ./upp_python.sh e ./upp_java.sh no ar (com ANTHROPIC_API_KEY p/ a tradução).
set -o pipefail

cd "$(dirname "$0")"
API="${API:-http://localhost:8080}"
POLL_SECONDS="${POLL_SECONDS:-10}"
POLL_MAX="${POLL_MAX:-1080}"          # ciclos máx (1080 * 10s = 3h de teto global)
MAX_INFLIGHT="${MAX_INFLIGHT:-2}"     # extrações simultâneas (sobreposição GPU↔nuvem)
PG_CONTAINER="${PG_CONTAINER:-devbooks-postgres}"
SHARED="${DEVBOOKS_SHARED_DIR:-shared/markdown}"

jval()      { python3 -c 'import sys,json
try: print(json.load(sys.stdin).get(sys.argv[1],""))
except Exception: print("")' "$1" 2>/dev/null; }
urlencode() { python3 -c 'import sys,urllib.parse;print(urllib.parse.quote(sys.argv[1], safe=""))' "$1"; }
stage_of()  { python3 -c 'import json,sys
try:
    d=json.load(open(sys.argv[1]))
    print(d.get("stage") or d.get("status") or "?")
except Exception: print("running")' "$SHARED/$1/status.json" 2>/dev/null; }

curl -fsS -m 5 "$API/" >/dev/null 2>&1 || { echo "ERRO: API Java fora em $API — suba com ./upp_java.sh" >&2; exit 1; }

done_books() {
  docker exec "$PG_CONTAINER" psql -U devbooks -d devbooks -tA \
    -c "select d.book from document d where exists (select 1 from chunk c where c.document_id=d.id);" 2>/dev/null
}

# Alvos: nomes passados, senão todos os PDFs de input/books/.
FORCE=0; TARGETS=()
for a in "$@"; do [ "$a" = "--all" ] && FORCE=1 || TARGETS+=("$a"); done
if [ ${#TARGETS[@]} -eq 0 ]; then
  # Menor-primeiro (por tamanho do PDF): ganhos rápidos antes dos livros gigantes.
  while IFS= read -r p; do TARGETS+=("$(basename "$p" .pdf)"); done < <(
    find input/books -maxdepth 1 -name '*.pdf' -printf '%s\t%p\n' 2>/dev/null | sort -n | cut -f2-)
fi
[ ${#TARGETS[@]} -eq 0 ] && { echo "Nada a fazer (sem PDFs em input/books/ e sem nomes)." >&2; exit 0; }

DONE_LIST="$(done_books || true)"
ok=0; skip=0; fail=0; QUEUE=()
for b in "${TARGETS[@]}"; do
  if [ ! -f "input/books/$b.pdf" ]; then echo "[pular] $b — pdf inexistente"; skip=$((skip+1)); continue; fi
  if [ $FORCE -eq 0 ] && printf '%s\n' "$DONE_LIST" | grep -qxF "$b"; then echo "[pular] $b — já tem chunks"; skip=$((skip+1)); continue; fi
  QUEUE+=("$b")
done
[ ${#QUEUE[@]} -eq 0 ] && { echo "Nenhum livro novo a processar. ($skip pulados)"; exit 0; }

echo "Processando ${#QUEUE[@]} livro(s) via $API — até $MAX_INFLIGHT extração(ões) em paralelo."
echo "(GPU serial na extração/embeddings; tradução na nuvem sobrepõe. Pode levar minutos por livro.)"

declare -A JOB BOOKNAME
qi=0; cycles=0; INFLIGHT=(); START=$(date +%s)

start_extract() {
  local b="$1" resp jobId book
  resp="$(curl -fsS -m 30 -X POST "$API/books/extract" -H 'content-type: application/json' \
          -d "{\"pdfPath\":\"input/books/$b.pdf\"}" 2>/dev/null)" \
    || { echo "  [erro] extract não disparou: $b"; fail=$((fail+1)); return 1; }
  jobId="$(printf '%s' "$resp" | jval jobId)"
  book="$(printf '%s' "$resp" | jval book)"
  [ -n "$jobId" ] || { echo "  [erro] $b sem jobId ($resp)"; fail=$((fail+1)); return 1; }
  JOB["$b"]="$jobId"; BOOKNAME["$b"]="${book:-$b}"
  echo "  [extraindo] $b  (job ${jobId:0:8})"; return 0
}

finish() {
  local b="$1" eb r n
  eb="$(urlencode "${BOOKNAME[$b]}")"
  echo "  [ingest] ${BOOKNAME[$b]}"
  curl -fsS -m 120 -X POST "$API/books/$eb/ingest" >/dev/null 2>&1 \
    || { echo "  [erro] ingest: ${BOOKNAME[$b]}"; fail=$((fail+1)); return; }
  echo "  [chunk]  ${BOOKNAME[$b]}"
  r="$(curl -fsS -m 900 -X POST "$API/books/$eb/chunk" 2>/dev/null)" \
    || { echo "  [erro] chunk: ${BOOKNAME[$b]}"; fail=$((fail+1)); return; }
  n="$(printf '%s' "$r" | jval chunkCount)"
  echo "  [ok] ${BOOKNAME[$b]} — ${n:-?} chunks"; ok=$((ok+1))
}

while [ $qi -lt ${#QUEUE[@]} ] || [ ${#INFLIGHT[@]} -gt 0 ]; do
  # Preenche a janela com novas extrações.
  while [ ${#INFLIGHT[@]} -lt "$MAX_INFLIGHT" ] && [ $qi -lt ${#QUEUE[@]} ]; do
    b="${QUEUE[$qi]}"; qi=$((qi+1))
    if start_extract "$b"; then INFLIGHT+=("$b"); fi
  done
  # Poll dos jobs em voo; ao terminar, ingest+chunk.
  STILL=(); HB=""
  for b in "${INFLIGHT[@]}"; do
    s="$(curl -fsS -m 15 "$API/books/extract/${JOB[$b]}" 2>/dev/null | jval status)"
    case "$s" in
      DONE)   finish "$b" ;;
      FAILED) echo "  [erro] extração FAILED: $b"; fail=$((fail+1)) ;;
      *)      STILL+=("$b"); HB="$HB ${b:0:22}($(stage_of "${BOOKNAME[$b]}"))" ;;
    esac
  done
  INFLIGHT=("${STILL[@]}")
  # Heartbeat: tempo decorrido + livros em voo — pra não parecer travado entre os polls.
  if [ ${#INFLIGHT[@]} -gt 0 ]; then
    el=$(( $(date +%s) - START ))
    printf '  … [%02d:%02d] extraindo:%s | fila: %d | ok:%d err:%d\n' \
      $((el / 60)) $((el % 60)) "$HB" $((${#QUEUE[@]} - qi)) "$ok" "$fail"
  fi
  cycles=$((cycles+1))
  if [ $cycles -ge "$POLL_MAX" ]; then echo "TIMEOUT global; ainda em voo: ${INFLIGHT[*]:-nenhum}"; break; fi
  if [ ${#INFLIGHT[@]} -gt 0 ] || [ $qi -lt ${#QUEUE[@]} ]; then sleep "$POLL_SECONDS"; fi
done

echo "----"
echo "Concluído: $ok ok, $skip pulados, $fail erro."
[ $fail -eq 0 ]
