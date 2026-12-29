@echo off
cd /d "%~dp0"
echo Britannia 1066 - Local Playtest
where java >nul 2>&1
if errorlevel 1 (
    echo Java 21 is required. Visit https://adoptium.net/temurin/releases/?version=21
    pause
    exit /b 1
)
java -jar launcher.jar
if errorlevel 1 echo See README.txt. Java 21, internet, and free disk space are required.
pause
