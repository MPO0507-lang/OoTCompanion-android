#!/usr/bin/env bash
# Compila o nucleo (sem Android) e roda os testes. Uso: tests/run.sh [iteracoes_de_fuzz]
set -euo pipefail
cd "$(dirname "$0")/.."
OUT="${TMPDIR:-/tmp}/oot_companion_test"
rm -rf "$OUT" && mkdir -p "$OUT"
javac -encoding UTF-8 --release 17 -Xlint:all -d "$OUT" app/src/main/java/app/ootcompanion/core/*.java tests/CoreTests.java
java -ea -cp "$OUT" CoreTests "${1:-50000}"
