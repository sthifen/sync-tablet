#!/usr/bin/env bash
# Prueba el simulador de circuitos (Java puro) en el PC:  tests/circuit.sh
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="$(mktemp -d)"
trap 'rm -rf "$OUT"' EXIT
mkdir -p "$OUT/src/dev/synctablet"
cp "$ROOT/android/src/dev/synctablet/Circuit.java" "$ROOT/android/src/dev/synctablet/ShapeTools.java" "$ROOT/tests/CircuitTest.java" "$OUT/src/dev/synctablet/"
if command -v javac >/dev/null; then JAVAC=(javac); else JAVAC=(java -m jdk.compiler/com.sun.tools.javac.Main); fi
"${JAVAC[@]}" -encoding UTF-8 -d "$OUT/classes" "$OUT"/src/dev/synctablet/*.java
java -cp "$OUT/classes" dev.synctablet.CircuitTest
