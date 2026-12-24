-- ===========================================================================
-- MEDIADB - Stufe A3 / 41: Tabellen des Ladeprotokolls (Entscheidung 6 zu A3)
--
-- MDB_LADELAUF   Ein Lauf des Laders gegen eine Mediatabelle, mit den Zahlen
--                am Ende: geladen, aktualisiert, unveraendert, Fehler.
-- MDB_LADEZEILE  Je Textdatei eines Laufs eine Zeile mit dem Ergebnis, der
--                Kennung des Mediums, der Zahl der Fassungen und Marken, einem
--                Hinweis (z. B. Kopfzeilen ohne Spalte) und bei FEHLER der
--                Meldung.
--
-- Die Tabelle steht hier nur als Name: Das Protokoll bleibt, auch wenn die
-- Mediatabelle spaeter entfernt wird.
-- ===========================================================================

PROMPT
PROMPT === 41 MEDIADB: Tabellen (Lader) ===

ALTER SESSION SET CURRENT_SCHEMA = MEDIADB;

CREATE TABLE mdb_ladelauf (
  lauf_id        NUMBER(10)     NOT NULL,
  tabelle        VARCHAR2(20)   NOT NULL,
  bemerkung      VARCHAR2(400),
  beginn         TIMESTAMP(3)   DEFAULT SYSTIMESTAMP NOT NULL,
  ende           TIMESTAMP(3),
  zustand        VARCHAR2(10)   DEFAULT 'LAEUFT' NOT NULL,
  geladen        NUMBER(8),
  aktualisiert   NUMBER(8),
  unveraendert   NUMBER(8),
  fehler         NUMBER(8),
  benutzer       VARCHAR2(128),
  CONSTRAINT mdb_ladelauf_pk      PRIMARY KEY (lauf_id),
  CONSTRAINT mdb_ladelauf_zust_ck CHECK (zustand IN ('LAEUFT', 'FERTIG'))
);

COMMENT ON TABLE  mdb_ladelauf         IS 'MediaDB: Laeufe des Laders';
COMMENT ON COLUMN mdb_ladelauf.tabelle IS 'Name der Mediatabelle, in die geladen wurde';
COMMENT ON COLUMN mdb_ladelauf.zustand IS 'LAEUFT bis lauf_beenden, dann FERTIG';

CREATE TABLE mdb_ladezeile (
  zeile_id       NUMBER(12)     NOT NULL,
  lauf_id        NUMBER(10)     NOT NULL,
  quelle         VARCHAR2(30),
  datei          VARCHAR2(255 CHAR),
  kennung        VARCHAR2(60 CHAR),
  ergebnis       VARCHAR2(15)   NOT NULL,
  fassungen      NUMBER(6),
  marken         NUMBER(8),
  hinweis        VARCHAR2(4000),
  meldung        VARCHAR2(4000),
  dauer_ms       NUMBER(10),
  zeitpunkt      TIMESTAMP(3)   DEFAULT SYSTIMESTAMP NOT NULL,
  CONSTRAINT mdb_ladezeile_pk      PRIMARY KEY (zeile_id),
  CONSTRAINT mdb_ladezeile_lauf_fk FOREIGN KEY (lauf_id) REFERENCES mdb_ladelauf (lauf_id) ON DELETE CASCADE,
  CONSTRAINT mdb_ladezeile_erg_ck  CHECK (ergebnis IN ('GELADEN', 'AKTUALISIERT', 'UNVERAENDERT', 'FEHLER'))
);

CREATE INDEX mdb_ladezeile_lauf_ix ON mdb_ladezeile (lauf_id);

COMMENT ON TABLE  mdb_ladezeile          IS 'MediaDB: je Textdatei eines Ladelaufs eine Zeile';
COMMENT ON COLUMN mdb_ladezeile.ergebnis IS 'GELADEN, AKTUALISIERT, UNVERAENDERT oder FEHLER';
COMMENT ON COLUMN mdb_ladezeile.hinweis  IS 'z. B. Kopfzeilen der Textdatei, zu denen es keine Spalte gibt';
COMMENT ON COLUMN mdb_ladezeile.meldung  IS 'bei FEHLER: die Meldung';
