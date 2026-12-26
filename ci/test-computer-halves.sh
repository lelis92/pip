#!/usr/bin/env bash
# Starts a relay on this computer, then runs the add-on and Codex bridge tests against it.
# Nothing here talks to the official relay. Used by GitHub Actions and by hand:
#
#   HERMES_AGENT=/path/to/hermes-agent ci/test-computer-halves.sh [addon] [codex]
#
# Needs: Node.js (npx), uv, curl, setsid (Linux). HERMES_AGENT is a checkout of
# https://github.com/NousResearch/hermes-agent: the add-on runs inside Hermes and its tests import it.
# The full Codex test also needs the codex program on PATH; without it that one test is skipped.
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/.." && pwd)
PORT=${PIP_PORT:-8972}
WRANGLER=${WRANGLER:-wrangler@4.177.0}
WANT=${*:-addon codex}
export PIP_RELAY=http://127.0.0.1:$PORT WRANGLER_SEND_METRICS=false
LOGS=$(mktemp -d)

setsid bash -c "cd '$ROOT/relay' && exec npx --yes '$WRANGLER' dev --ip 127.0.0.1 --port '$PORT' --inspector-port '$((PORT + 1000))' </dev/null" >"$LOGS/relay.log" 2>&1 &
RELAY=$!
trap 'kill -- -$RELAY 2>/dev/null || true' EXIT
for _ in $(seq 1 120); do curl -fs -o /dev/null --max-time 1 "$PIP_RELAY/health" && break; sleep 1; done
curl -fs "$PIP_RELAY/health" >/dev/null || { echo "the relay did not start:"; tail -40 "$LOGS/relay.log"; exit 1; }
echo "relay up on $PIP_RELAY"

status=0
if [[ " $WANT " == *" addon "* ]]; then
  : "${HERMES_AGENT:?set HERMES_AGENT to a hermes-agent checkout}"
  echo "== add-on (with the relay)"
  (cd "$ROOT/addon" && uv run -q --python 3.14 --isolated --no-project \
     --with pytest --with qrcode --with aiohttp --with cryptography --with-editable "$HERMES_AGENT" \
     python -m pytest -q -W ignore -p no:cacheprovider tests) || status=1
fi
if [[ " $WANT " == *" codex "* ]]; then
  echo "== Codex bridge (with the relay)"
  skip=()
  command -v codex >/dev/null || { echo "codex is not installed: skipping the test that drives it"; skip=(-k "not fake_model"); }
  (cd "$ROOT/codex" && uv run -q --isolated --no-project --with pytest --with-editable . \
     python -m pytest -q -p no:cacheprovider "${skip[@]}" tests) || status=1
fi
exit $status
