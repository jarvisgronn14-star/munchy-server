@echo off
cd /d "%~dp0"
if not exist paper.jar (
  echo paper.jar is missing. Run setup-server.ps1 first.
  pause
  exit /b 1
)
java -Xms2G -Xmx4G -jar paper.jar --nogui
pause
