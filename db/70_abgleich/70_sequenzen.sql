-- ===========================================================================
-- MEDIADB - Stufe F1 / 70: Sequenzen des Abgleichs
--
-- Wiederholbar: legt nur an, was fehlt. So dient die Datei der Installation
-- (als SYSTEM, CURRENT_SCHEMA = MEDIADB) und dem Nachtrag (als MEDIADB).
--
-- Stand F1-1 hatte die Tabelle der Laeufe MDB_ABGLEICH genannt - wie das Paket.
-- Tabellen und Pakete teilen sich einen Namensraum, das Paket liess sich nicht
-- anlegen (ORA-00955). Seit F1-2 heisst die Tabelle MDB_ABGLEICHLAUF. Wo der
-- erste Wurf gelaufen ist, raeumt diese Datei ihn zuerst ab: zwei leere
-- Tabellen und eine Sequenz. Benutzt war davon nichts. Den Rumpf ohne Paket,
-- der dabei entstand, ersetzt 73_mdb_abgleich.sql.
-- ===========================================================================
PROMPT
PROMPT === 70 MEDIADB: Sequenzen (Abgleich) ===

ALTER SESSION SET CURRENT_SCHEMA = MEDIADB;

DECLARE
  n NUMBER;
  PROCEDURE raeume(p_art VARCHAR2, p_name VARCHAR2, p_ddl VARCHAR2) IS
    l_da NUMBER;
  BEGIN
    SELECT COUNT(*)
      INTO l_da
      FROM all_objects
     WHERE owner = 'MEDIADB'
       AND object_type = p_art
       AND object_name = p_name;
    IF l_da > 0 THEN
      EXECUTE IMMEDIATE p_ddl;
      DBMS_OUTPUT.PUT_LINE('  ' || p_name || ' (' || p_art || '): aus dem Stand F1-1 abgeraeumt');
    END IF;
  END raeume;
BEGIN
  SELECT COUNT(*)
    INTO n
    FROM all_objects
   WHERE owner = 'MEDIADB'
     AND object_type = 'TABLE'
     AND object_name = 'MDB_ABGLEICH';
  IF n > 0 THEN
    raeume('TABLE', 'MDB_ABGLEICH_ZEILE', 'DROP TABLE mdb_abgleich_zeile PURGE');
    raeume('TABLE', 'MDB_ABGLEICH', 'DROP TABLE mdb_abgleich CASCADE CONSTRAINTS PURGE');
    raeume('SEQUENCE', 'MDB_ABGLEICH_SEQ', 'DROP SEQUENCE mdb_abgleich_seq');
  END IF;
END;
/

DECLARE
  PROCEDURE lege_an(p_name VARCHAR2, p_ddl VARCHAR2) IS
    n NUMBER;
  BEGIN
    SELECT COUNT(*)
      INTO n
      FROM all_objects
     WHERE owner = 'MEDIADB'
       AND object_type = 'SEQUENCE'
       AND object_name = p_name;
    IF n = 0 THEN
      EXECUTE IMMEDIATE p_ddl;
      DBMS_OUTPUT.PUT_LINE('  ' || p_name || ': angelegt');
    ELSE
      DBMS_OUTPUT.PUT_LINE('  ' || p_name || ': schon da');
    END IF;
  END lege_an;
BEGIN
  lege_an('MDB_ABGLEICHLAUF_SEQ', 'CREATE SEQUENCE mdb_abgleichlauf_seq START WITH 1 INCREMENT BY 1 NOCACHE');
  lege_an('MDB_ABGLEICH_ZEILE_SEQ', 'CREATE SEQUENCE mdb_abgleich_zeile_seq START WITH 1 INCREMENT BY 1 CACHE 100');
END;
/
