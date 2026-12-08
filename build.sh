#!/bin/sh
set -eu
cd "$(dirname "$0")"
bin="${JAVA_HOME:+$JAVA_HOME/bin/}"
mkdir -p build/classes build/test-classes
find src/main/java -name '*.java' -print > build/main.list
find src/test/java -name '*.java' -print > build/test.list
"${bin}javac" -encoding UTF-8 --release 17 -d build/classes @build/main.list
"${bin}jar" --create --file build/filesystem-analyzer.jar --main-class ru.bykov.filesystem.Main -C build/classes .
"${bin}javac" -encoding UTF-8 --release 17 -cp build/classes -d build/test-classes @build/test.list
"${bin}java" -cp build/classes:build/test-classes ru.bykov.filesystem.ScannerTest
if [ "${1:-}" = "--gui" ]; then
    "${bin}java" -cp build/classes:build/test-classes ru.bykov.filesystem.GuiTest
fi
