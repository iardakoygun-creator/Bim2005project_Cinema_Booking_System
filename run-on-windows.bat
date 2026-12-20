@echo off
setlocal EnableExtensions

cd /d "%~dp0"

where java >nul 2>&1
if errorlevel 1 (
    echo Error: Java 25 ^(or newer^) was not found on PATH.
    echo Please install JDK 25 and try again.
    pause
    exit /b 1
)

set "JAR_FILE=target\cinema-booking-system.jar"

if not exist "%JAR_FILE%" (
    echo Building Cinema Ticket Booking System with Maven Wrapper...
    call mvnw.cmd clean package
    if errorlevel 1 (
        echo.
        echo Build failed. Please make sure JDK 25 is installed and try again.
        pause
        exit /b 1
    )
)

if "%~1"=="" (
    java -jar "%JAR_FILE%" --data-dir .\data
) else (
    java -jar "%JAR_FILE%" %*
)

set "EXIT_CODE=%ERRORLEVEL%"
exit /b %EXIT_CODE%
