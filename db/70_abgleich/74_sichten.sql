-- ===========================================================================
-- MEDIADB - Stufe F1 / 74: Sichten des Abgleichs
--
--   MDB_V_TABELLE_QUELLE   die Quellen einer Mediatabelle mit Pfad und dem
--                          letzten fertigen Abgleich
--   MDB_V_ABGLEICH         die Laeufe mit Dauer; LETZTER = J am juengsten
--                          fertigen Lauf je Mediatabelle und Quelle (Adressen
--                          zaehlen je Mediatabelle fuer sich)
--   MDB_V_ABGLEICH_ZEILE   die Befunde der fertigen Laeufe - das sind immer die
--                          des letzten Laufs, ein neuer ersetzt sie
-- ===========================================================================
PROMPT
PROMPT === 74 MEDIADB: Sichten (Abgleich) ===

ALTER SESSION SET CURRENT_SCHEMA = MEDIADB;

CREATE OR REPLACE VIEW mdb_v_tabelle_quelle AS
SELECT z.tabelle,
       q.quelle_id,
       q.name AS quelle,
       q.titel,
       q.art,
       q.verzeichnis,
       d.directory_path AS pfad,
       z.angelegt_am,
       (SELECT MAX(a.abgleich_id)
          FROM mdb_abgleichlauf a
         WHERE a.tabelle = z.tabelle
           AND a.quelle = q.name
           AND a.zustand = 'FERTIG') AS letzter_abgleich
  FROM mdb_tabelle_quelle z
  JOIN mdb_quelle q
    ON q.quelle_id = z.quelle_id
  LEFT JOIN all_directories d
    ON d.directory_name = q.verzeichnis;

COMMENT ON TABLE mdb_v_tabelle_quelle IS 'MediaDB: Quellen je Mediatabelle mit Pfad und letztem Abgleich';

CREATE OR REPLACE VIEW mdb_v_abgleich AS
SELECT a.abgleich_id,
       a.tabelle,
       a.quelle,
       a.art,
       a.gruendlich,
       a.zustand,
       a.beginn,
       a.ende,
       ROUND((EXTRACT(DAY    FROM (a.ende - a.beginn)) * 86400
            + EXTRACT(HOUR   FROM (a.ende - a.beginn)) * 3600
            + EXTRACT(MINUTE FROM (a.ende - a.beginn)) * 60
            + EXTRACT(SECOND FROM (a.ende - a.beginn))) * 1000) AS dauer_ms,
       a.dateien,
       a.verweise,
       a.unveraendert,
       a.neu,
       a.geaendert,
       a.fehlt,
       a.hinweise,
       a.benutzer,
       a.bemerkung,
       CASE WHEN a.zustand = 'FERTIG'
             AND a.abgleich_id = MAX(CASE WHEN a.zustand = 'FERTIG' THEN a.abgleich_id END)
                                 OVER (PARTITION BY a.tabelle,
                                                    CASE WHEN a.art = 'ADRESSEN' THEN '#' ELSE a.quelle END)
            THEN 'J' ELSE 'N' END AS letzter
  FROM mdb_abgleichlauf a;

COMMENT ON TABLE mdb_v_abgleich IS 'MediaDB: Laeufe des Abgleichs mit Dauer; LETZTER = J am juengsten fertigen je Mediatabelle und Quelle';

CREATE OR REPLACE VIEW mdb_v_abgleich_zeile AS
SELECT z.zeile_id,
       z.abgleich_id,
       a.tabelle,
       a.quelle,
       a.art,
       a.gruendlich,
       a.ende AS geprueft_am,
       z.datei,
       z.adresse,
       z.was,
       z.befund,
       z.medium_id,
       z.fassung_id,
       z.kennung,
       z.bezeichnung,
       z.bytes_soll,
       z.bytes_ist,
       z.hinweis
  FROM mdb_abgleich_zeile z
  JOIN mdb_abgleichlauf a
    ON a.abgleich_id = z.abgleich_id
 WHERE a.zustand = 'FERTIG';

COMMENT ON TABLE mdb_v_abgleich_zeile IS 'MediaDB: Befunde des letzten Abgleichs je Mediatabelle und Quelle';
