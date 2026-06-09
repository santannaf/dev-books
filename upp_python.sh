#!/usr/bin/env bash
# Sobe o serviço Python (extraction-service: extração PDF→MD + embeddings locais bge-m3) na porta 8000.
# Uso:  ./upp_python.sh            (CUDA por padrão)
#       EMBEDDING_DEVICE=cpu ./upp_python.sh   (sem GPU)
set -euo pipefail

# Roda sempre a partir da raiz do projeto (onde este script está), independente do cwd.
cd "$(dirname "$0")"

# A extração TRADUZ EN→PT-BR via Anthropic (provider de tradução padrão) → precisa da chave.
# Carrega do ~/.zshrc se não estiver no shell atual (IDE/atalho não carrega o .zshrc).
if [ -z "${ANTHROPIC_API_KEY:-}" ] && [ -f "$HOME/.zshrc" ]; then
  eval "$(grep -E '^[[:space:]]*export (ANTHROPIC_API_KEY|OPEN_AI_API_KEY|OPENAI_API_KEY)=' "$HOME/.zshrc")" || true
fi
export ANTHROPIC_API_KEY="${ANTHROPIC_API_KEY:-}"
export OPEN_AI_API_KEY="${OPEN_AI_API_KEY:-${OPENAI_API_KEY:-}}"

# Diretórios usados pelo serviço. DEVBOOKS_INPUT_DIR é a RAIZ do repo (não input/books):
# o pdfPath enviado é "input/books/<arquivo>.pdf" — combinar os dois daria caminho duplicado.
export DEVBOOKS_INPUT_DIR="$PWD"
export DEVBOOKS_SHARED_DIR="$PWD/shared/markdown"
# bge-m3 na GPU por padrão; sobrescreva com EMBEDDING_DEVICE=cpu se precisar.
export EMBEDDING_DEVICE="${EMBEDDING_DEVICE:-cuda}"
export TRANSLATION_CONCURRENCY=4

UVICORN=".venv/bin/uvicorn"
if [ ! -x "$UVICORN" ]; then
  echo "erro: $UVICORN não encontrado. Crie o venv e instale as deps (uv pip install -e extraction-service + sentence-transformers)." >&2
  exit 1
fi

echo "subindo Python em http://localhost:8000  (device=$EMBEDDING_DEVICE)"
echo "  startup carrega Marker + bge-m3; aguarde 'Application startup complete'."
echo "  health: curl -s localhost:8000/health   (espera model_loaded:true, dimension:1024)"

# exec: substitui o shell pelo uvicorn → Ctrl-C encerra limpo.
exec "$UVICORN" app.main:app --app-dir extraction-service --host 0.0.0.0 --port 8000
