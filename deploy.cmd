@echo off
rem ============================================================
rem  backscreen one-click deploy: keyhost + main app, fully silent
rem  Usage:  deploy.cmd [app.apk] [adb.exe path] [label]
rem    app.apk   defaults to the newest dist\dotmatrix-native-*.apk
rem    label     free text for the console log only (event / minute);
rem              it does NOT change any device setting. Both push modes
rem              need cached_apps_freezer=disabled, because StepOSFreeze
rem              suspends the process before the wake lock can help
rem              (see docs/03-decisions/DECISIONS.md DEC-006).
rem  Side effects:
rem    - installs keyhost.apk and the main apk (adb install -r)
rem    - resets then re-grants SYSTEM_ALERT_WINDOW
rem    - disables the GLOBAL cached_apps_freezer for the whole device
rem      rollback:  adb shell settings put global cached_apps_freezer enabled
rem    - force-stops and relaunches the app
rem ============================================================
setlocal enabledelayedexpansion
set ROOT=%~dp0
set ADB=%2
if "%ADB%"=="" if defined ANDROID_HOME set ADB=%ANDROID_HOME%\platform-tools\adb.exe
if "%ADB%"=="" if not defined ANDROID_HOME set ADB=adb
if not exist "%ADB%" set ADB=adb
set KH=%ROOT%app\assets\keyhost.apk
set APP=%1
if "%APP%"=="" for /f "delims=" %%f in ('dir /b /o-d "%ROOT%dist\dotmatrix-native-*.apk" 2^>nul') do (
    if not defined APP set APP=%ROOT%dist\%%f
)
set CURL=curl.exe
if not "%~3"=="" echo mode label: %~3

echo === [1/8] device check
"%ADB%" get-state >nul 2>&1
if errorlevel 1 (
    "%ADB%" start-server >nul 2>&1
    ping -n 4 127.0.0.1 >nul
)
"%ADB%" get-state 2>nul | findstr device >nul
if errorlevel 1 (
    echo FAIL: no device attached
    goto :eof
)
"%ADB%" devices

echo === [2/8] extract key and package from keyhost.apk
for /f "delims=" %%l in ('powershell -NoProfile -ExecutionPolicy Bypass -File "%ROOT%extract-key.ps1" "%KH%"') do (
    echo %%l | findstr /b "KEY=" >nul && for /f "tokens=2 delims==" %%k in ("%%l") do set KEY=%%k
    echo %%l | findstr /b "PKG=" >nul && for /f "tokens=2 delims==" %%p in ("%%l") do set PKG=%%p
)
echo key=%KEY%
echo pkg=%PKG%
if "%KEY%"=="" (echo FAIL: no apiKey in keyhost.apk & goto :eof)
if "%PKG%"=="" (echo FAIL: no applicationId in keyhost.apk & goto :eof)

echo === [3/8] install whitelist for keyhost package
"%ADB%" shell settings put secure usb_install_item_%PKG% "key:1" >nul
"%ADB%" shell input keyevent KEYCODE_WAKEUP >nul 2>&1
ping -n 2 127.0.0.1 >nul

echo === [4/8] install keyhost (%KH%)
"%ADB%" install -r "%KH%"
if errorlevel 1 (
    echo retry after wake+unlock...
    "%ADB%" shell input keyevent 82 >nul 2>&1
    ping -n 2 127.0.0.1 >nul
    "%ADB%" install -r "%KH%" || (echo FAIL: keyhost install & goto :eof)
)

echo === [5/8] launch keyhost once (activation)
"%ADB%" shell monkey -p %PKG% -c android.intent.category.LAUNCHER 1 >nul 2>&1
ping -n 6 127.0.0.1 >nul
"%ADB%" shell input keyevent KEYCODE_HOME >nul 2>&1

echo === [6/8] verify channel (may need up to 3 min on fresh boots)
set FWDOK=0
for /l %%i in (1,1,6) do (
    "%ADB%" forward tcp:18765 tcp:8765 >nul
    %CURL% -sS --ssl-no-revoke -m 8 -o nul -w "%%{http_code}" -X POST http://127.0.0.1:18765/mcp -H "Content-Type: application/json" -H "Authorization: Bearer %KEY%" -d "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{}}" > "%TEMP%\dmcode.txt" 2>nul
    set /p CODE=<"%TEMP%\dmcode.txt"
    echo attempt %%i: HTTP !CODE!
    if "!CODE!"=="200" set FWDOK=1
    if "!FWDOK!"=="1" goto :chdone
    ping -n 11 127.0.0.1 >nul
    "%ADB%" forward tcp:18765 tcp:8765 >nul
)
echo WARN: channel not 200 yet. If device just installed, try: reboot, then relaunch keyhost, rerun this step.
:chdone
if "%FWDOK%"=="1" (echo CHANNEL OK) else (echo CHANNEL PENDING - see WARN above)

echo === [7/8] install main app (%APP%)
if not exist "%APP%" (echo FAIL: app apk not found & goto :eof)
"%ADB%" install -r "%APP%"
if errorlevel 1 (
    "%ADB%" shell input keyevent 82 >nul 2>&1
    ping -n 2 127.0.0.1 >nul
    "%ADB%" install -r "%APP%" || (echo FAIL: app install & goto :eof)
)

rem CRITICAL: adb install -r resets appops. Without re-grant the app loses
rem SYSTEM_ALERT_WINDOW and any future overlay-based path silently fails.
echo === [7b/8] re-grant overlay AFTER install (install resets appops)
"%ADB%" shell appops set com.amoo.backscreen SYSTEM_ALERT_WINDOW allow >nul

rem CRITICAL: both push modes need the global freezer disabled. With it enabled
rem StepOSFreeze suspends the process about 6s after screen off, the wakelock is
rem marked DISABLED and no sensor callback is delivered -> flip is never seen.
rem This is a device-wide setting, not an app permission: record the rollback.
echo === [7c/8] disable global cached_apps_freezer (required in BOTH modes)
"%ADB%" shell settings put global cached_apps_freezer disabled >nul
echo       rollback (breaks flip detection while screen off):
echo       adb shell settings put global cached_apps_freezer enabled

"%ADB%" shell am force-stop com.amoo.backscreen >nul 2>&1
"%ADB%" shell am start -n com.amoo.backscreen/.MainActivity >nul 2>&1
ping -n 6 127.0.0.1 >nul
"%ADB%" shell input keyevent KEYCODE_POWER >nul
ping -n 2 127.0.0.1 >nul
"%ADB%" shell input keyevent KEYCODE_POWER >nul
ping -n 3 127.0.0.1 >nul
"%ADB%" shell "tail -2 /sdcard/Android/data/com.amoo.backscreen/files/push.log"

echo === [8/8] final state (read the values below back manually)
"%ADB%" shell cmd appops get com.amoo.backscreen SYSTEM_ALERT_WINDOW
"%ADB%" shell settings get global cached_apps_freezer
"%ADB%" shell "grep 'push len=' /sdcard/Android/data/com.amoo.backscreen/files/push.log | tail -1"

echo.
echo === DEPLOY SUMMARY ===
echo keyhost: %PKG% installed + launched
echo channel: %FWDOK% (1=verified 200)
echo app:     installed, appops re-granted, freezer disabled, launched
echo If channel shows 0: reboot device, then rerun steps 5-6 via this script.
echo Background push requires: overlay-grant=allow AND freezer=disabled.
echo.
echo DEPLOY DONE
