-- ===========================================================================
-- MEDIADB - Probedaten / 51: die 40 Erklaerfolgen laden
-- Ein Ladelauf ueber die Textdateien der vier Videoordner (Entscheidung 1 zu
-- A3: der Aufrufer nennt die Dateien). Erzeugt aus den vier videos.json; die
-- Namen sind ASCII. Ein Fehler in einer Datei bricht den Lauf nicht ab, wohl
-- aber dieses Skript am Ende.
-- ===========================================================================

PROMPT
PROMPT === 51 Erklaerfolgen laden ===
DECLARE
  l_lauf   NUMBER;
  l_fehler NUMBER;
BEGIN
  l_lauf := mdb_laden.lauf_beginnen('ERKLAERVIDEO', 'Probedaten: 40 Erklaerfolgen aus vier Videoordnern');
  mdb_laden.lade(l_lauf, 'VIDEOS_ORD', 'e01_studio_rundgang.txt');
  mdb_laden.lade(l_lauf, 'VIDEOS_ORD', 'e02_studio_verbinden.txt');
  mdb_laden.lade(l_lauf, 'VIDEOS_ORD', 'e03_studio_archiv_stoebern.txt');
  mdb_laden.lade(l_lauf, 'VIDEOS_ORD', 'e04_studio_medien_ansehen.txt');
  mdb_laden.lade(l_lauf, 'VIDEOS_ORD', 'e05_studio_suche_karte.txt');
  mdb_laden.lade(l_lauf, 'VIDEOS_ORD', 'e06_studio_aehnliche_bilder.txt');
  mdb_laden.lade(l_lauf, 'VIDEOS_ORD', 'e07_studio_laden_exportieren.txt');
  mdb_laden.lade(l_lauf, 'VIDEOS_ORD', 'e08_studio_werkstatt_metadaten.txt');
  mdb_laden.lade(l_lauf, 'VIDEOS_ORD', 'e09_studio_labor_pruefstand.txt');
  mdb_laden.lade(l_lauf, 'VIDEOS_ORD', 'e10_studio_migration_dashboard.txt');
  mdb_laden.lade(l_lauf, 'VIDEOS_CTX', 'e01_ctx_rundgang.txt');
  mdb_laden.lade(l_lauf, 'VIDEOS_CTX', 'e02_ctx_query_labor.txt');
  mdb_laden.lade(l_lauf, 'VIDEOS_CTX', 'e03_ctx_index_anlegen.txt');
  mdb_laden.lade(l_lauf, 'VIDEOS_CTX', 'e04_ctx_dokumente.txt');
  mdb_laden.lade(l_lauf, 'VIDEOS_CTX', 'e05_ctx_preferences.txt');
  mdb_laden.lade(l_lauf, 'VIDEOS_CTX', 'e06_ctx_thesaurus.txt');
  mdb_laden.lade(l_lauf, 'VIDEOS_CTX', 'e07_ctx_index_pflegen.txt');
  mdb_laden.lade(l_lauf, 'VIDEOS_CTX', 'e08_ctx_klassifikation.txt');
  mdb_laden.lade(l_lauf, 'VIDEOS_CTX', 'e09_ctx_textanalyse.txt');
  mdb_laden.lade(l_lauf, 'VIDEOS_CTX', 'e10_ctx_sql_konsole.txt');
  mdb_laden.lade(l_lauf, 'VIDEOS_GEOTIFF', 'e01_geotiff_rundgang.txt');
  mdb_laden.lade(l_lauf, 'VIDEOS_GEOTIFF', 'e02_geotiff_karte_gelaende.txt');
  mdb_laden.lade(l_lauf, 'VIDEOS_GEOTIFF', 'e03_geotiff_farben_licht.txt');
  mdb_laden.lade(l_lauf, 'VIDEOS_GEOTIFF', 'e04_geotiff_ebenen_projekt.txt');
  mdb_laden.lade(l_lauf, 'VIDEOS_GEOTIFF', 'e05_geotiff_auswertung.txt');
  mdb_laden.lade(l_lauf, 'VIDEOS_GEOTIFF', 'e06_geotiff_messen_profil.txt');
  mdb_laden.lade(l_lauf, 'VIDEOS_GEOTIFF', 'e07_geotiff_export.txt');
  mdb_laden.lade(l_lauf, 'VIDEOS_GEOTIFF', 'e08_geotiff_zwei_zeiten.txt');
  mdb_laden.lade(l_lauf, 'VIDEOS_GEOTIFF', 'e09_geotiff_koordinaten.txt');
  mdb_laden.lade(l_lauf, 'VIDEOS_GEOTIFF', 'e10_geotiff_oracle_georaster.txt');
  mdb_laden.lade(l_lauf, 'VIDEOS_ORADEV', 'e01_oracledev_rundgang.txt');
  mdb_laden.lade(l_lauf, 'VIDEOS_ORADEV', 'e02_oracledev_ansichten.txt');
  mdb_laden.lade(l_lauf, 'VIDEOS_ORADEV', 'e03_oracledev_tabellen.txt');
  mdb_laden.lade(l_lauf, 'VIDEOS_ORADEV', 'e04_oracledev_worksheet.txt');
  mdb_laden.lade(l_lauf, 'VIDEOS_ORADEV', 'e05_oracledev_diagramme.txt');
  mdb_laden.lade(l_lauf, 'VIDEOS_ORADEV', 'e06_oracledev_spatial.txt');
  mdb_laden.lade(l_lauf, 'VIDEOS_ORADEV', 'e07_oracledev_powershell.txt');
  mdb_laden.lade(l_lauf, 'VIDEOS_ORADEV', 'e08_oracledev_berichte.txt');
  mdb_laden.lade(l_lauf, 'VIDEOS_ORADEV', 'e09_oracledev_plan_cockpit.txt');
  mdb_laden.lade(l_lauf, 'VIDEOS_ORADEV', 'e10_oracledev_raster_vektor.txt');
  mdb_laden.lauf_beenden(l_lauf);

  FOR z IN (SELECT quelle, datei, kennung, ergebnis, fassungen, marken, dauer_ms, hinweis, meldung
              FROM mdb_ladezeile
             WHERE lauf_id = l_lauf
             ORDER BY zeile_id) LOOP
    DBMS_OUTPUT.PUT_LINE('  ' || RPAD(NVL(z.kennung, z.quelle || '/?'), 20) || RPAD(z.ergebnis, 14) ||
                         LPAD(NVL(TO_CHAR(z.fassungen), '-'), 2) || ' Fassungen ' || LPAD(NVL(TO_CHAR(z.marken), '-'), 3) ||
                         ' Marken ' || LPAD(z.dauer_ms, 6) || ' ms  ' || z.datei ||
                         CASE WHEN z.meldung IS NOT NULL THEN ' - ' || z.meldung END);
  END LOOP;
  FOR h IN (SELECT hinweis, COUNT(*) AS anzahl
              FROM mdb_ladezeile
             WHERE lauf_id = l_lauf
               AND hinweis IS NOT NULL
             GROUP BY hinweis) LOOP
    DBMS_OUTPUT.PUT_LINE('  Hinweis (' || h.anzahl || ' Dateien): ' || h.hinweis);
  END LOOP;
  FOR l IN (SELECT geladen, aktualisiert, unveraendert, fehler FROM mdb_ladelauf WHERE lauf_id = l_lauf) LOOP
    DBMS_OUTPUT.PUT_LINE('  Lauf ' || l_lauf || ': ' || l.geladen || ' geladen, ' || l.aktualisiert || ' aktualisiert, ' ||
                         l.unveraendert || ' unveraendert, ' || l.fehler || ' Fehler');
    l_fehler := l.fehler;
  END LOOP;
  IF l_fehler > 0 THEN
    RAISE_APPLICATION_ERROR(-20191, l_fehler || ' Textdateien liessen sich nicht laden, siehe oben.');
  END IF;
END;
/
