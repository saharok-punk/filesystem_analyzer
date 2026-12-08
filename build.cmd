@echo off
setlocal
cd /d "%~dp0"
set "BIN="
if defined JAVA_HOME set "BIN=%JAVA_HOME%\bin\"
if not exist build\classes mkdir build\classes
if not exist build\test-classes mkdir build\test-classes
(
  echo src/main/java/ru/bykov/filesystem/Main.java
  echo src/main/java/ru/bykov/filesystem/AnalyzerFrame.java
  echo src/main/java/ru/bykov/filesystem/FileScanner.java
  echo src/main/java/ru/bykov/filesystem/FileEntry.java
  echo src/main/java/ru/bykov/filesystem/DiskProbe.java
) > build\main.list
(
  echo src/test/java/ru/bykov/filesystem/ScannerTest.java
  echo src/test/java/ru/bykov/filesystem/GuiTest.java
) > build\test.list
"%BIN%javac" -encoding UTF-8 --release 17 -d build/classes @build/main.list || exit /b 1
"%BIN%jar" --create --file build/filesystem-analyzer.jar --main-class ru.bykov.filesystem.Main -C build/classes . || exit /b 1
"%BIN%javac" -encoding UTF-8 --release 17 -cp build/classes -d build/test-classes @build/test.list || exit /b 1
"%BIN%java" -cp "build/classes;build/test-classes" ru.bykov.filesystem.ScannerTest || exit /b 1
if not "%~1"=="--gui" exit /b 0
"%BIN%java" -cp "build/classes;build/test-classes" ru.bykov.filesystem.GuiTest
exit /b %errorlevel%
