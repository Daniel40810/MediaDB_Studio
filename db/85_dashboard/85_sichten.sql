-- ===========================================================================
-- MEDIADB - Stufe F3 / 85: Sicht des Dashboards
--
--   MDB_V_ABGLEICHSTAND   je Mediatabelle und zugeordneter Quelle der letzte
--                         fertige Abgleich mit seinen Zahlen - oder nichts, wenn
--                         es noch keinen gab; dazu, wie viele Bytes damals im
--                         Ordner lagen (nur, wenn das Studio ihn gesichtet hat)
--
-- Wie der Ordner heute aussieht, weiss nur ein neuer Abgleich: Die Datenbank
-- kann einen Ordner nicht auflisten.
-- ===========================================================================
PROMPT
PROMPT === 85 MEDIADB: Sicht (Dashboard) ===

ALTER SESSION SET CURRENT_SCHEMA = MEDIADB;

CREATE OR REPLACE VIEW mdb_v_abgleichstand AS
SELECT z.tabelle,
       q.quelle_id,
       q.name AS quelle,
       a.abgleich_id,
       a.art,
       a.gruendlich,
       a.ende,
       a.dateien,
       a.verweise,
       a.unveraendert,
       a.neu,
       a.geaendert,
       a.fehlt,
       a.hinweise,
       o.bytes AS ordner_bytes
  FROM mdb_tabelle_quelle z
  JOIN mdb_quelle q
    ON q.quelle_id = z.quelle_id
  LEFT JOIN (SELECT tabelle,
                    quelle,
                    MAX(abgleich_id) AS abgleich_id
               FROM mdb_abgleichlauf
              WHERE zustand = 'FERTIG'
                AND quelle IS NOT NULL
              GROUP BY tabelle, quelle) j
    ON j.tabelle = z.tabelle
   AND j.quelle = q.name
  LEFT JOIN mdb_abgleichlauf a
    ON a.abgleich_id = j.abgleich_id
  LEFT JOIN (SELECT abgleich_id,
                    SUM(bytes_ist) AS bytes
               FROM (SELECT y.abgleich_id,
                            UPPER(y.datei) AS datei,
                            MAX(y.bytes_ist) AS bytes_ist
                       FROM mdb_abgleich_zeile y
                       JOIN mdb_abgleichlauf r
                         ON r.abgleich_id = y.abgleich_id
                      WHERE r.art = 'ORDNER'
                        AND y.datei IS NOT NULL
                      GROUP BY y.abgleich_id, UPPER(y.datei))
              GROUP BY abgleich_id) o
    ON o.abgleich_id = a.abgleich_id;

COMMENT ON TABLE mdb_v_abgleichstand IS 'MediaDB: je Mediatabelle und Quelle der letzte fertige Abgleich - leer, wenn es noch keinen gab';
