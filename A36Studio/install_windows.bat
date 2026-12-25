@echo off
setlocal EnableExtensions
title A36 ProCam Studio - Windows Installer
pushd "%~dp0" >nul 2>&1

echo =====================================================
echo   A36 ProCam Studio - Windows 10/11 Setup
echo =====================================================
echo.

if not exist "main.py" goto :not_extracted
if not exist "requirements.txt" goto :not_extracted

set "PY_CMD="

REM Prefer Python 3.12 / 3.11 / 3.10 via Windows Python Launcher (best compatibility with wheels)
py -3.12 -c "import sys; sys.exit(0 if sys.version_info >= (3,10) else 1)" >nul 2>&1
if not errorlevel 1 set "PY_CMD=py -3.12"
if defined PY_CMD goto :found_python

py -3.11 -c "import sys; sys.exit(0 if sys.version_info >= (3,10) else 1)" >nul 2>&1
if not errorlevel 1 set "PY_CMD=py -3.11"
if defined PY_CMD goto :found_python

py -3.10 -c "import sys; sys.exit(0 if sys.version_info >= (3,10) else 1)" >nul 2>&1
if not errorlevel 1 set "PY_CMD=py -3.10"
if defined PY_CMD goto :found_python

py -3 -c "import sys; sys.exit(0 if sys.version_info >= (3,10) else 1)" >nul 2>&1
if not errorlevel 1 set "PY_CMD=py -3"
if defined PY_CMD goto :found_python

REM Fallback to plain python (verify it is real Python, not Microsoft Store stub)
python -c "import sys; sys.exit(0 if sys.version_info >= (3,10) else 1)" >nul 2>&1
if not errorlevel 1 set "PY_CMD=python"
if defined PY_CMD goto :found_python

echo [!] Python 3.10+ was NOT found on this PC.
echo.
where winget >nul 2>&1
if errorlevel 1 goto :no_winget

echo Trying to install Python 3.12 automatically via winget...
echo (Approve any prompt that appears.)
echo.
winget install --id Python.Python.3.12 -e --source winget --accept-package-agreements --accept-source-agreements
if errorlevel 1 goto :no_winget

echo.
echo Python 3.12 installed! Checking launcher...
py -3.12 -c "import sys" >nul 2>&1
if not errorlevel 1 set "PY_CMD=py -3.12"
if defined PY_CMD goto :found_python

echo.
echo Please close this window and double-click install_windows.bat again
echo so Windows refreshes the new Python PATH.
echo.
pause
popd >nul 2>&1
exit /b 0

:no_winget
echo Please install Python 3.12 (64-bit) from:
echo   https://www.python.org/downloads/
echo IMPORTANT: On the first screen, CHECK "Add python.exe to PATH"!
echo Then double-click install_windows.bat again.
echo.
pause
popd >nul 2>&1
exit /b 1

:not_extracted
echo [ERROR] Please EXTRACT the entire ZIP file first!
echo Right-click A36Studio-Windows.zip and choose "Extract All..."
echo Then open the extracted folder and double-click install_windows.bat.
echo.
pause
popd >nul 2>&1
exit /b 1

:found_python
echo [OK] Found Python using: %PY_CMD%
%PY_CMD% --version
echo.

if not exist ".venv\Scripts\python.exe" (
    echo [1/4] Creating local virtual environment .venv ...
    %PY_CMD% -m venv .venv
    if errorlevel 1 goto :venv_failed
) else (
    echo [1/4] Existing .venv found.
)

set "VENV_PY=.venv\Scripts\python.exe"
echo.
echo [2/4] Upgrading pip ...
"%VENV_PY%" -m pip install --upgrade pip > "install_log.txt" 2>&1
if errorlevel 1 (
    type "install_log.txt"
    echo [WARN] pip upgrade had a warning, continuing...
)

echo [3/4] Installing core Studio packages (PySide6, PyAV, OpenCV, NumPy, VirtualCam, Audio)...
echo       This may take 1-3 minutes on first install. Please wait...
"%VENV_PY%" -m pip install -r requirements.txt
if errorlevel 1 goto :pip_failed

echo.
echo [4/4] Installing optional MediaPipe (for AI background blur)...
"%VENV_PY%" -m pip install mediapipe >nul 2>&1
if errorlevel 1 (
    echo [NOTE] MediaPipe skipped - not available for this Python version.
    echo        Everything else works fine! For AI BG blur, install Python 3.11 or 3.12.
) else (
    echo [OK] MediaPipe installed! AI background blur is ready.
)

echo.
echo =====================================================
echo   Setup Complete!
echo   Double-click run_studio.bat to launch A36 Studio.
echo.
echo   Optional Windows drivers:
echo    - Webcam in Zoom/Meet/Discord: install OBS Studio
echo    - Phone Mic as PC Mic: install VB-Audio Virtual Cable
echo =====================================================
echo.
pause
popd >nul 2>&1
exit /b 0

:venv_failed
echo.
echo [ERROR] Failed to create virtual environment .venv.
echo Make sure you extracted the ZIP to a normal folder like Desktop or C:\A36Studio.
echo.
pause
popd >nul 2>&1
exit /b 1

:pip_failed
echo.
echo [ERROR] Installing packages failed! Check your internet connection and the error above.
echo.
pause
popd >nul 2>&1
exit /b 1
