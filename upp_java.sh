#!/usr/bin/env bash
# Sobe a API Java (Spring Boot) na porta 8080.
# Garante as chaves de API no ambiente: a Anthropic é necessária para o /chat
# (embeddings são locais e a busca/recuperação funciona sem chave nenhuma).
# Útil quando o app é lançado por IDE/atalho que não carrega o ~/.zshrc.
set -euo pipefail

cd "$(dirname "$0")"

# Se as chaves não vierem do shell atual, carrega as linhas de export do ~/.zshrc.
if [ -z "${ANTHROPIC_API_KEY:-}" ] && [ -f "$HOME/.zshrc" ]; then
  eval "$(grep -E '^[[:space:]]*export (ANTHROPIC_API_KEY|OPEN_AI_API_KEY|OPENAI_API_KEY)=' "$HOME/.zshrc")" || true
fi
export ANTHROPIC_API_KEY="${ANTHROPIC_API_KEY:-}"
export OPEN_AI_API_KEY="${OPEN_AI_API_KEY:-${OPENAI_API_KEY:-}}"

if [ -z "$ANTHROPIC_API_KEY" ]; then
  echo "AVISO: ANTHROPIC_API_KEY ausente — /chat vai falhar (recuperação/busca ainda funcionam)." >&2
fi

echo "subindo API Java em http://localhost:8080  (DB :${DB_PORT:-5433}, embeddings: provider=local)"
echo "  chave Anthropic: $([ -n "$ANTHROPIC_API_KEY" ] && echo presente || echo AUSENTE)"

# exec: substitui o shell pelo gradle → Ctrl-C encerra limpo; o bootRun herda o env exportado acima.
#exec ./gradlew clean build
exec ./gradlew bootRun
