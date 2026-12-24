-- ===========================================================================
-- MediaDB_Studio - Schema MEDIADB - Deinstallation
--
-- Entfernt den Benutzer MEDIADB (mit allen Objekten und Daten), alle
-- Verzeichnisobjekte, deren Name mit MEDIADB_ beginnt, und den Tablespace
-- MEDIADB_DATA. Dateien auf der Platte bleiben unberuehrt.
--
-- Aufruf als SYSTEM (oder SYS AS SYSDBA) direkt in der PDB, aus dem
-- Projektordner:
--   sqlplus system@pdborcl
--   @db/deinstall.sql
-- ===========================================================================
SET ECHO OFF
SET VERIFY OFF
SET FEEDBACK ON
SET LINESIZE 200
SET SERVEROUTPUT ON SIZE UNLIMITED
SET DEFINE ON

PROMPT
PROMPT MediaDB_Studio - Schema MEDIADB - Deinstallation
PROMPT =================================================
ACCEPT mdb_bestaetigung CHAR PROMPT 'MEDIADB, MEDIADB_*-Verzeichnisse und MEDIADB_DATA loeschen? (JA eingeben): '

WHENEVER SQLERROR EXIT SQL.SQLCODE ROLLBACK
WHENEVER OSERROR EXIT FAILURE ROLLBACK

@db/10_fundament/10_vorab.sql
@db/10_fundament/11_aufraeumen.sql

PROMPT
PROMPT Deinstallation abgeschlossen.
WHENEVER SQLERROR CONTINUE
WHENEVER OSERROR CONTINUE
UNDEFINE mdb_bestaetigung
