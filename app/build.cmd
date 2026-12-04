@echo off
rem Windows build (equivalent of build.sh): aapt2 -> javac -> d8 -> inject dex/assets -> align -> sign
rem Usage: build.cmd [versionName] [versionCode] [full^|light]
rem   full  = embed assets/keyhost.apk (distribution build)
rem   light = no assets (lightweight build)
setlocal
set VN=%1
if "%VN%"=="" set VN=9.7
set VC=%2
if "%VC%"=="" set VC=97
set MODE=%3
if "%MODE%"=="" set MODE=full

rem Signing passphrase is never stored in the repository. Export it before building:
rem   set KS_PASS=your-passphrase
if not defined KS_PASS echo FAIL: KS_PASS not set. Run: set KS_PASS=your-passphrase
if not defined KS_PASS goto :err

rem ==== toolchain paths (edit as needed) ====
rem Build machine setup: provide your own Android SDK 34 and JDK 17.
rem Either set ANDROID_HOME / JAVA_HOME in the environment, or edit the default below.
if not defined ANDROID_HOME set "ANDROID_HOME=%USERPROFILE%\AppData\Local\Android\Sdk"
set "BT=%ANDROID_HOME%\build-tools\34.0.0"
set "PLAT=%ANDROID_HOME%\platforms\android-34\android.jar"
if not defined JAVA_HOME set "JAVA_HOME=%USERPROFILE%\AppData\Local\Programs\Eclipse Adoptium\jdk-17"
set "PATH=%JAVA_HOME%\bin;%PATH%"
cd /d %~dp0

rem 1) write version back into AndroidManifest.xml
powershell -NoProfile -ExecutionPolicy Bypass -File build-version.ps1 %VN% %VC% || goto :err

if exist out rmdir /s /q out
mkdir out\compiled
mkdir out\classes
mkdir out\dex

rem 2) resources
"%BT%\aapt2.exe" compile --dir res -o out\compiled\res.zip || goto :err
"%BT%\aapt2.exe" link -o out\base.apk -I "%PLAT%" --manifest AndroidManifest.xml -R out\compiled\res.zip --auto-add-overlay --min-sdk-version 26 --target-sdk-version 34 || goto :err

rem 3) java sources
dir /s /b src\*.java > out\sources.txt
javac -encoding UTF-8 -source 8 -target 8 -bootclasspath "%PLAT%" -d out\classes @out\sources.txt || goto :err

rem 4) dex (pack classes into a jar first: avoids the 8k cmd line limit)
echo [step4] jar+d8
jar cf out\classes.jar -C out\classes .
rem NOTE: call is required - invoking another .bat without "call" never returns
call "%BT%\d8.bat" --lib "%PLAT%" --min-api 26 --output out\dex out\classes.jar || goto :err

echo [step5] copy+inject
copy /y out\base.apk out\u.apk >nul

powershell -NoProfile -ExecutionPolicy Bypass -File build-zip.ps1 out\u.apk out\dex\classes.dex %MODE% || goto :err

rem 6) align
echo [step6] align
"%BT%\zipalign.exe" -f -p 4 out\u.apk out\a.apk || goto :err

rem 7) sign and verify
echo [step7] sign
set OUT=..\dotmatrix-native-%VN%.apk
if /i "%MODE%"=="full" set OUT=..\dotmatrix-native-%VN%-full.apk
if not defined KS_FILE set "KS_FILE=release.keystore"
if not defined KS_ALIAS set "KS_ALIAS=release"
if not exist "%KS_FILE%" (
  echo [info] %KS_FILE% not found: falling back to Android debug keystore
  if not exist "%USERPROFILE%\.android\debug.keystore" (
    if not exist "%USERPROFILE%\.android" mkdir "%USERPROFILE%\.android"
    keytool -genkeypair -keystore "%USERPROFILE%\.android\debug.keystore" -storepass android -keypass android -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=Android,C=US" || goto :err
  )
  set "KS_FILE=%USERPROFILE%\.android\debug.keystore"
  set "KS_ALIAS=androiddebugkey"
  set "KS_PASS=android"
)
call "%BT%\apksigner.bat" sign --ks "%KS_FILE%" --ks-pass env:KS_PASS --key-pass env:KS_PASS --ks-key-alias "%KS_ALIAS%" --out "%OUT%" out\a.apk || goto :err
call "%BT%\apksigner.bat" verify "%OUT%" || goto :err
echo.
echo OK %OUT%  v%VN% (%VC%)  mode=%MODE%
exit /b 0

:err
echo.
echo BUILD FAILED
exit /b 1
