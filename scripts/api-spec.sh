#!/usr/bin/env bash
# Takes the API's description and the body map's figure from petrovsco/tekio.api
# and writes down which commit they came from.
#
#   scripts/api-spec.sh            again, at the commit gradle.properties names
#   scripts/api-spec.sh <commit>   at another one, by its full hash
set -euo pipefail
cd "$(dirname "$0")/.."

commit="${1:-$(sed -n 's/^tekio\.apiCommit=//p' gradle.properties)}"
[[ "$commit" =~ ^[0-9a-f]{40}$ ]] || { echo "A full commit hash, please: '$commit'" >&2; exit 1; }

from="https://raw.githubusercontent.com/petrovsco/tekio.api/$commit"
new="$(mktemp -d)"
trap 'rm -rf "$new"' EXIT
# Both, or neither: a half-moved pair would describe no commit at all.
curl -fsSL --retry 3 -o "$new/openapi.json" "$from/packages/client/openapi.json"
curl -fsSL --retry 3 -o "$new/bodyMap.json" "$from/packages/core/src/bodyMap.json"
mv "$new/openapi.json" "$new/bodyMap.json" api/spec/
sed -i.bak "s/^tekio\.apiCommit=.*/tekio.apiCommit=$commit/" gradle.properties && rm gradle.properties.bak
echo "api/spec is tekio.api at $commit"
