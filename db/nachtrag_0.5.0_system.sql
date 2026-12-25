-- ===========================================================================
-- MediaDB_Studio - Schema MEDIADB - Nachtrag 0.5.0 (Stufe E1), Teil fuer SYSTEM
--
-- Gibt MEDIADB das eine Recht, das die Volltextsuche zusaetzlich braucht:
--   GRANT EXECUTE ON ctxsys.ctx_ddl TO mediadb
-- Die Rolle CTXAPP hat MEDIADB schon, aber in einem Paket zaehlt eine Rolle
-- nicht (E0Check, Abschnitt 8). Das Paket MDB_SUCHE legt mit CTX_DDL die
-- Einstellungen der Suche an und gleicht die Indizes ab.
--
-- Aufruf als SYSTEM direkt in der PDB, aus dem Projektordner MediaDB_Studio:
--   sqlplus system@pdborcl
--   @db/nachtrag_0.5.0_system.sql
-- Danach als MEDIADB: @db/nachtrag_0.5.0.sql
--
-- Meldet SYSTEM hier ORA-01031 (unzureichende Berechtigungen), dieselbe Datei
-- als SYS AS SYSDBA ausfuehren - sie nimmt beide.
--
-- Wiederholbar. Aendert sonst nichts. Kein Protokoll: Das Ergebnis steht in
-- docs/pruefung/nachtrag_0.5.0.txt, wenn der Teil fuer MEDIADB laeuft.
-- ===========================================================================
SET ECHO OFF
SET VERIFY OFF
SET FEEDBACK ON
SET LINESIZE 200
SET SERVEROUTPUT ON SIZE UNLIMITED

WHENEVER SQLERROR EXIT SQL.SQLCODE ROLLBACK

PROMPT
PROMPT MediaDB_Studio - Nachtrag 0.5.0, Teil fuer SYSTEM
PROMPT =================================================
DECLARE
  n NUMBER;
BEGIN
  IF USER NOT IN ('SYSTEM', 'SYS') THEN
    RAISE_APPLICATION_ERROR(-20101, 'Bitte als SYSTEM ausfuehren (angemeldet: ' || USER || ').');
  END IF;
  IF SYS_CONTEXT('USERENV', 'CON_NAME') = 'CDB$ROOT' THEN
    RAISE_APPLICATION_ERROR(-20102, 'Bitte direkt mit der PDB verbinden (z. B. system@pdborcl), nicht mit CDB$ROOT.');
  END IF;
  SELECT COUNT(*) INTO n FROM dba_users WHERE username = 'MEDIADB';
  IF n = 0 THEN
    RAISE_APPLICATION_ERROR(-20103, 'Den Benutzer MEDIADB gibt es hier nicht - @db/install.sql legt alles neu an.');
  END IF;
END;
/

GRANT EXECUTE ON ctxsys.ctx_ddl TO mediadb;

SELECT grantee, owner, table_name, privilege
  FROM dba_tab_privs
 WHERE owner = 'CTXSYS'
   AND table_name = 'CTX_DDL'
   AND grantee = 'MEDIADB';

PROMPT
PROMPT Erledigt. Weiter als MEDIADB:  @db/nachtrag_0.5.0.sql

WHENEVER SQLERROR CONTINUE
