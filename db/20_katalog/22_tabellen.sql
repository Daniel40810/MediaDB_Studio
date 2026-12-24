-- ===========================================================================
-- MEDIADB - Stufe A1 / 22: Tabellen des Katalogs
--
-- MDB_QUELLE  Die Quellen: je Zeile ein Verzeichnisobjekt der Datenbank, in
--             dem Medien und ihre Textdateien liegen. Die Art sagt, ob das
--             Studio dort nur liest oder auch schreibt (Entscheidung 6 zu
--             Stufe A). Der Ordner selbst steht nicht hier, sondern im
--             Verzeichnisobjekt (Sicht MDB_V_QUELLE).
--
-- Das Verzeichnis der Mediatabellen kommt mit dem Tabellen-Generator (A2).
--
-- Die Pruefbedingungen auf Namen benutzen TRANSLATE statt REGEXP_LIKE: Bereiche
-- wie [A-Z] richten sich in regulaeren Ausdruecken nach NLS_SORT, und in einer
-- deutschen Sitzung liegen dort auch Kleinbuchstaben und Umlaute (Befund A2).
-- ===========================================================================

PROMPT
PROMPT === 22 MEDIADB: Tabellen ===

ALTER SESSION SET CURRENT_SCHEMA = MEDIADB;

CREATE TABLE mdb_quelle (
  quelle_id      NUMBER(10)     NOT NULL,
  name           VARCHAR2(30)   NOT NULL,
  titel          VARCHAR2(200)  NOT NULL,
  verzeichnis    VARCHAR2(128)  NOT NULL,
  art            VARCHAR2(10)   DEFAULT 'LESEN' NOT NULL,
  probedatei     VARCHAR2(255),
  bemerkung      VARCHAR2(4000),
  angelegt_am    DATE           DEFAULT SYSDATE NOT NULL,
  geaendert_am   DATE,
  CONSTRAINT mdb_quelle_pk      PRIMARY KEY (quelle_id),
  CONSTRAINT mdb_quelle_name_uk UNIQUE (name),
  CONSTRAINT mdb_quelle_verz_uk UNIQUE (verzeichnis),
  CONSTRAINT mdb_quelle_name_ck CHECK (TRANSLATE(name, '#ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789_', '#') IS NULL
    AND TRANSLATE(SUBSTR(name, 1, 1), '#0123456789_', '#') IS NOT NULL),
  CONSTRAINT mdb_quelle_verz_ck CHECK (verzeichnis = UPPER(verzeichnis)),
  CONSTRAINT mdb_quelle_art_ck  CHECK (art IN ('LESEN', 'SCHREIBEN'))
);

COMMENT ON TABLE  mdb_quelle              IS 'MediaDB: Quellen - Verzeichnisobjekte, in denen Medien und Textdateien liegen';
COMMENT ON COLUMN mdb_quelle.name         IS 'Fachlicher Schluessel in Grossbuchstaben, z. B. VIDEOS_ORD';
COMMENT ON COLUMN mdb_quelle.titel        IS 'Anzeigename im Studio';
COMMENT ON COLUMN mdb_quelle.verzeichnis  IS 'Name des Verzeichnisobjekts (ALL_DIRECTORIES.DIRECTORY_NAME)';
COMMENT ON COLUMN mdb_quelle.art          IS 'LESEN = das Studio liest nur, SCHREIBEN = es legt dort auch Textdateien an';
COMMENT ON COLUMN mdb_quelle.probedatei   IS 'Datei, die es in einer Quelle der Art LESEN geben muss - an ihr prueft mdb_quellen.zustand den Zugriff';
