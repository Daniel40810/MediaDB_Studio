-- ===========================================================================
-- MediaDB_Studio - einmaliger Schritt als SYS (Entscheidung 5 zu Stufe A)
--
-- MEDIADB rechnet Pruefsummen (SHA-256) in der Datenbank ueber DBMS_CRYPTO.
-- Dieses Recht kann nur SYS vergeben. Damit install.sql als SYSTEM laufen und
-- es bei jeder Neuanlage an MEDIADB weitergeben kann, bekommt SYSTEM es hier
-- einmal mit Weitergaberecht. Mehr tut dieses Skript nicht.
--
-- Aufruf als SYS AS SYSDBA direkt in der PDB, aus dem Projektordner:
--   sqlplus sys@pdborcl as sysdba
--   @db/einmalig_als_sys.sql
--
-- Zuruecknehmen:  REVOKE EXECUTE ON sys.dbms_crypto FROM system;
-- ===========================================================================
SET SERVEROUTPUT ON SIZE UNLIMITED
SET FEEDBACK ON
WHENEVER SQLERROR EXIT SQL.SQLCODE ROLLBACK

BEGIN
  IF USER <> 'SYS' THEN
    RAISE_APPLICATION_ERROR(-20101, 'Bitte als SYS AS SYSDBA ausfuehren (angemeldet: ' || USER || ').');
  END IF;
  IF SYS_CONTEXT('USERENV', 'CON_NAME') = 'CDB$ROOT' THEN
    RAISE_APPLICATION_ERROR(-20102, 'Bitte direkt mit der PDB verbinden (z. B. sys@pdborcl), nicht mit CDB$ROOT.');
  END IF;
END;
/

GRANT EXECUTE ON sys.dbms_crypto TO system WITH GRANT OPTION;

SELECT grantee, privilege, grantable
  FROM dba_tab_privs
 WHERE owner = 'SYS'
   AND table_name = 'DBMS_CRYPTO'
   AND grantee = 'SYSTEM';

PROMPT Erledigt. Weiter als SYSTEM:  @db/install.sql
WHENEVER SQLERROR CONTINUE
