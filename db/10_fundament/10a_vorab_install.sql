-- ===========================================================================
-- MEDIADB - Stufe A1 / 10a: Vorabpruefung, nur fuer die Installation
-- Prueft, bevor etwas geloescht wird, ob der Lauf das Recht auf DBMS_CRYPTO
-- an MEDIADB weitergeben kann, und nennt, was von ORDX und Oracle Text da ist.
-- ===========================================================================

PROMPT
PROMPT === 10a Vorabpruefung der Rechte ===
DECLARE
  n NUMBER;
BEGIN
  IF USER <> 'SYS' THEN
    SELECT COUNT(*) INTO n
      FROM dba_tab_privs
     WHERE owner = 'SYS'
       AND table_name = 'DBMS_CRYPTO'
       AND grantee = USER
       AND privilege = 'EXECUTE'
       AND grantable = 'YES';
    IF n = 0 THEN
      RAISE_APPLICATION_ERROR(-20105,
        USER || ' kann EXECUTE auf DBMS_CRYPTO nicht weitergeben. Bitte einmal als SYS ' ||
        'ausfuehren:  @db/einmalig_als_sys.sql  (oder install.sql als SYS AS SYSDBA starten).');
    END IF;
  END IF;
  DBMS_OUTPUT.PUT_LINE('OK: EXECUTE auf DBMS_CRYPTO kann an MEDIADB gehen.');

  SELECT COUNT(*) INTO n FROM dba_roles WHERE role = 'CTXAPP';
  DBMS_OUTPUT.PUT_LINE(CASE WHEN n = 1 THEN 'OK: Rolle CTXAPP vorhanden.'
                            ELSE 'Hinweis: Rolle CTXAPP fehlt - MEDIADB bekommt sie nicht.' END);

  SELECT COUNT(*) INTO n FROM dba_users WHERE username = 'ORDX';
  DBMS_OUTPUT.PUT_LINE(CASE WHEN n = 1 THEN 'OK: ORDX vorhanden.'
                            ELSE 'Hinweis: ORDX fehlt - MEDIADB bekommt keine Rechte darauf (Entscheidung 10).' END);
END;
/
