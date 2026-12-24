-- ===========================================================================
-- MEDIADB - Stufe A1, A3 / 28: Die sechs Quellen eintragen
--
-- Vier Videoordner der Erklaervideos (nur lesen, Probedatei videos.json) und
-- der eigene Ordner medien (schreiben), ab A3 der Ordner der Standbilder (nur
-- lesen). Umlaute stehen als UNISTR, damit die
-- Skripte reines ASCII bleiben.
-- Danach nennt der Lauf den Zustand jeder Quelle. Ein Zustand ungleich OK
-- bricht die Installation nicht ab: Windows-Rechte lassen sich nachholen.
-- ===========================================================================

PROMPT
PROMPT === 28 MEDIADB: Quellen eintragen ===

BEGIN
  mediadb.mdb_quellen.eintragen('VIDEOS_ORD', UNISTR('Erkl\00E4rvideos ORD_Studio'),
    'MEDIADB_VIDEOS_ORD', 'LESEN', 'videos.json', 'ORD_Studio\docs\videos');
  mediadb.mdb_quellen.eintragen('VIDEOS_CTX', UNISTR('Erkl\00E4rvideos CTX Studio'),
    'MEDIADB_VIDEOS_CTX', 'LESEN', 'videos.json', 'CTX_Studio\docs\videos');
  mediadb.mdb_quellen.eintragen('VIDEOS_GEOTIFF', UNISTR('Erkl\00E4rvideos GeoTIFF Studio'),
    'MEDIADB_VIDEOS_GEOTIFF', 'LESEN', 'videos.json', 'GeoTiffReader\docs\videos');
  mediadb.mdb_quellen.eintragen('VIDEOS_ORADEV', UNISTR('Erkl\00E4rvideos Oracle_Developer'),
    'MEDIADB_VIDEOS_ORADEV', 'LESEN', 'videos.json', 'Oracle_Developer\docs\videos');
  mediadb.mdb_quellen.eintragen('MEDIEN', 'Eigene Medien von MediaDB_Studio',
    'MEDIADB_MEDIEN', 'SCHREIBEN', NULL, 'MediaDB_Studio\medien');
  mediadb.mdb_quellen.eintragen('STANDBILDER', UNISTR('Standbilder der Erkl\00E4rvideos'),
    'MEDIADB_STANDBILDER', 'LESEN', 'e01_ctx_rundgang.jpg', 'MediaDB_Studio\medien\standbilder');
  COMMIT;
END;
/

PROMPT
PROMPT Zustand der Quellen:
DECLARE
  l_zustand VARCHAR2(20);
  l_hinweis VARCHAR2(4000);
BEGIN
  FOR q IN (SELECT name, art FROM mediadb.mdb_quelle ORDER BY quelle_id) LOOP
    mediadb.mdb_quellen.pruefen(q.name, l_zustand, l_hinweis);
    DBMS_OUTPUT.PUT_LINE('  ' || RPAD(q.name, 16) || RPAD(q.art, 11) || RPAD(l_zustand, 20) || l_hinweis);
  END LOOP;
END;
/
