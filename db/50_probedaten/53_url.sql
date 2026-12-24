-- ===========================================================================
-- MEDIADB - Probedaten / 53: die URL-Probe (Entscheidung 8 zu A3)
-- Eine Fassung der Folge VIDEOS_CTX/E01 zeigt auf ihr Standbild im
-- oeffentlichen GitHub-Repo. Die Datenbank ruft die Adresse nicht ab - sie
-- speichert sie; abrufen wird sie das Studio. Erreichbar ist sie, sobald
-- medien/standbilder gepusht ist.
-- ===========================================================================

PROMPT
PROMPT === 53 URL-Probe ===
DECLARE
  l_ergebnis VARCHAR2(15);
BEGIN
  l_ergebnis := mdb_laden.verweisen('ERKLAERVIDEO', 'VIDEOS_CTX/E01', 'Standbild im Netz',
    'https://raw.githubusercontent.com/Daniel40810/MediaDB_Studio/main/medien/standbilder/e01_ctx_rundgang.jpg');
  COMMIT;
  DBMS_OUTPUT.PUT_LINE('  VIDEOS_CTX/E01, Fassung "Standbild im Netz": ' || l_ergebnis);
END;
/
