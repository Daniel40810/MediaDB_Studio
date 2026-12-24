-- ===========================================================================
-- MediaDB_Studio - Schema MEDIADB - Nachtrag 0.3.1 (Stufe B2, Entscheidung 13)
--
-- Ersetzt drei Pakete, ohne das Schema neu anzulegen - Mediatabellen, Medien und
-- Ladeprotokoll bleiben:
--   MDB_INFO      Version 0.3.1, Teilstufe B2, Stand B2-1
--   MDB_QUELLEN   neu: befund (Zustand und Hinweis aus einer Probe)
--   MDB_TABELLEN  neu: titel_aendern, spalte_aendern, spalte_verschieben
--
-- Aufruf als MEDIADB, aus dem Projektordner MediaDB_Studio:
--   sqlplus mediadb@pdborcl
--   @db/nachtrag_0.3.1.sql
--
-- Wiederholbar. db/install.sql legt denselben Stand von Grund auf an.
-- Protokoll: docs/pruefung/nachtrag_0.3.1.txt
-- ===========================================================================
SET ECHO OFF
SET VERIFY OFF
SET FEEDBACK ON
SET LINESIZE 200
SET PAGESIZE 1000
SET TRIMSPOOL ON
SET SQLBLANKLINES ON
SET SERVEROUTPUT ON SIZE UNLIMITED
SET DEFINE OFF

WHENEVER SQLERROR EXIT SQL.SQLCODE ROLLBACK
WHENEVER OSERROR EXIT FAILURE ROLLBACK
SPOOL docs/pruefung/nachtrag_0.3.1.txt

PROMPT
PROMPT MediaDB_Studio - Schema MEDIADB - Nachtrag 0.3.1
PROMPT ================================================
DECLARE
  l_version VARCHAR2(20);
BEGIN
  IF USER <> 'MEDIADB' THEN
    RAISE_APPLICATION_ERROR(-20101, 'Bitte als MEDIADB ausfuehren (angemeldet: ' || USER || ').');
  END IF;
  EXECUTE IMMEDIATE 'SELECT mdb_info.version FROM dual' INTO l_version;
  DBMS_OUTPUT.PUT_LINE('  vorher: MEDIADB ' || l_version);
  IF l_version NOT IN ('0.3.0', '0.3.1') THEN
    RAISE_APPLICATION_ERROR(-20102, 'Der Nachtrag setzt 0.3.0 voraus, gefunden ' || l_version ||
      ' - bitte als SYSTEM @db/install.sql ausfuehren.');
  END IF;
END;
/

WHENEVER SQLERROR CONTINUE
@db/20_katalog/20_mdb_info.sql
@db/20_katalog/25_mdb_quellen.sql
@db/30_generator/33_mdb_tabellen.sql
WHENEVER SQLERROR EXIT SQL.SQLCODE ROLLBACK

PROMPT
PROMPT === Neu uebersetzen, was ungueltig ist ===
BEGIN
  DBMS_UTILITY.COMPILE_SCHEMA(schema => 'MEDIADB', compile_all => FALSE);
END;
/

PROMPT
PROMPT === Ergebnis ===
DECLARE
  n NUMBER;
BEGIN
  DBMS_OUTPUT.PUT_LINE('  nachher: MEDIADB ' || mdb_info.version || ', Stand ' || mdb_info.stand);
  FOR o IN (SELECT object_type, object_name FROM user_objects WHERE status <> 'VALID' ORDER BY 1, 2) LOOP
    DBMS_OUTPUT.PUT_LINE('  UNGUELTIG: ' || o.object_type || ' ' || o.object_name);
  END LOOP;
  SELECT COUNT(*) INTO n FROM user_objects WHERE status <> 'VALID';
  IF n > 0 OR mdb_info.version <> '0.3.1' THEN
    RAISE_APPLICATION_ERROR(-20103, 'Der Nachtrag ist nicht sauber durchgelaufen, siehe oben.');
  END IF;
  SELECT COUNT(*) INTO n FROM mdb_mediatabelle;
  DBMS_OUTPUT.PUT_LINE('  Mediatabellen im Katalog: ' || n || ' - unveraendert');
END;
/

PROMPT
PROMPT Nachtrag 0.3.1 abgeschlossen.
PROMPT Naechster Schritt: in NetBeans A1Check bis A3Check, B1Check und B2Check als MEDIADB.

SPOOL OFF
WHENEVER SQLERROR CONTINUE
WHENEVER OSERROR CONTINUE
