-- ===========================================================================
-- MediaDB_Studio - Schema MEDIADB - Nachtrag 0.4.0 (Stufe C2)
--
-- Bringt das Schema von 0.3.0 oder 0.3.1 auf 0.4.0, ohne es neu anzulegen -
-- Mediatabellen, Medien und Ladeprotokoll bleiben:
--   MDB_INFO      Version 0.4.0, Teilstufe C2, Stand C2-1
--   MDB_FEHLER    neu: ORA-20926 bis ORA-20929
--   MDB_MEDIEN    neu: einzelne Medien und Fassungen anlegen, aendern, loeschen
--   MDB_QUELLEN, MDB_TABELLEN   wie seit 0.3.1 (der Nachtrag 0.3.1 ist hierin enthalten)
--
-- Aufruf als MEDIADB, aus dem Projektordner MediaDB_Studio:
--   sqlplus mediadb@pdborcl
--   @db/nachtrag_0.4.0.sql
--
-- Wiederholbar. db/install.sql legt denselben Stand von Grund auf an.
-- Protokoll: docs/pruefung/nachtrag_0.4.0.txt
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
SPOOL docs/pruefung/nachtrag_0.4.0.txt

PROMPT
PROMPT MediaDB_Studio - Schema MEDIADB - Nachtrag 0.4.0
PROMPT ================================================
DECLARE
  l_version VARCHAR2(20);
BEGIN
  IF USER <> 'MEDIADB' THEN
    RAISE_APPLICATION_ERROR(-20101, 'Bitte als MEDIADB ausfuehren (angemeldet: ' || USER || ').');
  END IF;
  EXECUTE IMMEDIATE 'SELECT mdb_info.version FROM dual' INTO l_version;
  DBMS_OUTPUT.PUT_LINE('  vorher: MEDIADB ' || l_version);
  IF l_version NOT IN ('0.3.0', '0.3.1', '0.4.0') THEN
    RAISE_APPLICATION_ERROR(-20102, 'Der Nachtrag setzt 0.3.0 oder 0.3.1 voraus, gefunden ' || l_version ||
      ' - bitte als SYSTEM @db/install.sql ausfuehren.');
  END IF;
END;
/

WHENEVER SQLERROR CONTINUE
@db/20_katalog/20_mdb_info.sql
@db/20_katalog/24_mdb_fehler.sql
@db/20_katalog/25_mdb_quellen.sql
@db/30_generator/33_mdb_tabellen.sql
@db/60_medien/60_mdb_medien.sql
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
  IF n > 0 OR mdb_info.version <> '0.4.0' THEN
    RAISE_APPLICATION_ERROR(-20103, 'Der Nachtrag ist nicht sauber durchgelaufen, siehe oben.');
  END IF;
  SELECT COUNT(*) INTO n FROM mdb_mediatabelle;
  DBMS_OUTPUT.PUT_LINE('  Mediatabellen im Katalog: ' || n || ' - unveraendert');
END;
/

PROMPT
PROMPT Nachtrag 0.4.0 abgeschlossen.
PROMPT Naechster Schritt: in NetBeans C2Check als MEDIADB.

SPOOL OFF
WHENEVER SQLERROR CONTINUE
WHENEVER OSERROR CONTINUE
