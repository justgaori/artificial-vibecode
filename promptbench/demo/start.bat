@echo off
chcp 65001 >nul
setlocal
cd /d "%~dp0"
title PromptBench 시작

rem 이미 켜져 있으면 브라우저만 연다
if exist "run\app.pid" if exist "run\port.txt" (
  set /p OLDPID=<"run\app.pid"
  call :alive
  if not errorlevel 1 goto open
)
if exist "run\port.txt" del /q "run\port.txt"
if exist "run\app.pid" del /q "run\app.pid"
if not exist "logs" mkdir "logs"
if not exist "jre\bin\java.exe" (
  echo [오류] jre 폴더가 없습니다. 묶음 폴더 전체를 복사했는지 확인하세요.
  pause
  exit /b 1
)

echo PromptBench 를 시작합니다. 잠시 기다려 주세요...
start "PromptBench 서버 (이 창을 닫으면 꺼집니다)" /min cmd /c ""%~dp0jre\bin\java.exe" -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -Dpromptbench.run-dir=run -Dpolyglot.engine.WarnInterpreterOnly=false --enable-native-access=ALL-UNNAMED -jar "%~dp0app\promptbench.jar" > "%~dp0logs\app.log" 2>&1" <nul >nul 2>&1

set /a N=0
:wait
if exist "run\port.txt" goto open
set /a N+=1
if %N% geq 180 (
  echo [오류] 3분 안에 켜지지 않았습니다. logs\app.log 를 확인하세요.
  pause
  exit /b 1
)
ping -n 2 127.0.0.1 >nul
goto wait

:open
set /p PORT=<"run\port.txt"
echo 준비 완료: http://localhost:%PORT%/
echo 끌 때는 stop.bat 을 실행하세요.
if not defined PB_NO_BROWSER start "" "http://localhost:%PORT%/"
exit /b 0

:alive
tasklist /FI "PID eq %OLDPID%" /NH 2>nul | find "%OLDPID%" >nul
exit /b %errorlevel%
