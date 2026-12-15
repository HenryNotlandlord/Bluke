@echo off
chcp 65001 >nul
cd /d "%~dp0"
echo [Bluke] Installing Python requirements...
py -3 -m pip install -r requirements.txt
if errorlevel 1 (
  python -m pip install -r requirements.txt
)
echo [Bluke] Starting PC cast server...
py -3 pc_server.py
if errorlevel 1 (
  python pc_server.py
)
pause
