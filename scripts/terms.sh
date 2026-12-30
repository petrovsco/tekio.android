#!/usr/bin/env bash
# Takes the Terms of Service from petrovsco/tekio.web, where their words are
# kept (tekio.rfcs/rfcs/0111-terms-of-service.md), and writes them down as the
# app reads them. Never edit the copy: a copied legal text disagrees with itself.
#
#   scripts/terms.sh <commit of tekio.web, by its full hash>
set -euo pipefail
cd "$(dirname "$0")/.."

commit="${1:-}"
[[ "$commit" =~ ^[0-9a-f]{40}$ ]] || { echo "A full commit hash, please: '$commit'" >&2; exit 1; }

new="$(mktemp -d)"
trap 'rm -rf "$new"' EXIT
curl -fsSL --retry 3 -o "$new/terms.ts" "https://raw.githubusercontent.com/petrovsco/tekio.web/$commit/src/lib/terms.ts"
# Node 22.6 or newer reads the TypeScript as it is.
COMMIT="$commit" node --no-warnings --experimental-strip-types --input-type=module -e '
  const t = await import(process.argv[1])
  const out = { from: "petrovsco/tekio.web@" + process.env.COMMIT, draft: t.TERMS_DRAFT, updated: t.TERMS_UPDATED, sections: t.TERMS }
  process.stdout.write(JSON.stringify(out, null, 1) + "\n")
' "$new/terms.ts" > "$new/terms.json"
mv "$new/terms.json" api/src/main/resources/fyi/tekio/terms.json
echo "The terms are tekio.web's at $commit"
