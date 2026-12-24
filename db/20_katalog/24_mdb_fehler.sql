-- ===========================================================================
-- MEDIADB - Stufe A1 / 24: Paket MDB_FEHLER, die Fehlernummern des Schemas
--
-- MEDIADB meldet eigene Fehler im Bereich ORA-20900 bis ORA-20949 (ORDX nutzt
-- 207xx, das Kuestenarchiv 208xx). Der Text nennt immer, was zu tun ist.
-- Nur Konstanten, kein Rumpf.
-- ===========================================================================

PROMPT
PROMPT === 24 MEDIADB: Paket MDB_FEHLER ===

ALTER SESSION SET CURRENT_SCHEMA = MEDIADB;

CREATE OR REPLACE PACKAGE mdb_fehler AUTHID DEFINER AS
  -- Die Quelle ist nicht eingetragen
  c_quelle_unbekannt   CONSTANT PLS_INTEGER := -20901;
  -- Das Verzeichnisobjekt fehlt oder MEDIADB hat nicht die noetigen Rechte darauf
  c_verzeichnis_fehlt  CONSTANT PLS_INTEGER := -20902;
  -- Der Datenbankdienst kann den Ordner nicht lesen (Windows-Rechte)
  c_nicht_lesbar       CONSTANT PLS_INTEGER := -20903;
  -- Die Datei gibt es in der Quelle nicht
  c_datei_fehlt        CONSTANT PLS_INTEGER := -20904;
  -- Die Quelle ist nur zum Lesen eingetragen
  c_nur_lesen          CONSTANT PLS_INTEGER := -20905;
  -- Name, Art oder Dateiname ist ungueltig
  c_angabe_ungueltig   CONSTANT PLS_INTEGER := -20906;
  -- Name oder Verzeichnisobjekt ist schon als Quelle eingetragen
  c_schon_eingetragen  CONSTANT PLS_INTEGER := -20907;
END mdb_fehler;
/
SHOW ERRORS PACKAGE mediadb.mdb_fehler
