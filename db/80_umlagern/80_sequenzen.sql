-- ===========================================================================
-- MEDIADB - Stufe F2 / 80: Sequenzen des Umlagerns
--
-- Wiederholbar: legt nur an, was fehlt (Installation und Nachtrag).
-- ===========================================================================
PROMPT
PROMPT === 80 MEDIADB: Sequenzen (Umlagern) ===

ALTER SESSION SET CURRENT_SCHEMA = MEDIADB;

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
  lege_an('MDB_UMLAGERUNG_SEQ', 'CREATE SEQUENCE mdb_umlagerung_seq START WITH 1 INCREMENT BY 1 NOCACHE');
  lege_an('MDB_UMLAGERLAUF_SEQ', 'CREATE SEQUENCE mdb_umlagerlauf_seq START WITH 1 INCREMENT BY 1 NOCACHE');
END;
/
