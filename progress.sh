#!/usr/bin/env bash
# Monitor AO VIVO do processamento de livros. Rode em OUTRO terminal — é só leitura,
# não interfere no add_books.sh em andamento.
#   ./progress.sh            (atualiza a cada 5s)
#   INTERVAL=2 ./progress.sh
set -o pipefail
cd "$(dirname "$0")"

SHARED="${DEVBOOKS_SHARED_DIR:-shared/markdown}"
PG_CONTAINER="${PG_CONTAINER:-devbooks-postgres}"
INTERVAL="${INTERVAL:-5}"

state_of() {  # status + subestágio (extracting/translating) do status.json
  python3 -c 'import json,sys
try:
    d=json.load(open(sys.argv[1]+"/status.json")); st=d.get("status","?"); sg=d.get("stage")
    print(st+("  ·  "+sg if (st=="RUNNING" and sg) else ""))
except Exception: print("?")' "$1" 2>/dev/null
}

while true; do
  clear
  echo "== dev-books — progresso  ($(date +%T))  [atualiza ${INTERVAL}s, Ctrl-C sai] =="
  echo

  total_pdf=$(ls input/books/*.pdf 2>/dev/null | wc -l | tr -d ' ')
  running=0; done_md=0
  echo "-- Extração (shared/markdown/) --"
  if [ -d "$SHARED" ]; then
    for d in "$SHARED"/*/; do
      [ -d "$d" ] || continue
      book=$(basename "$d")
      st=$(state_of "$d")
      if [ -f "$d/document.md" ]; then md="md✓"; done_md=$((done_md+1)); else md="md…"; fi
      case "$st" in RUNNING*) running=$((running+1));; esac
      printf "  %-3s %-46s %s\n" "$md" "${book:0:46}" "$st"
    done
  fi
  echo

  echo "-- Banco (chunks por livro) --"
  docker exec "$PG_CONTAINER" psql -U devbooks -d devbooks -tA -c \
    "select '  '||d.book||'  →  '||count(*)||' chunks'
       from chunk c join document d on d.id=c.document_id
      group by d.book order by 1;" 2>/dev/null
  indexed=$(docker exec "$PG_CONTAINER" psql -U devbooks -d devbooks -tA -c \
    "select count(distinct document_id) from chunk;" 2>/dev/null)

  echo
  echo "Resumo: PDFs=$total_pdf | extraídos(md)=$done_md | extraindo agora=$running | no banco=${indexed:-?}"
  echo "(o progresso por página do Marker aparece no terminal do Python/uvicorn)"
  sleep "$INTERVAL"
done
