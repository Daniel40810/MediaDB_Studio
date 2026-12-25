-- ===========================================================================
-- MEDIADB - Stufe A1 bis F2 / 24: Paket MDB_FEHLER, die Fehlernummern des Schemas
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
  -- Die Quelle wird noch von Medien benutzt und laesst sich nicht austragen
  c_quelle_benutzt     CONSTANT PLS_INTEGER := -20908;

  -- Tabellen-Generator (Stufe A2)
  -- Die Mediatabelle steht nicht im Katalog
  c_tabelle_unbekannt  CONSTANT PLS_INTEGER := -20910;
  -- Der Name ist im Katalog oder im Schema schon vergeben
  c_name_belegt        CONSTANT PLS_INTEGER := -20911;
  -- Der Vorgang passt nicht zum Zustand (z. B. anlegen einer angelegten Tabelle)
  c_zustand_falsch     CONSTANT PLS_INTEGER := -20912;
  -- Die Mediatabelle oder Spalte enthaelt Daten
  c_nicht_leer         CONSTANT PLS_INTEGER := -20913;
  -- Die Angaben zu einer eigenen Spalte sind ungueltig
  c_spalte_ungueltig   CONSTANT PLS_INTEGER := -20914;
  -- Die Mediatabelle hat keine eigene Spalte dieses Namens
  c_spalte_unbekannt   CONSTANT PLS_INTEGER := -20915;
  -- Eine DDL-Anweisung des Generators ist gescheitert (MDB_PROTOKOLL nennt sie)
  c_ddl_gescheitert    CONSTANT PLS_INTEGER := -20916;

  -- Lader (Stufe A3)
  -- Der Ladelauf ist unbekannt oder schon beendet
  c_lauf_unbekannt     CONSTANT PLS_INTEGER := -20920;
  -- Die Textdatei ist leer oder hat keine Kopfzeilen
  c_text_ungueltig     CONSTANT PLS_INTEGER := -20921;
  -- Der Wert einer Kopfzeile passt nicht zur Art der Spalte
  c_wert_ungueltig     CONSTANT PLS_INTEGER := -20922;
  -- Die Datei einer Fassung gibt es in der Quelle nicht
  c_fassung_fehlt      CONSTANT PLS_INTEGER := -20923;
  -- Die Mediatabelle hat kein Medium mit dieser Kennung
  c_medium_unbekannt   CONSTANT PLS_INTEGER := -20924;
  -- Bezeichnung oder Adresse einer Fassung ist ungueltig
  c_fassung_ungueltig  CONSTANT PLS_INTEGER := -20925;

  -- Einzelne Medien und Fassungen (Stufe C2)
  -- Die Mediatabelle hat schon ein Medium mit dieser Kennung
  c_kennung_vergeben    CONSTANT PLS_INTEGER := -20926;
  -- Das Medium hat eine Textdatei: Kern, eigene Spalten, Verweise und Hauptfassung kommen aus ihr
  c_aus_textdatei       CONSTANT PLS_INTEGER := -20927;
  -- Die Hauptfassung laesst sich nicht entfernen, solange das Medium andere Fassungen hat
  c_hauptfassung_bleibt CONSTANT PLS_INTEGER := -20928;
  -- Die Mediatabelle hat keine Fassung mit dieser Nummer
  c_fassung_unbekannt   CONSTANT PLS_INTEGER := -20929;

  -- Textdatei eines Mediums schreiben (Stufe C3)
  -- Der Text gehoert nach seinen Kopfzeilen zu einem anderen Medium
  c_text_fremd          CONSTANT PLS_INTEGER := -20930;
  -- Am Ziel gibt es schon eine Datei dieses Namens
  c_datei_vorhanden     CONSTANT PLS_INTEGER := -20931;
  -- Das Medium hat keine Textdatei - oder schon eine, wo keine erwartet wird
  c_textdatei_falsch    CONSTANT PLS_INTEGER := -20932;

  -- Volltextsuche (Stufe E1)
  -- Eine Anweisung von Oracle Text ist gescheitert (Einstellungen, Index, Abgleich)
  c_suche_gescheitert   CONSTANT PLS_INTEGER := -20933;

  -- Eigenschaften der Fassungen (Stufe E3)
  -- Was als Eigenschaften abgelegt werden soll, ist leer oder kein JSON
  c_eigenschaften_falsch CONSTANT PLS_INTEGER := -20934;

  -- Abgleich mit den Ordnern (Stufe F1)
  -- Einen Abgleich mit dieser Nummer gibt es nicht
  c_abgleich_unbekannt  CONSTANT PLS_INTEGER := -20940;
  -- Der Abgleich ist schon beendet oder von anderer Art, als der Aufruf verlangt
  c_abgleich_falsch     CONSTANT PLS_INTEGER := -20941;

  -- Umlagern zwischen den Speicherarten (Stufe F2)
  -- Die Speicherart der Fassung passt nicht zur Richtung des Umlagerns
  c_umlagern_falsch     CONSTANT PLS_INTEGER := -20942;
  -- Der Inhalt ist anders, als die Fassung ihn kennt (SHA-256) - umgelagert wird nichts
  c_inhalt_anders       CONSTANT PLS_INTEGER := -20943;
END mdb_fehler;
/
SHOW ERRORS PACKAGE mediadb.mdb_fehler
