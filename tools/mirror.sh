#!/usr/bin/env bash
# Copies one released version of a computer half into its own repository, the address installed copies update from:
#   addon/ -> lelis92/pip-companion     codex/ -> lelis92/pip-codex
#
#   tools/mirror.sh TAG addon|codex /path/to/a/clone/of/the/mirror
#
# It only commits in that clone. Look at the commit, sign it (sign.py release TAG hermes|codex), then push it yourself.
# Installed copies take only signed commits; copies from before signed updates still follow the mirror's main branch,
# so only released, tagged versions go there. sign.py repeats KEEP and DROP below; change them in both.
set -euo pipefail
TAG=$1 PART=$2 DEST=$(cd "$3" && pwd)
ROOT=$(cd "$(dirname "$0")/.." && pwd)
case $PART in
  addon) KEEP=(.gitignore); DROP=() ;;          # the mirror's own files, kept as they are
  codex) KEEP=(); DROP=(sync.sh) ;;             # only makes sense next to addon/
  *) echo "PART is addon or codex"; exit 2 ;;
esac
git -C "$ROOT" rev-parse --verify --quiet "refs/tags/$TAG" >/dev/null || { echo "no tag $TAG here"; exit 1; }
[ -z "$(git -C "$DEST" status --porcelain)" ] || { echo "$DEST has uncommitted changes"; exit 1; }
SHA=$(git -C "$ROOT" rev-parse "$TAG^{commit}")
TMP=$(mktemp -d); trap 'rm -rf "$TMP"' EXIT
git -C "$ROOT" archive "$SHA" "$PART" | tar -x -C "$TMP"
for f in "${DROP[@]}"; do rm -f "$TMP/$PART/$f"; done
for f in "${KEEP[@]}"; do [ -e "$DEST/$f" ] && cp -p "$DEST/$f" "$TMP/$PART/$f"; done
git -C "$DEST" ls-files -z | xargs -0 -r -I{} rm -f "$DEST/{}"
cp -a "$TMP/$PART/." "$DEST/"
find "$DEST" -mindepth 1 -type d -empty -not -path "*/.git/*" -delete
git -C "$DEST" add -A
if git -C "$DEST" diff --cached --quiet; then echo "nothing to change"; exit 0; fi
git -C "$DEST" commit -q -m "$TAG (from lelis92/pip ${SHA:0:12})"
git -C "$DEST" show --stat --format='committed %h: %s' HEAD | tail -n +1
