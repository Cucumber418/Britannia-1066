#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p build/core-tests
if command -v javac >/dev/null; then compiler=(javac); else compiler=(java -m jdk.compiler/com.sun.tools.javac.Main); fi
"${compiler[@]}" -source 21 -target 21 -encoding UTF-8 -d build/core-tests $(find src/main/java/io/britannia1066/core src/test/java/io/britannia1066/core -name '*.java')
java -ea -cp build/core-tests:src/main/resources io.britannia1066.core.CoreTests
