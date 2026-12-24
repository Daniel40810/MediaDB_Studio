-- ===========================================================================
-- MEDIADB - Stufe A1 / 10: Vorabpruefung
-- Wird von install.sql und deinstall.sql aufgerufen.
-- Erwartet die Substitutionsvariable mdb_bestaetigung.
-- ===========================================================================

PROMPT
PROMPT === 10 Vorabpruefung ===
DECLARE
  n NUMBER;
BEGIN
  IF NVL(UPPER(TRIM('&mdb_bestaetigung')), '-') <> 'JA' THEN
    RAISE_APPLICATION_ERROR(-20100, 'Abgebrochen: nicht mit JA bestaetigt.');
  END IF;

  IF USER NOT IN ('SYSTEM', 'SYS') THEN
    RAISE_APPLICATION_ERROR(-20101, 'Bitte als SYSTEM oder SYS AS SYSDBA ausfuehren (angemeldet: ' || USER || ').');
  END IF;

  IF SYS_CONTEXT('USERENV', 'CON_NAME') = 'CDB$ROOT' THEN
    RAISE_APPLICATION_ERROR(-20102,
      'Bitte direkt mit der PDB verbinden (z. B. system@pdborcl), nicht mit CDB$ROOT.');
  END IF;

  SELECT COUNT(*) INTO n
    FROM v$session
   WHERE username = 'MEDIADB';
  IF n > 0 THEN
    RAISE_APPLICATION_ERROR(-20103,
      'MEDIADB hat noch ' || n || ' offene Sitzung(en) - bitte alle Verbindungen trennen ' ||
      '(SQL Developer, NetBeans, MediaDB_Studio ...).');
  END IF;

  DBMS_OUTPUT.PUT_LINE('OK: ' || USER || ' in ' || SYS_CONTEXT('USERENV', 'CON_NAME') ||
                       ', keine offenen Sitzungen von MEDIADB.');
END;
/
