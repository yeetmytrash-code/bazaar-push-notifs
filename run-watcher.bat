@echo off
rem ============================================================
rem  Bazaar Order Watcher - start minimized in the background.
rem  Runs WITHOUT Minecraft; polls the Hypixel SkyBlock API and
rem  shows Windows desktop toasts when designated orders fill.
rem  (Optional) copy the shortcut this makes into shell:startup
rem  to auto-run at login.
rem ============================================================
setlocal
cd /d "%~dp0"

if not exist "standalone\build\libs\bazaar-watcher-2.0.0-all.jar" (
    echo Building bazaar-watcher.jar ...
    call gradlew.bat :standalone:fatJar || goto :error
)

start "BazaarOrderWatcher" /min javaw -jar "standalone\build\libs\bazaar-watcher-2.0.0-all.jar"
echo Bazaar Order Watcher started (see its minimized console window).
goto :eof

:error
echo Build failed. Run: gradlew.bat :standalone:fatJar
exit /b 1
