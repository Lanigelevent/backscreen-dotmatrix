@echo off
rem ============================================================
rem  Read-only self-check for backscreen-dotmatrix.
rem  Checks are **mode-aware** (v9.63): the app now defaults to
rem  event mode ("flip to push"), which must NOT hold a keepalive
rem  wakelock / minute alarm / overlay window.
rem    event mode  -> assert: no wakelock, no minute alarm,
rem                    foreground service alive, sig-motion armed
rem    minute mode -> assert: overlay=allow, freezer=disabled,
rem                    wakelock alive, overlay window present,
rem                    recent push within 150s
rem  Both modes: channel 200, version, checksums, key consistency.
rem  Does NOT install, grant, or modify any device setting.
rem  Exit code 0 = all OK, 1 = at least one failure.
rem ============================================================
setlocal
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0tools\verify.ps1" -Mode deploy
exit /b %ERRORLEVEL%
