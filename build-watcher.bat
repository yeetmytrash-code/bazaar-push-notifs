@echo off
rem ============================================================
rem  build-watcher.bat - compiles the standalone Bazaar watcher
rem  using ONLY a JDK (no Gradle needed). Output:
rem  standalone\build\libs\bazaar-watcher-2.0.0-all.jar
rem  Requires Java 17+ on your PATH (check with: java -version)
rem ============================================================
setlocal
cd /d "%~dp0"

where javac >nul 2>nul
if errorlevel 1 (
    echo ERROR: javac not found. Install Java 17+ from https://adoptium.net
    echo        and make sure it is on your PATH, then re-run this script.
    pause
    exit /b 1
)

echo Compiling standalone watcher...
rmdir /s /q standalone\out 2>nul
mkdir standalone\out 2>nul

dir /s /b standalone\src\main\java\*.java > sources.txt
javac -encoding UTF-8 -d standalone\out @sources.txt
if errorlevel 1 (
    echo ERROR: compilation failed.
    del sources.txt
    pause
    exit /b 1
)
del sources.txt

echo Packaging jar...
mkdir standalone\build\libs 2>nul
jar --create --file standalone\build\libs\bazaar-watcher-2.0.0-all.jar --main-class dev.bazarnotif.standalone.BazaarWatcher -C standalone\out .
if errorlevel 1 (
    echo ERROR: jar packaging failed.
    pause
    exit /b 1
)

echo.
echo SUCCESS: standalone\build\libs\bazaar-watcher-2.0.0-all.jar created.
echo You can now run:  java -jar standalone\build\libs\bazaar-watcher-2.0.0-all.jar list
pause
