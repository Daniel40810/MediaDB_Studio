-- ===========================================================================
-- MEDIADB - Stufe A1 / 11: Aufraeumen
-- Entfernt den Benutzer MEDIADB, alle Verzeichnisobjekte, deren Name mit
-- MEDIADB_ beginnt (auch ein liegengebliebenes MEDIADB_INV_TMP aus dem
-- Inventar), und den Tablespace MEDIADB_DATA, soweit vorhanden. Wird von
-- install.sql (vor dem Neuanlegen) und von deinstall.sql aufgerufen.
-- Dateien auf der Platte bleiben.
-- ===========================================================================

PROMPT
PROMPT === 11 Aufraeumen ===
DECLARE
  l_anzahl PLS_INTEGER := 0;

  PROCEDURE ddl(p_sql VARCHAR2) IS
  BEGIN
    EXECUTE IMMEDIATE p_sql;
    DBMS_OUTPUT.PUT_LINE('  ' || p_sql);
    l_anzahl := l_anzahl + 1;
  END ddl;
BEGIN
  FOR u IN (SELECT username FROM dba_users WHERE username = 'MEDIADB') LOOP
    ddl('DROP USER ' || u.username || ' CASCADE');
  END LOOP;

  FOR d IN (SELECT directory_name
              FROM dba_directories
             WHERE directory_name LIKE 'MEDIADB\_%' ESCAPE '\'
             ORDER BY directory_name) LOOP
    ddl('DROP DIRECTORY ' || d.directory_name);
  END LOOP;

  FOR t IN (SELECT tablespace_name
              FROM dba_tablespaces
             WHERE tablespace_name = 'MEDIADB_DATA') LOOP
    ddl('DROP TABLESPACE ' || t.tablespace_name ||
        ' INCLUDING CONTENTS AND DATAFILES CASCADE CONSTRAINTS');
  END LOOP;

  IF l_anzahl = 0 THEN
    DBMS_OUTPUT.PUT_LINE('  nichts zu entfernen');
  END IF;
END;
/
