@echo off
chcp 65001 >nul
setlocal
cd /d "%~dp0"
if not exist "run\app.pid" (
  echo 실행 중인 PromptBench 가 없습니다.
  exit /b 0
)
set /p PID=<"run\app.pid"
taskkill /PID %PID% /F >nul 2>&1
del /q "run\app.pid" 2>nul
del /q "run\port.txt" 2>nul
echo PromptBench 를 껐습니다.
