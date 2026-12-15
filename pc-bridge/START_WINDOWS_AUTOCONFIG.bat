@echo off
title PrintDesk Windows 1-Click Auto-Config
echo ====================================================
echo   PrintDesk Windows Auto-Config ^& Auto-Start Setup
echo ====================================================
echo.

where python >nul 2>nul
if %errorlevel% neq 0 (
  echo [!] Python 3 not installed. Opening official Python installer...
  start https://www.python.org/downloads/windows/
  echo Install Python 3 with "Add Python to PATH" checked, then run this file again.
  pause
  exit /b 1
)

set "DIR=%USERPROFILE%\PrintDeskBridge"
if not exist "%DIR%" mkdir "%DIR%"

echo [1/4] Installing required Windows print bridge packages...
python -m pip install --quiet --upgrade requests pywin32

echo [2/4] Copying PrintDesk PC Bridge...
copy /Y "%~dp0printdesk_pc_bridge.py" "%DIR%\printdesk_pc_bridge.py" >nul

if not exist "%DIR%\printdesk_config.json" (
  echo.
  set /p SCRIPT_URL="Paste your Google Apps Script Web App URL: "
  set /p OWNER_SECRET="Paste your Owner Security Secret Key from PrintDesk App: "
  (
  echo {
  echo   "apps_script_url": "%SCRIPT_URL%",
  echo   "owner_secret": "%OWNER_SECRET%"
  echo }
  ) > "%DIR%\printdesk_config.json"
)

echo [3/4] Enabling automatic silent start on Windows boot...
set "STARTUP=%APPDATA%\Microsoft\Windows\Start Menu\Programs\Startup\PrintDesk_AutoStart.vbs"
(
echo Set WshShell = CreateObject("WScript.Shell"^)
echo WshShell.Run "pythonw ""%DIR%\printdesk_pc_bridge.py""", 0, False
) > "%STARTUP%"

echo [4/4] Launching PrintDesk PC Bridge (Auto-discovering all installed printers)...
python "%DIR%\printdesk_pc_bridge.py"
pause
