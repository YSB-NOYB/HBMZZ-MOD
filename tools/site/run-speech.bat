@echo off
cd /d "%~dp0"
python speech-server.py
if errorlevel 1 (
  echo.
  echo Failed. Config is in this folder: speech.env.example
  echo Copy it to speech.env here if the paths are wrong. Do not cd to the repo root.
  pause
)
