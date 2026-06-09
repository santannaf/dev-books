#!/usr/bin/env bash
# Sobe Python (extraction-service :8000) e Java (Spring Boot :8080) de uma vez, DETACHED
# (estilo `docker compose up -d`): não trava o terminal, os processos seguem vivos após sair.
# Reaproveita upp_python.sh / upp_java.sh (que carregam chaves do ~/.zshrc, GPU e portas).
#
# ANTES de subir, faz um CLEAN BUILD de cada serviço para pegar sempre o último pacote:
#   Java   → ./gradlew clean build   (compila + testa; falhou, não sobe — não roda artefato velho)
#   Python → uv pip install -e extraction-service   (reinstala o pacote editável: deps/entrypoints novos)
# O build roda em FOREGROUND (você vê o resultado); só depois o serviço sobe detached.
#
# Uso:  ./upp_all.sh                      (Python em CUDA + Java, ambos com clean build)
#       EMBEDDING_DEVICE=cpu ./upp_all.sh (Python sem GPU)
#       ./upp_all.sh python|java          (sobe só um)
#       ./upp_all.sh nobuild [python|java](pula o build — restart rápido com o artefato atual)
#       SKIP_TESTS=1 ./upp_all.sh         (Java: clean build -x test, mais rápido)
#       ./upp_all.sh logs [python|java]   (acompanha os logs)
#       ./upp_all.sh status               (mostra o que está vivo)
#
# Para matar tudo:  ./down_all.sh
set -euo pipefail
cd "$(dirname "$0")"

RUN_DIR="$PWD/.run"
mkdir -p "$RUN_DIR"

BUILD=1  # alternado para 0 pelo argumento 'nobuild'

# Clean build do Java. Em foreground: se falhar (compilação/teste), aborta e NÃO sobe o app.
build_java() {
  [ "$BUILD" = 1 ] || { echo "• java: nobuild — pulando clean build."; return 0; }
  if [ "${SKIP_TESTS:-0}" = 1 ]; then
    echo "• java: ./gradlew clean build -x test (SKIP_TESTS=1)…"
    ./gradlew clean build -x test
  else
    echo "• java: ./gradlew clean build…"
    ./gradlew clean build
  fi
}

# "Build" do Python: reinstala o pacote editável no venv para pegar deps/entrypoints novos
# (mudanças em .py já são vistas pelo -e, mas isto garante o último pacote por completo).
build_python() {
  [ "$BUILD" = 1 ] || { echo "• python: nobuild — pulando reinstall."; return 0; }
  echo "• python: uv pip install -e extraction-service…"
  uv pip install --python "$PWD/.venv/bin/python" -e extraction-service
}

# Sobe um serviço detached em seu próprio grupo de processo (setsid) para que o down_all.sh
# consiga matar a ÁRVORE inteira (gradle→JVM / uvicorn→reloader) de uma vez via PGID.
start() {
  local name="$1" script="$2"
  local pidfile="$RUN_DIR/$name.pid" logfile="$RUN_DIR/$name.log"

  if [ -f "$pidfile" ] && kill -0 "$(cat "$pidfile" 2>/dev/null)" 2>/dev/null; then
    echo "• $name já está rodando (PID $(cat "$pidfile")) — pulando. Use ./down_all.sh para parar."
    return 0
  fi
  rm -f "$pidfile"

  # setsid + stdin de /dev/null: novo session/process group, totalmente desacoplado do terminal.
  # O 'exec' dentro de upp_*.sh preserva o PID, então $! É o líder do grupo (PID == PGID).
  setsid bash "$script" >"$logfile" 2>&1 </dev/null &
  local pid=$!
  echo "$pid" >"$pidfile"
  echo "• $name subindo (PID $pid) → log: $logfile"
}

status() {
  local any=0
  for name in python java; do
    local pidfile="$RUN_DIR/$name.pid"
    if [ -f "$pidfile" ] && kill -0 "$(cat "$pidfile" 2>/dev/null)" 2>/dev/null; then
      echo "• $name: VIVO (PID $(cat "$pidfile"))"
      any=1
    else
      echo "• $name: parado"
    fi
  done
  echo "  portas: $(lsof -ti:8000 >/dev/null 2>&1 && echo ':8000(py) ok' || echo ':8000 livre') | \
$(lsof -ti:8080 >/dev/null 2>&1 && echo ':8080(java) ok' || echo ':8080 livre')"
  return 0
}

# 'nobuild' pode vir como 1º arg (ex.: ./upp_all.sh nobuild java). Consome-o e segue.
if [ "${1:-}" = "nobuild" ]; then
  BUILD=0
  shift
fi

case "${1:-all}" in
  python) build_python; start python upp_python.sh ;;
  java)   build_java;   start java   upp_java.sh ;;
  status) status; exit 0 ;;
  logs)
    target="${2:-}"
    if [ -n "$target" ]; then
      exec tail -f "$RUN_DIR/$target.log"
    fi
    exec tail -f "$RUN_DIR/python.log" "$RUN_DIR/java.log"
    ;;
  all|"")
    # Builds em foreground primeiro (falha aqui aborta tudo, antes de subir qualquer serviço).
    build_python
    build_java
    start python upp_python.sh
    start java   upp_java.sh
    ;;
  *)
    echo "uso: ./upp_all.sh [all|python|java|status|logs [python|java]|nobuild ...]" >&2
    exit 2
    ;;
esac

echo
echo "Pronto. Os serviços sobem em background (Python carrega Marker+bge-m3; aguarde alguns segundos)."
echo "  logs:    ./upp_all.sh logs        (ou: tail -f $RUN_DIR/{python,java}.log)"
echo "  status:  ./upp_all.sh status"
echo "  health:  curl -s localhost:8000/health ; curl -s localhost:8080/actuator/health"
echo "  parar:   ./down_all.sh"
