-- ===========================================================================
-- MEDIADB - Stufe A1 / 14: Verzeichnisobjekte (Entscheidung 8)
--
-- Vier Videoordner der Erklaervideos, nur lesend, und der eigene Ordner
-- medien im Projekt MediaDB_Studio, lesend und schreibend (dort schreibt das
-- Studio spaeter Textdateien, Entscheidung 6). Ab A3 dazu der Unterordner
-- medien\standbilder, nur lesend: die Standbilder der Probedaten. Er erbt die
-- Windows-Rechte von medien.
--
-- Ein Verzeichnisobjekt allein genuegt nicht: Das Windows-Konto des
-- Datenbankdienstes braucht Rechte am Ordner (Befund der Stufe 0). Fuer die
-- Videoordner: tools\rechte_videoordner.cmd, fuer medien:
-- tools\rechte_medienordner.cmd. Ob es reicht, sagt mdb_quellen.zustand.
--
-- Erwartet die Substitutionsvariable mdb_wurzel (Ordner der NetBeans-Projekte).
-- ===========================================================================

PROMPT
PROMPT === 14 Verzeichnisobjekte MEDIADB_* ===

CREATE OR REPLACE DIRECTORY mediadb_videos_ord     AS '&mdb_wurzel.\ORD_Studio\docs\videos';
CREATE OR REPLACE DIRECTORY mediadb_videos_ctx     AS '&mdb_wurzel.\CTX_Studio\docs\videos';
CREATE OR REPLACE DIRECTORY mediadb_videos_geotiff AS '&mdb_wurzel.\GeoTiffReader\docs\videos';
CREATE OR REPLACE DIRECTORY mediadb_videos_oradev  AS '&mdb_wurzel.\Oracle_Developer\docs\videos';
CREATE OR REPLACE DIRECTORY mediadb_medien         AS '&mdb_wurzel.\MediaDB_Studio\medien';
CREATE OR REPLACE DIRECTORY mediadb_standbilder    AS '&mdb_wurzel.\MediaDB_Studio\medien\standbilder';

GRANT READ ON DIRECTORY mediadb_videos_ord     TO mediadb;
GRANT READ ON DIRECTORY mediadb_videos_ctx     TO mediadb;
GRANT READ ON DIRECTORY mediadb_videos_geotiff TO mediadb;
GRANT READ ON DIRECTORY mediadb_videos_oradev  TO mediadb;
GRANT READ, WRITE ON DIRECTORY mediadb_medien  TO mediadb;
GRANT READ ON DIRECTORY mediadb_standbilder    TO mediadb;
