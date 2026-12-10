@echo off
rem ============================================================
rem  build-watcher.bat - compiles the standalone Bazaar watcher
rem  using ONLY a JDK (no Gradle needed). Output:
rem  standalone\build\libs\bazaar-watcher-2.0.0-all.jar
rem  Requires Java 17+ on your PATH (check with: java -version)
rem ============================================================
setlocal enabledelayedexpansion
cd /d "%~dp0"

rem --- locate javac / jar, even when only the JRE is on PATH ---
set "JAVAC=javac"
set "JARCMD=jar"

where javac >nul 2>nul
if errorlevel 1 (
    rem try JAVA_HOME
    if defined JAVA_HOME if exist "%JAVA_HOME%\bin\javac.exe" (
        set "JAVAC=%JAVA_HOME%\bin\javac.exe"
        set "JARCMD=%JAVA_HOME%\bin\jar.exe"
    )
)

if not defined JAVAC_FOUND (
    where javac >nul 2>nul && set "JAVAC_FOUND=1"
)

rem Fallback: derive bin dir from `java` location and check for javac there
if not defined JAVAC_FOUND (
    for /f "delims=" %%I in ('where java 2^>nul') do (
        if exist "%%~dpIjavac.exe" (
            set "JAVAC=%%~dpIjavac.exe"
            set "JARCMD=%%~dpIjar.exe"
            set "JAVAC_FOUND=1"
        )
    )
)

if not defined JAVAC_FOUND (
    echo ERROR: Could not find javac.exe. It sounds like you installed only a JRE,
    echo        or Java is not on your PATH at all.
    echo.
    echo        Fix: install a full JDK ^(Java 17 or newer^) from https://adoptium.net
    echo        Choose the "Temurin JDK" Windows x64 .msi installer, and during
    echo        setup leave the box ticked that says "Set JAVA_HOME variable" and
    echo        "Add to PATH". Then open a NEW command prompt and re-run this script.
    echo.
    echo        Check it worked by running:  java -version   and   javac -version
    pause
    exit /b 1
)

echo Using compiler: !JAVAC!

echo Compiling standalone watcher...
rmdir /s /q standalone\out 2>nul
mkdir standalone\out 2>nul

dir /s /b standalone\src\main\java\*.java > sources.txt
"!JAVAC!" -encoding UTF-8 -d standalone\out @sources.txt
if errorlevel 1 (
    echo ERROR: compilation failed.
    del sources.txt
    pause
    exit /b 1
)
del sources.txt

echo Packaging jar...
mkdir standalone\build\libs 2>nul

if exist "!JARCMD!" (
    "!JARCMD!" --create --file standalone\build\libs\bazaar-watcher-2.0.0-all.jar --main-class dev.bazarnotif.standalone.BazaarWatcher -C standalone\out .
    if errorlevel 1 goto :jarfail
) else (
    rem No jar tool available - use java directly with classpath instead of a runnable jar
    echo NOTE: jar.exe not found; skipping jar packaging.
    echo       You can still run the watcher with the command below:
    echo         java -cp standalone\out dev.bazarnotif.standalone.BazaarWatcher list
    goto :done
)

:done
echo.
echo SUCCESS: standalone\build\libs\bazaar-watcher-2.0.0-all.jar created.
echo You can now run:  java -jar standalone\build\libs\bazaar-watcher-2.0.0-all.jar list
pause
exit /b 0

:jarfail
echo ERROR: jar packaging failed.
pause
exit /b 1
