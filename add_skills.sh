#!/usr/bin/env bash
# Ingere as skills do Claude Code no acervo RAG, como "livros" markdown já extraídos.
# Gera os drops (scripts/gen_skill_drops.py), depois ingere + chunk+embed cada skill via a API Java.
#
# As skills já são markdown, então pulam a extração (Marker). Cada skill vira
# shared/markdown/skill__<name>/ e entra direto no ingest -> chunk -> embed (bge-m3) -> /search.
#
# Uso:
#   ./add_skills.sh            # gera + ingere as skills ainda sem chunks
#   ./add_skills.sh --all      # reprocessa todas (re-ingest + re-chunk)
#   SKILLS_DIR=~/.claude/skills API=http://localhost:8080 ./add_skills.sh
#
# Requer ./upp_python.sh (embeddings locais bge-m3) e ./upp_java.sh no ar, e o Postgres (:5433).
set -o pipefail

cd "$(dirname "$0")"
API="${API:-http://localhost:8080}"
PG_CONTAINER="${PG_CONTAINER:-devbooks-postgres}"
SHARED="${DEVBOOKS_SHARED_DIR:-shared/markdown}"
SKILLS_DIR="${SKILLS_DIR:-$HOME/.claude/skills}"

jval()      { python3 -c 'import sys,json
try: print(json.load(sys.stdin).get(sys.argv[1],""))
except Exception: print("")' "$1" 2>/dev/null; }
urlencode() { python3 -c 'import sys,urllib.parse;print(urllib.parse.quote(sys.argv[1], safe=""))' "$1"; }

curl -fsS -m 5 "$API/" >/dev/null 2>&1 || { echo "ERRO: API Java fora em $API — suba com ./upp_java.sh" >&2; exit 1; }

echo "Gerando drops das skills de $SKILLS_DIR …"
SKILLS_DIR="$SKILLS_DIR" DEVBOOKS_SHARED_DIR="$SHARED" python3 scripts/gen_skill_drops.py \
  || { echo "ERRO ao gerar drops das skills" >&2; exit 1; }

done_books() {
  docker exec "$PG_CONTAINER" psql -U devbooks -d devbooks -tA \
    -c "select d.book from document d where exists (select 1 from chunk c where c.document_id=d.id);" 2>/dev/null
}

FORCE=0
for a in "$@"; do [ "$a" = "--all" ] && FORCE=1; done

DONE_LIST="$(done_books || true)"
ok=0; skip=0; fail=0
for dir in "$SHARED"/skill__*/; do
  [ -d "$dir" ] || continue
  b="$(basename "$dir")"
  if [ $FORCE -eq 0 ] && printf '%s\n' "$DONE_LIST" | grep -qxF "$b"; then
    echo "[pular] $b — já tem chunks"; skip=$((skip+1)); continue
  fi
  eb="$(urlencode "$b")"
  echo "[ingest] $b"
  curl -fsS -m 120 -X POST "$API/books/$eb/ingest" >/dev/null 2>&1 \
    || { echo "  [erro] ingest: $b"; fail=$((fail+1)); continue; }
  echo "[chunk]  $b"
  r="$(curl -fsS -m 900 -X POST "$API/books/$eb/chunk" 2>/dev/null)" \
    || { echo "  [erro] chunk: $b"; fail=$((fail+1)); continue; }
  n="$(printf '%s' "$r" | jval chunkCount)"
  echo "  [ok] $b — ${n:-?} chunks"; ok=$((ok+1))
done

echo "----"
echo "Concluído: $ok ok, $skip pulados, $fail erro."
[ $fail -eq 0 ]
