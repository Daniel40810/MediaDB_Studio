-- ===========================================================================
-- MEDIADB - Probedaten / 52: die 40 Standbilder einlagern (Entscheidung 7 zu A3)
-- Je Folge ein JPEG (640 x 360) aus dem Film, zwei Sekunden nach dem Vorspann,
-- erzeugt mit ffmpeg nach medien/standbilder. Der Lader holt es ueber BFILE
-- aus der Quelle STANDBILDER und speichert es als BLOB-Fassung "Standbild"
-- am Medium der Folge.
-- ===========================================================================

PROMPT
PROMPT === 52 Standbilder einlagern ===
DECLARE
  l_geladen      PLS_INTEGER := 0;
  l_aktualisiert PLS_INTEGER := 0;
  l_unveraendert PLS_INTEGER := 0;

  PROCEDURE bild(p_kennung VARCHAR2, p_datei VARCHAR2) IS
    l_ergebnis VARCHAR2(15);
  BEGIN
    l_ergebnis := mdb_laden.einlagern('ERKLAERVIDEO', p_kennung, 'Standbild', 'STANDBILDER', p_datei);
    IF l_ergebnis = 'GELADEN' THEN
      l_geladen := l_geladen + 1;
    ELSIF l_ergebnis = 'AKTUALISIERT' THEN
      l_aktualisiert := l_aktualisiert + 1;
    ELSE
      l_unveraendert := l_unveraendert + 1;
    END IF;
  END bild;
BEGIN
  bild('VIDEOS_ORD/E01', 'e01_studio_rundgang.jpg');
  bild('VIDEOS_ORD/E02', 'e02_studio_verbinden.jpg');
  bild('VIDEOS_ORD/E03', 'e03_studio_archiv_stoebern.jpg');
  bild('VIDEOS_ORD/E04', 'e04_studio_medien_ansehen.jpg');
  bild('VIDEOS_ORD/E05', 'e05_studio_suche_karte.jpg');
  bild('VIDEOS_ORD/E06', 'e06_studio_aehnliche_bilder.jpg');
  bild('VIDEOS_ORD/E07', 'e07_studio_laden_exportieren.jpg');
  bild('VIDEOS_ORD/E08', 'e08_studio_werkstatt_metadaten.jpg');
  bild('VIDEOS_ORD/E09', 'e09_studio_labor_pruefstand.jpg');
  bild('VIDEOS_ORD/E10', 'e10_studio_migration_dashboard.jpg');
  bild('VIDEOS_CTX/E01', 'e01_ctx_rundgang.jpg');
  bild('VIDEOS_CTX/E02', 'e02_ctx_query_labor.jpg');
  bild('VIDEOS_CTX/E03', 'e03_ctx_index_anlegen.jpg');
  bild('VIDEOS_CTX/E04', 'e04_ctx_dokumente.jpg');
  bild('VIDEOS_CTX/E05', 'e05_ctx_preferences.jpg');
  bild('VIDEOS_CTX/E06', 'e06_ctx_thesaurus.jpg');
  bild('VIDEOS_CTX/E07', 'e07_ctx_index_pflegen.jpg');
  bild('VIDEOS_CTX/E08', 'e08_ctx_klassifikation.jpg');
  bild('VIDEOS_CTX/E09', 'e09_ctx_textanalyse.jpg');
  bild('VIDEOS_CTX/E10', 'e10_ctx_sql_konsole.jpg');
  bild('VIDEOS_GEOTIFF/E01', 'e01_geotiff_rundgang.jpg');
  bild('VIDEOS_GEOTIFF/E02', 'e02_geotiff_karte_gelaende.jpg');
  bild('VIDEOS_GEOTIFF/E03', 'e03_geotiff_farben_licht.jpg');
  bild('VIDEOS_GEOTIFF/E04', 'e04_geotiff_ebenen_projekt.jpg');
  bild('VIDEOS_GEOTIFF/E05', 'e05_geotiff_auswertung.jpg');
  bild('VIDEOS_GEOTIFF/E06', 'e06_geotiff_messen_profil.jpg');
  bild('VIDEOS_GEOTIFF/E07', 'e07_geotiff_export.jpg');
  bild('VIDEOS_GEOTIFF/E08', 'e08_geotiff_zwei_zeiten.jpg');
  bild('VIDEOS_GEOTIFF/E09', 'e09_geotiff_koordinaten.jpg');
  bild('VIDEOS_GEOTIFF/E10', 'e10_geotiff_oracle_georaster.jpg');
  bild('VIDEOS_ORADEV/E01', 'e01_oracledev_rundgang.jpg');
  bild('VIDEOS_ORADEV/E02', 'e02_oracledev_ansichten.jpg');
  bild('VIDEOS_ORADEV/E03', 'e03_oracledev_tabellen.jpg');
  bild('VIDEOS_ORADEV/E04', 'e04_oracledev_worksheet.jpg');
  bild('VIDEOS_ORADEV/E05', 'e05_oracledev_diagramme.jpg');
  bild('VIDEOS_ORADEV/E06', 'e06_oracledev_spatial.jpg');
  bild('VIDEOS_ORADEV/E07', 'e07_oracledev_powershell.jpg');
  bild('VIDEOS_ORADEV/E08', 'e08_oracledev_berichte.jpg');
  bild('VIDEOS_ORADEV/E09', 'e09_oracledev_plan_cockpit.jpg');
  bild('VIDEOS_ORADEV/E10', 'e10_oracledev_raster_vektor.jpg');
  COMMIT;
  DBMS_OUTPUT.PUT_LINE('  Standbilder: ' || l_geladen || ' geladen, ' || l_aktualisiert || ' aktualisiert, ' ||
                       l_unveraendert || ' unveraendert');
END;
/
