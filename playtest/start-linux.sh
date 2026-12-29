#!/bin/bash
cd "$(dirname "$0")" || exit 1
if ! command -v java >/dev/null 2>&1; then
    echo "Install Java 21 first."
    exit 1
fi
exec java -jar launcher.jar
