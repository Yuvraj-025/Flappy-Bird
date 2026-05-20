@echo off
title Flappy Bird CLI Launcher
java -version >nul 2>&1
if %errorlevel% neq 0 (
    echo [ERROR] Java was not found in your system's PATH.
    echo Please install a JDK version 11 or higher and add it to your PATH.
    pause
    exit /b
)
echo Starting Flappy Bird game...
java FlappyBird.java
