-- ===========================================================================
-- MEDIADB - Stufe A1 / 13: Benutzer MEDIADB
--
-- Normale Anmeldung (MediaDB_Studio), nur die Rechte, die das Schema braucht.
-- Kontingent nur auf MEDIADB_DATA.
--
-- CREATE TABLE, SEQUENCE, TRIGGER, VIEW: Der Tabellen-Generator (Stufe A2)
--   legt Mediatabellen aus einem Paket heraus an. In gespeicherten Prozeduren
--   zaehlen Rechte aus Rollen nicht, deshalb direkt.
-- DBMS_CRYPTO: Pruefsummen (SHA-256) im Paket MDB_DATEI.
-- CTXAPP: Volltextindizes legt MEDIADB selbst an (Stufe E).
-- CTX_DDL: Das Paket MDB_SUCHE legt die Einstellungen der Suche an und
--   gleicht die Indizes ab (Stufe E1). In einem Paket zaehlt die Rolle CTXAPP
--   nicht (E0), deshalb EXECUTE auf CTXSYS.CTX_DDL direkt.
-- ORDX: dieselben Rechte, die ORD_DEMO auf ORDX hat (Entscheidung 10). ORDX
--   liest Dateien mit den Rechten des Aufrufers, braucht also selbst keine
--   Rechte auf die Verzeichnisobjekte.
--   Als SYSTEM laesst sich SELECT auf die Sicht ORDX.ORDX_FORMATE nicht
--   weitergeben (ORA-01720: ORDX hat auf ORDSYS.SI_IMAGE_FORMATS kein
--   Weitergaberecht, nur SYS kommt daran vorbei). Der Lauf meldet das als
--   Hinweis und geht weiter. Die elf EXECUTE-Rechte genuegen fuer die Engine.
-- UTL_FILE und DBMS_LOB darf PUBLIC.
-- Erwartet die Substitutionsvariable mdb_pw.
-- ===========================================================================

PROMPT
PROMPT === 13 Benutzer MEDIADB ===

CREATE USER mediadb IDENTIFIED BY "&mdb_pw"
  DEFAULT TABLESPACE mediadb_data
  QUOTA UNLIMITED ON mediadb_data;

GRANT CREATE SESSION,
      CREATE TABLE,
      CREATE VIEW,
      CREATE SEQUENCE,
      CREATE TRIGGER,
      CREATE PROCEDURE,
      CREATE TYPE
   TO mediadb;

GRANT EXECUTE ON sys.dbms_crypto TO mediadb;

DECLARE
  n        NUMBER;
  l_anzahl PLS_INTEGER := 0;
  l_fehlt  PLS_INTEGER := 0;
BEGIN
  SELECT COUNT(*) INTO n FROM dba_roles WHERE role = 'CTXAPP';
  IF n = 1 THEN
    EXECUTE IMMEDIATE 'GRANT CTXAPP TO mediadb';
    DBMS_OUTPUT.PUT_LINE('  GRANT CTXAPP TO mediadb');
    EXECUTE IMMEDIATE 'GRANT EXECUTE ON ctxsys.ctx_ddl TO mediadb';
    DBMS_OUTPUT.PUT_LINE('  GRANT EXECUTE ON ctxsys.ctx_ddl TO mediadb');
  END IF;

  FOR r IN (SELECT privilege, table_name
              FROM dba_tab_privs
             WHERE owner = 'ORDX'
               AND grantee = 'ORD_DEMO'
             ORDER BY table_name, privilege) LOOP
    BEGIN
      EXECUTE IMMEDIATE 'GRANT ' || r.privilege || ' ON ordx."' || r.table_name || '" TO mediadb';
      l_anzahl := l_anzahl + 1;
    EXCEPTION
      WHEN OTHERS THEN
        l_fehlt := l_fehlt + 1;
        DBMS_OUTPUT.PUT_LINE('  Hinweis: ' || r.privilege || ' auf ORDX.' || r.table_name ||
                             ' nicht vergeben - ' || REPLACE(SQLERRM, CHR(10), ' '));
    END;
  END LOOP;
  DBMS_OUTPUT.PUT_LINE('  ' || l_anzahl || ' Rechte auf ORDX an MEDIADB, ' || l_fehlt || ' nicht vergeben');
END;
/
