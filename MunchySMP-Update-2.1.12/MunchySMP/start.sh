#!/usr/bin/env bash
set -e
cd "$(dirname "$0")"
if [ ! -f paper.jar ]; then
  echo "paper.jar is missing. Run setup-server.sh first."
  exit 1
fi
exec java -Xms2G -Xmx4G -jar paper.jar --nogui
