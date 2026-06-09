#!/usr/bin/env bash
# Mata os serviços subidos por ./upp_all.sh (Python :8000 e Java :8080), estilo `docker compose down`.
# Mata a ÁRVORE inteira de cada um (gradle→JVM / uvicorn→reloader) via PGID, com TERM e depois KILL.
#
# Uso:  ./down_all.sh                (mata os dois)
#       ./down_all.sh python|java    (mata só um)
set -euo pipefail
cd "$(dirname "$0")"

RUN_DIR="$PWD/.run"

stop() {
  local name="$1" port="$2"
  local pidfile="$RUN_DIR/$name.pid"
  local pid="" pgid=""

  if [ -f "$pidfile" ]; then
    pid="$(cat "$pidfile" 2>/dev/null || true)"
  fi

  if [ -n "$pid" ] && kill -0 "$pid" 2>/dev/null; then
    pgid="$(ps -o pgid= -p "$pid" 2>/dev/null | tr -d ' ' || true)"
    echo "• parando $name (PID $pid${pgid:+, PGID $pgid})…"
    if [ -n "$pgid" ]; then
      kill -TERM "-${pgid}" 2>/dev/null || true
    else
      kill -TERM "$pid" 2>/dev/null || true
    fi
    # espera graciosa (até ~10s) e então força.
    for _ in $(seq 1 20); do
      kill -0 "$pid" 2>/dev/null || break
      sleep 0.5
    done
    if kill -0 "$pid" 2>/dev/null; then
      echo "  ainda vivo; SIGKILL."
      [ -n "$pgid" ] && kill -KILL "-${pgid}" 2>/dev/null || kill -KILL "$pid" 2>/dev/null || true
    fi
  else
    echo "• $name: sem processo registrado (pidfile ausente ou morto)."
  fi
  rm -f "$pidfile"

  # rede de segurança: varre por qualquer coisa ainda escutando na porta (ex.: subido fora do upp_all.sh).
  local leftover
  leftover="$(lsof -ti:"$port" 2>/dev/null || true)"
  if [ -n "$leftover" ]; then
    echo "  porta :$port ainda ocupada (PIDs: $leftover) — encerrando."
    # shellcheck disable=SC2086
    kill -TERM $leftover 2>/dev/null || true
    sleep 1
    leftover="$(lsof -ti:"$port" 2>/dev/null || true)"
    # shellcheck disable=SC2086
    [ -n "$leftover" ] && kill -KILL $leftover 2>/dev/null || true
  fi
  echo "• $name parado."
}

case "${1:-all}" in
  python) stop python 8000 ;;
  java)   stop java   8080 ;;
  all|"")
    stop java   8080
    stop python 8000
    ;;
  *)
    echo "uso: ./down_all.sh [all|python|java]" >&2
    exit 2
    ;;
esac

echo "Tudo parado."
