@echo off
echo === A36 ProCam Studio - Windows Setup ===
python --version >nul 2>&1
if errorlevel 1 (
    echo [ERROR] Python 3.10+ not found. Install from https://www.python.org/downloads/ (check "Add Python to PATH")
    pause
    exit /b 1
)

if not exist ".venv" (
    echo Creating virtual environment...
    python -m venv .venv
)

call .venv\Scripts\activate.bat
python -m pip install --upgrade pip
pip install -r requirements.txt

echo.
echo === Setup Complete! ===
echo Double-click run_studio.bat to launch A36 ProCam Studio.
echo For Virtual Webcam: install OBS Studio (includes OBS Virtual Camera).
echo For Virtual Mic (optional): install VB-Audio Virtual Cable.
pause
