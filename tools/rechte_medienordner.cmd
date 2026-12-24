@echo off
rem MediaDB_Studio - Recht "Aendern" fuer den Datenbankdienst (OracleHomeUser1) am Ordner medien.
rem Dort schreibt die Datenbank Textdateien (Entscheidung 6) und die Probedatei der Schreibprobe.
rem Zuruecknehmen: icacls "<Ordner>" /remove OracleHomeUser1
setlocal
set "ORDNER=%~dp0..\medien"
if not exist "%ORDNER%" mkdir "%ORDNER%"
icacls "%ORDNER%" /grant "OracleHomeUser1:(OI)(CI)(M)"
echo Eintrag danach:
icacls "%ORDNER%" | findstr /i "OracleHomeUser1"
echo.
pause
