@echo off
rem Run the full PC test suite: engine + input + MCP channel integration.
rem Requires JDK 17: JAVA_HOME when defined, otherwise javac/java from PATH.
rem ASCII only: cmd parses .cmd as GBK, UTF-8 comments break the whole script.
setlocal
rem Optional local default for machines that keep the JDK outside PATH.
if defined JAVA_HOME set "PATH=%JAVA_HOME%\bin;%PATH%"
cd /d "%~dp0"
cd ..
set "ROOT=%CD%"
set "JSON=%ROOT%\tools\testdeps\org.json.jar"
set "OUT=%ROOT%\tests\build"
if not exist "%OUT%" mkdir "%OUT%"

echo === compile ===
javac -encoding UTF-8 --add-modules jdk.httpserver -cp "%JSON%" -d "%OUT%" ^
  %ROOT%\app\src\com\amoo\backscreen\McpClient.java ^
  %ROOT%\tests\src\com\amoo\backscreen\MockMcpServer.java ^
  %ROOT%\tests\src\com\amoo\backscreen\McpClientTest.java ^
  %ROOT%\app\src\com\amoo\backscreen\TetrisGame.java ^
  %ROOT%\app\src\com\amoo\backscreen\M.java ^
  %ROOT%\app\src\com\amoo\backscreen\Engine.java ^
  %ROOT%\app\src\com\amoo\backscreen\GameInput.java ^
  %ROOT%\tests\src\com\amoo\backscreen\TGTests.java ^
  %ROOT%\tests\src\com\amoo\backscreen\GameInputTest.java
if errorlevel 1 echo COMPILE FAILED
if errorlevel 1 exit /b 1

set "CP=%OUT%;%JSON%"
echo === TGTests ===
java --add-modules jdk.httpserver -cp "%CP%" com.amoo.backscreen.TGTests
if errorlevel 1 echo TGTests FAILED
if errorlevel 1 exit /b 1
echo === GameInputTest ===
java --add-modules jdk.httpserver -cp "%CP%" com.amoo.backscreen.GameInputTest
if errorlevel 1 echo GameInputTest FAILED
if errorlevel 1 exit /b 1
echo === McpClientTest ===
java --add-modules jdk.httpserver -cp "%CP%" com.amoo.backscreen.McpClientTest
if errorlevel 1 echo McpClientTest FAILED
if errorlevel 1 exit /b 1
echo === ALL PASSED ===
endlocal
