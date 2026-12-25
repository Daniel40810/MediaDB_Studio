-- ===========================================================================
-- MEDIADB - Probedaten / 59: Ergebnis
-- Zeigt, was in ERKLAERVIDEO liegt, und bricht ab, wenn die Zahlen nicht
-- stimmen: 40 Medien, 80 Fassungen als BFILE, 40 als BLOB, 1 als URL.
-- ===========================================================================

PROMPT
PROMPT === 59 Ergebnis ===
COLUMN reihe FORMAT A40
SELECT reihe, COUNT(*) AS medien, ROUND(SUM(dauer_ms) / 1000) AS sekunden, SUM(fassungen) AS fassungen, SUM(marken) AS marken
  FROM erklaervideo_v
 GROUP BY reihe
 ORDER BY reihe;

SELECT speicherart, COUNT(*) AS fassungen, ROUND(SUM(bytes) / 1024 / 1024, 1) AS mb
  FROM erklaervideo_fassung
 GROUP BY speicherart
 ORDER BY speicherart;

SELECT art, COUNT(*) AS marken
  FROM erklaervideo_marke
 GROUP BY art
 ORDER BY art;

DECLARE
  l_medien NUMBER;
  l_bfile  NUMBER;
  l_blob   NUMBER;
  l_url    NUMBER;
BEGIN
  SELECT COUNT(*) INTO l_medien FROM erklaervideo;
  SELECT COUNT(CASE speicherart WHEN 'BFILE' THEN 1 END),
         COUNT(CASE speicherart WHEN 'BLOB' THEN 1 END),
         COUNT(CASE speicherart WHEN 'URL' THEN 1 END)
    INTO l_bfile, l_blob, l_url
    FROM erklaervideo_fassung;
  DBMS_OUTPUT.PUT_LINE('  ' || l_medien || ' Medien, Fassungen: ' || l_bfile || ' BFILE, ' || l_blob ||
                       ' BLOB, ' || l_url || ' URL');
  IF l_medien <> 40 OR l_bfile <> 80 OR l_blob <> 40 OR l_url <> 1 THEN
    RAISE_APPLICATION_ERROR(-20192, 'Erwartet: 40 Medien, 80 BFILE, 40 BLOB, 1 URL.');
  END IF;
END;
/

PROMPT Eigenschaften der Fassungen (seit E3: BLOB und BFILE liest ORDX beim Laden, Adressen spaeter das Studio):
COLUMN art    FORMAT A20
COLUMN format FORMAT A12
SELECT NVL(eig_art, '(nicht gelesen)') AS art, eig_format AS format, COUNT(*) AS fassungen
  FROM erklaervideo_fassung_v
 GROUP BY eig_art, eig_format
 ORDER BY 1, 2;
