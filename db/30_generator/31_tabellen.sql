-- ===========================================================================
-- MEDIADB - Stufe A2 / 31: Tabellen des Katalogs fuer Mediatabellen
--
-- MDB_MEDIATABELLE  Das Verzeichnis der Mediatabellen. Eine Zeile beginnt als
--                   ENTWURF (Name, Titel, eigene Spalten) und wird ANGELEGT,
--                   sobald mdb_tabellen.anlegen die Tabellen erzeugt hat.
-- MDB_SPALTE        Die eigenen Spalten einer Mediatabelle (Entscheidung 8 zu
--                   Stufe A): TEXT, ZAHL, DATUM, JANEIN oder AUSWAHL.
-- MDB_PROTOKOLL     Jede DDL-Anweisung, die der Generator ausgefuehrt hat
--                   (Entscheidung 6 zu A2) - auch die gescheiterten.
--
-- Aus einer Mediatabelle X entstehen die Tabellen X, X_FASSUNG und X_MARKE
-- (33_mdb_tabellen.sql). Sie stehen nicht hier, der Generator erzeugt sie.
--
-- Die Pruefbedingungen auf Namen benutzen TRANSLATE statt REGEXP_LIKE: Bereiche
-- wie [A-Z] richten sich in regulaeren Ausdruecken nach NLS_SORT, und in einer
-- deutschen Sitzung liegen dort auch Kleinbuchstaben und Umlaute (Befund A2).
-- ===========================================================================

PROMPT
PROMPT === 31 MEDIADB: Tabellen (Generator) ===

ALTER SESSION SET CURRENT_SCHEMA = MEDIADB;

CREATE TABLE mdb_mediatabelle (
  tabelle_id     NUMBER(10)     NOT NULL,
  name           VARCHAR2(20)   NOT NULL,
  titel          VARCHAR2(200)  NOT NULL,
  beschreibung   VARCHAR2(4000),
  zustand        VARCHAR2(10)   DEFAULT 'ENTWURF' NOT NULL,
  angelegt_am    DATE           DEFAULT SYSDATE NOT NULL,
  erzeugt_am     DATE,
  geaendert_am   DATE,
  CONSTRAINT mdb_mediatabelle_pk      PRIMARY KEY (tabelle_id),
  CONSTRAINT mdb_mediatabelle_name_uk UNIQUE (name),
  CONSTRAINT mdb_mediatabelle_name_ck CHECK (TRANSLATE(name, '#ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789_', '#') IS NULL
    AND TRANSLATE(SUBSTR(name, 1, 1), '#0123456789_', '#') IS NOT NULL),
  CONSTRAINT mdb_mediatabelle_zust_ck CHECK (zustand IN ('ENTWURF', 'ANGELEGT'))
);

COMMENT ON TABLE  mdb_mediatabelle             IS 'MediaDB: Verzeichnis der Mediatabellen (Entwurf oder angelegt)';
COMMENT ON COLUMN mdb_mediatabelle.name        IS 'Name der Mediatabelle in Grossbuchstaben; daraus entstehen NAME, NAME_FASSUNG und NAME_MARKE';
COMMENT ON COLUMN mdb_mediatabelle.zustand     IS 'ENTWURF = nur im Katalog, ANGELEGT = die Tabellen gibt es';
COMMENT ON COLUMN mdb_mediatabelle.angelegt_am IS 'Zeitpunkt des Entwurfs';
COMMENT ON COLUMN mdb_mediatabelle.erzeugt_am  IS 'Zeitpunkt, zu dem die Tabellen erzeugt wurden';

CREATE TABLE mdb_spalte (
  spalte_id      NUMBER(10)     NOT NULL,
  tabelle_id     NUMBER(10)     NOT NULL,
  name           VARCHAR2(30)   NOT NULL,
  titel          VARCHAR2(200)  NOT NULL,
  art            VARCHAR2(10)   NOT NULL,
  laenge         NUMBER(4),
  pflicht        CHAR(1)        DEFAULT 'N' NOT NULL,
  auswahl        VARCHAR2(4000),
  position       NUMBER(4)      NOT NULL,
  zustand        VARCHAR2(10)   DEFAULT 'ENTWURF' NOT NULL,
  angelegt_am    DATE           DEFAULT SYSDATE NOT NULL,
  CONSTRAINT mdb_spalte_pk      PRIMARY KEY (spalte_id),
  CONSTRAINT mdb_spalte_tab_fk  FOREIGN KEY (tabelle_id) REFERENCES mdb_mediatabelle (tabelle_id) ON DELETE CASCADE,
  CONSTRAINT mdb_spalte_name_uk UNIQUE (tabelle_id, name),
  CONSTRAINT mdb_spalte_name_ck CHECK (TRANSLATE(name, '#ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789_', '#') IS NULL
    AND TRANSLATE(SUBSTR(name, 1, 1), '#0123456789_', '#') IS NOT NULL),
  CONSTRAINT mdb_spalte_art_ck  CHECK (art IN ('TEXT', 'ZAHL', 'DATUM', 'JANEIN', 'AUSWAHL')),
  CONSTRAINT mdb_spalte_len_ck  CHECK ((art = 'TEXT' AND laenge BETWEEN 1 AND 4000) OR (art <> 'TEXT' AND laenge IS NULL)),
  CONSTRAINT mdb_spalte_pfl_ck  CHECK (pflicht IN ('J', 'N')),
  CONSTRAINT mdb_spalte_ausw_ck CHECK ((art = 'AUSWAHL' AND auswahl IS NOT NULL) OR (art <> 'AUSWAHL' AND auswahl IS NULL)),
  CONSTRAINT mdb_spalte_zust_ck CHECK (zustand IN ('ENTWURF', 'ANGELEGT'))
);

COMMENT ON TABLE  mdb_spalte          IS 'MediaDB: eigene Spalten der Mediatabellen';
COMMENT ON COLUMN mdb_spalte.art      IS 'TEXT, ZAHL, DATUM, JANEIN oder AUSWAHL';
COMMENT ON COLUMN mdb_spalte.laenge   IS 'nur TEXT: Laenge in Zeichen, 1 bis 4000';
COMMENT ON COLUMN mdb_spalte.pflicht  IS 'J = die Spalte muss gefuellt sein';
COMMENT ON COLUMN mdb_spalte.auswahl  IS 'nur AUSWAHL: die erlaubten Werte, getrennt durch |';
COMMENT ON COLUMN mdb_spalte.zustand  IS 'ENTWURF = vorgemerkt, ANGELEGT = die Spalte gibt es in der Tabelle';

CREATE TABLE mdb_protokoll (
  protokoll_id   NUMBER(12)     NOT NULL,
  zeitpunkt      TIMESTAMP(3)   DEFAULT SYSTIMESTAMP NOT NULL,
  tabelle        VARCHAR2(20)   NOT NULL,
  vorgang        VARCHAR2(20)   NOT NULL,
  anweisung      CLOB,
  ergebnis       VARCHAR2(10)   NOT NULL,
  meldung        VARCHAR2(4000),
  benutzer       VARCHAR2(128),
  CONSTRAINT mdb_protokoll_pk     PRIMARY KEY (protokoll_id),
  CONSTRAINT mdb_protokoll_erg_ck CHECK (ergebnis IN ('OK', 'FEHLER'))
)
LOB (anweisung) STORE AS SECUREFILE;

COMMENT ON TABLE  mdb_protokoll          IS 'MediaDB: jede DDL-Anweisung des Tabellen-Generators';
COMMENT ON COLUMN mdb_protokoll.vorgang  IS 'ANLEGEN, ABRAEUMEN, SPALTE_DAZU, SPALTE_WEG, SICHT, UEBERSETZEN, NACHRUESTEN oder ENTFERNEN';
COMMENT ON COLUMN mdb_protokoll.ergebnis IS 'OK oder FEHLER (dann steht die Meldung daneben)';
