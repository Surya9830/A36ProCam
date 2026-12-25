@echo off
if not exist ".venv\Scripts\python.exe" (
    echo Virtual environment not found. Running install_windows.bat first...
    call install_windows.bat
)
call .venv\Scripts\activate.bat
python main.py
