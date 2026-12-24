-- ===========================================================================
-- MEDIADB - Stufe A2 / 34: Sichten des Katalogs fuer Mediatabellen
--
-- MDB_V_MEDIATABELLE  Die Mediatabellen mit der Zahl ihrer eigenen Spalten.
--                     Die Zahl der Medien nennt mdb_tabellen.anzahl(name).
-- ===========================================================================

PROMPT
PROMPT === 34 MEDIADB: Sichten (Generator) ===

ALTER SESSION SET CURRENT_SCHEMA = MEDIADB;

CREATE OR REPLACE VIEW mdb_v_mediatabelle AS
SELECT t.tabelle_id,
       t.name,
       t.titel,
       t.beschreibung,
       t.zustand,
       (SELECT COUNT(*)
          FROM mdb_spalte s
         WHERE s.tabelle_id = t.tabelle_id) AS eigene_spalten,
       t.angelegt_am,
       t.erzeugt_am,
       t.geaendert_am
  FROM mdb_mediatabelle t;

COMMENT ON TABLE mdb_v_mediatabelle IS 'MediaDB: Mediatabellen mit der Zahl ihrer eigenen Spalten';
