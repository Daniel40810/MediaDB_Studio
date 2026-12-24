@echo off
rem MediaDB_Studio - Leserecht fuer den Datenbankdienst (OracleHomeUser1) an den vier Videoordnern.
rem Zuruecknehmen je Ordner: icacls "<Ordner>" /remove OracleHomeUser1
setlocal
set "WURZEL=%~dp0..\.."
for %%P in (ORD_Studio CTX_Studio GeoTiffReader Oracle_Developer) do (
  echo.
  echo == %%P
  icacls "%WURZEL%\%%P\docs\videos" /grant "OracleHomeUser1:(OI)(CI)(RX)"
  echo Eintrag danach:
  icacls "%WURZEL%\%%P\docs\videos" | findstr /i "OracleHomeUser1"
)
echo.
pause
