#!/bin/bash
# Writes down which versions of the two computer halves are public, after checking both signed release statements
# (relay/public/signed/, made by sign.py) against what the mirrors on GitHub really hold. Copies from before signed
# updates still read halves.json; it names only versions that are signed, so a release is never half signed.
# Run after sign.py and pushing the mirrors. --deploy also deploys the relay and waits until it serves them
# (for a release of the computer halves alone; release.sh does this itself for a release with a new app).
set -euo pipefail
cd "$(dirname "$0")"
SIGN=(uv run -q --no-project --with 'cryptography>=43' python -I sign.py)
"${SIGN[@]}" check --write relay/public/halves.json
cat relay/public/halves.json
if [ "${1:-}" = --deploy ]; then
  (cd relay && npx --yes wrangler deploy </dev/null | tail -4)
  for i in $(seq 12); do sleep 5; "${SIGN[@]}" served 2>/dev/null && exit 0; done
  "${SIGN[@]}" served
fi
