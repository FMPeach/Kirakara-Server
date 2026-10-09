@echo off
setlocal
set "CONTROLLER=D:\WebServices\scripts\control-service-set.ps1"

if not exist "%CONTROLLER%" (
    echo ERROR: Service controller not found: %CONTROLLER%
    if /I not "%~1"=="--no-pause" pause
    exit /b 2
)

powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%CONTROLLER%" -Action Restart -RootPath "%~dp0."
set "EXIT_CODE=%ERRORLEVEL%"

if "%EXIT_CODE%"=="0" (
    echo Service restart completed successfully.
) else (
    echo ERROR: Service restart failed with exit code %EXIT_CODE%.
    echo See D:\WebServices\logs\service-control.log
)

if /I not "%~1"=="--no-pause" pause
exit /b %EXIT_CODE%
