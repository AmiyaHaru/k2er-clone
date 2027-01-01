@echo off
cd /d "%~dp0"
python activator.py
if errorlevel 1 pause
