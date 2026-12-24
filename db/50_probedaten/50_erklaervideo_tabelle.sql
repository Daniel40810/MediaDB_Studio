-- ===========================================================================
-- MEDIADB - Probedaten / 50: Mediatabelle ERKLAERVIDEO
-- Legt sie an, wenn es sie noch nicht gibt. Eigene Spalten: REIHE (Pflicht),
-- STAFFEL, STAND und ERSTELLT - die Kopfzeilen gleichen Namens fuellen sie.
-- ===========================================================================

PROMPT
PROMPT === 50 Mediatabelle ERKLAERVIDEO ===
DECLARE
  l_zustand VARCHAR2(10);
BEGIN
  SELECT MAX(zustand) INTO l_zustand FROM mdb_mediatabelle WHERE name = 'ERKLAERVIDEO';
  IF l_zustand = 'ENTWURF' THEN
    -- Rest eines abgebrochenen Laufs: neu entwerfen
    mdb_tabellen.entfernen('ERKLAERVIDEO');
    l_zustand := NULL;
  END IF;
  IF l_zustand IS NULL THEN
    mdb_tabellen.entwerfen('ERKLAERVIDEO', UNISTR('Erkl\00E4rvideos'),
      'Kurze Videos zum Benutzen der Studios, je Folge mit und ohne Stimme');
    mdb_tabellen.spalte('ERKLAERVIDEO', 'REIHE', 'Reihe', 'TEXT', 100, 'J');
    mdb_tabellen.spalte('ERKLAERVIDEO', 'STAFFEL', 'Staffel', 'TEXT', 50);
    mdb_tabellen.spalte('ERKLAERVIDEO', 'STAND', 'Stand der App', 'TEXT', 200);
    mdb_tabellen.spalte('ERKLAERVIDEO', 'ERSTELLT', 'Erstellt am', 'DATUM');
    mdb_tabellen.anlegen('ERKLAERVIDEO');
    DBMS_OUTPUT.PUT_LINE('  ERKLAERVIDEO angelegt.');
  ELSE
    DBMS_OUTPUT.PUT_LINE('  ERKLAERVIDEO gibt es schon: ' || mdb_tabellen.anzahl('ERKLAERVIDEO') || ' Medien.');
  END IF;
END;
/
