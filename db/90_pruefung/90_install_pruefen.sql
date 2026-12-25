-- ===========================================================================
-- MEDIADB - Stufe A1 bis A3 / 90: Installation pruefen (als SYSTEM oder SYS)
-- Zeigt, was angelegt wurde, und bricht mit Fehler ab, wenn Objekte ungueltig
-- sind, die Version nicht stimmt, eine der sechs Quellen fehlt oder MEDIADB
-- ein Recht auf einem Verzeichnisobjekt fehlt.
-- ===========================================================================

PROMPT
PROMPT === 90.1 Benutzer ===
SELECT username, account_status, default_tablespace
  FROM dba_users
 WHERE username = 'MEDIADB';

PROMPT
PROMPT === 90.2 Systemrechte und Rollen ===
SELECT privilege AS recht
  FROM dba_sys_privs
 WHERE grantee = 'MEDIADB'
UNION ALL
SELECT 'Rolle ' || granted_role
  FROM dba_role_privs
 WHERE grantee = 'MEDIADB'
 ORDER BY 1;

PROMPT
PROMPT === 90.3 Objektrechte ===
COLUMN table_name FORMAT A40
SELECT owner, table_name, privilege
  FROM dba_tab_privs
 WHERE grantee = 'MEDIADB'
 ORDER BY owner, table_name, privilege;

PROMPT
PROMPT === 90.4 Tablespace ===
COLUMN file_name FORMAT A80
SELECT tablespace_name, file_name,
       ROUND(bytes / 1024 / 1024)    AS mb,
       autoextensible,
       ROUND(maxbytes / 1024 / 1024) AS max_mb
  FROM dba_data_files
 WHERE tablespace_name = 'MEDIADB_DATA';

PROMPT
PROMPT === 90.5 Quellen ===
COLUMN name FORMAT A16
COLUMN verzeichnis FORMAT A24
COLUMN art FORMAT A10
COLUMN rechte FORMAT A12
COLUMN pfad FORMAT A90
SELECT q.name, q.verzeichnis, q.art,
       (SELECT LISTAGG(p.privilege, ', ') WITHIN GROUP (ORDER BY p.privilege)
          FROM dba_tab_privs p
         WHERE p.table_name = q.verzeichnis
           AND p.grantee = 'MEDIADB') AS rechte,
       d.directory_path AS pfad
  FROM mediadb.mdb_quelle q
  LEFT JOIN dba_directories d
    ON d.directory_name = q.verzeichnis
 ORDER BY q.quelle_id;

PROMPT
PROMPT === 90.6 Objekte ===
SELECT object_type, COUNT(*) AS anzahl,
       SUM(CASE WHEN status <> 'VALID' THEN 1 ELSE 0 END) AS ungueltig
  FROM dba_objects
 WHERE owner = 'MEDIADB'
 GROUP BY object_type
 ORDER BY object_type;

PROMPT
PROMPT === 90.7 Ergebnis ===
DECLARE
  l_ungueltig NUMBER;
  l_quellen   NUMBER;
  l_rechte    NUMBER;
  l_version   VARCHAR2(50);
  l_fehler    PLS_INTEGER := 0;

  PROCEDURE melde(p_ok BOOLEAN, p_text VARCHAR2) IS
  BEGIN
    DBMS_OUTPUT.PUT_LINE(CASE WHEN p_ok THEN '  OK      ' ELSE '  FEHLER  ' END || p_text);
    IF NOT p_ok THEN
      l_fehler := l_fehler + 1;
    END IF;
  END melde;
BEGIN
  SELECT COUNT(*) INTO l_ungueltig
    FROM dba_objects
   WHERE owner = 'MEDIADB'
     AND status <> 'VALID';
  melde(l_ungueltig = 0, 'ungueltige Objekte: ' || l_ungueltig);
  FOR e IN (SELECT name, type, line, text
              FROM dba_errors
             WHERE owner = 'MEDIADB'
             ORDER BY name, type, sequence) LOOP
    DBMS_OUTPUT.PUT_LINE('            ' || e.name || ' (' || e.type || ') Zeile ' || e.line || ': ' ||
                         REPLACE(e.text, CHR(10), ' '));
  END LOOP;

  BEGIN
    EXECUTE IMMEDIATE 'SELECT mediadb.mdb_info.version FROM dual' INTO l_version;
  EXCEPTION
    WHEN OTHERS THEN
      l_version := SUBSTR(SQLERRM, 1, 50);
  END;
  melde(l_version = '0.6.0', 'mdb_info.version: ' || l_version);

  SELECT COUNT(*) INTO l_quellen
    FROM mediadb.mdb_quelle
   WHERE name IN ('VIDEOS_ORD', 'VIDEOS_CTX', 'VIDEOS_GEOTIFF', 'VIDEOS_ORADEV', 'MEDIEN', 'STANDBILDER');
  melde(l_quellen = 6, 'Quellen eingetragen: ' || l_quellen || ' von 6');

  SELECT COUNT(*) INTO l_rechte
    FROM dba_tab_privs
   WHERE grantee = 'MEDIADB'
     AND ((table_name LIKE 'MEDIADB\_VIDEOS\_%' ESCAPE '\' AND privilege = 'READ')
       OR (table_name = 'MEDIADB_STANDBILDER' AND privilege = 'READ')
       OR (table_name = 'MEDIADB_MEDIEN' AND privilege IN ('READ', 'WRITE')));
  melde(l_rechte = 7, 'Rechte auf den Verzeichnisobjekten: ' || l_rechte || ' von 7');

  SELECT COUNT(*) INTO l_rechte
    FROM dba_tab_privs
   WHERE grantee = 'MEDIADB'
     AND owner = 'SYS'
     AND table_name = 'DBMS_CRYPTO'
     AND privilege = 'EXECUTE';
  melde(l_rechte = 1, 'EXECUTE auf DBMS_CRYPTO');

  IF l_fehler > 0 THEN
    RAISE_APPLICATION_ERROR(-20190, 'Die Installation ist unvollstaendig: ' || l_fehler || ' Fehler, siehe oben.');
  END IF;
END;
/
