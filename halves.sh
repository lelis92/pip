#!/bin/bash
# Writes down which versions of the two computer halves are public, read from what is really on GitHub. Run after pushing them, then deploy the relay.
set -euo pipefail
cd "$(dirname "$0")"; G=https://raw.githubusercontent.com/lelis92
H=$(curl -fsH 'cache-control: no-cache' "$G/pip-companion/main/plugin.yaml?$(date +%s)" | sed -nE 's/^version: *([0-9.]+).*/\1/p'); C=$(curl -fsH 'cache-control: no-cache' "$G/pip-codex/main/pyproject.toml?$(date +%s)" | sed -nE 's/^version = "([0-9.]+)".*/\1/p')
[ -n "$H" ] && [ -n "$C" ]; printf '{"hermes": "%s", "codex": "%s"}\n' "$H" "$C" | tee relay/public/halves.json
