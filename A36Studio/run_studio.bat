@echo off
setlocal EnableExtensions
title A36 ProCam Studio
pushd "%~dp0" >nul 2>&1

if not exist "main.py" (
    echo [ERROR] Please EXTRACT the entire ZIP file first!
    echo Right-click A36Studio-Windows.zip and choose "Extract All..."
    echo.
    pause
    popd >nul 2>&1
    exit /b 1
)

if not exist ".venv\Scripts\python.exe" (
    echo First run detected - launching install_windows.bat ...
    call install_windows.bat
    if not exist ".venv\Scripts\python.exe" (
        echo [ERROR] Setup did not finish. Run install_windows.bat to see details.
        pause
        popd >nul 2>&1
        exit /b 1
    )
)

echo Starting A36 ProCam Studio...
".venv\Scripts\python.exe" main.py
set "EXIT_CODE=%ERRORLEVEL%"

if not "%EXIT_CODE%"=="0" (
    echo.
    echo [ERROR] A36 ProCam Studio exited with code %EXIT_CODE%.
    echo Check a36_studio_error.log in this folder if it exists.
    echo.
    pause
)

popd >nul 2>&1
exit /b %EXIT_CODE%
