#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
VERSION="1.21.11"
command -v java >/dev/null 2>&1 || { echo 'Install Java 21 first.'; exit 1; }
command -v python3 >/dev/null 2>&1 || { echo 'Install Python 3 first.'; exit 1; }
URL="https://fill.papermc.io/v3/projects/paper/versions/${VERSION}/builds?channel=STABLE"
UA="MunchySMP-Setup/1.0 (https://example.invalid/munchysmp)"
BUILD_JSON="$(curl -fsSL -H "User-Agent: $UA" "$URL")"
read -r BUILD_URL BUILD_ID < <(python3 -c 'import json,sys; d=json.load(sys.stdin); b=d[0] if d else None; print((b or {}).get("downloads",{}).get("server:default",{}).get("url",""), (b or {}).get("id",""))' <<< "$BUILD_JSON")
[ -n "$BUILD_URL" ] || { echo "No stable Paper build found for ${VERSION}."; exit 1; }
curl -fL -H "User-Agent: $UA" "$BUILD_URL" -o paper.jar
echo "Downloaded Paper build ${BUILD_ID}."
if command -v mvn >/dev/null 2>&1; then
  mvn -B clean package
  mkdir -p plugins
  cp target/munchysmp-core-1.0.0.jar plugins/
else
  echo 'Maven not installed: build plugin with GitHub Actions or install Maven 3.9+ and run mvn clean package.'
fi
echo 'Setup download complete. Read README-FIRST.txt before starting.'
