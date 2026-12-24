-- ===========================================================================
-- MediaDB_Studio - Probedaten laden (Stufe A3, Entscheidungen 9 und 10)
--
-- Legt die Mediatabelle ERKLAERVIDEO an, falls es sie noch nicht gibt, und
-- laedt die 40 Erklaerfolgen aus den vier Videoordnern: je Folge ein Medium
-- mit zwei Fassungen als BFILE (Original, Ohne Stimme) und seinen Sprungmarken,
-- dazu je Folge ein Standbild als BLOB und an einer Folge eine Fassung als URL.
--
-- Aufruf als MEDIADB, aus dem Projektordner MediaDB_Studio:
--   sqlplus mediadb@pdborcl
--   @db/laden.sql
--
-- Wiederholbar: Was sich nicht geaendert hat, bleibt unberuehrt (UNVERAENDERT).
-- Geloescht wird nichts. Protokoll: docs/pruefung/laden.txt
-- ===========================================================================
SET ECHO OFF
SET VERIFY OFF
SET FEEDBACK ON
SET LINESIZE 200
SET PAGESIZE 1000
SET TRIMSPOOL ON
SET SQLBLANKLINES ON
SET SERVEROUTPUT ON SIZE UNLIMITED
SET DEFINE OFF

WHENEVER SQLERROR EXIT SQL.SQLCODE ROLLBACK
WHENEVER OSERROR EXIT FAILURE ROLLBACK
SPOOL docs/pruefung/laden.txt

PROMPT
PROMPT MediaDB_Studio - Probedaten laden (ERKLAERVIDEO)
PROMPT =================================================
DECLARE
  n NUMBER;
BEGIN
  IF USER <> 'MEDIADB' THEN
    RAISE_APPLICATION_ERROR(-20101, 'Bitte als MEDIADB ausfuehren (angemeldet: ' || USER || ').');
  END IF;
  SELECT COUNT(*) INTO n FROM user_objects WHERE object_name = 'MDB_LADEN' AND status = 'VALID';
  IF n < 2 THEN
    RAISE_APPLICATION_ERROR(-20102, 'Das Paket MDB_LADEN fehlt - bitte zuerst als SYSTEM @db/install.sql ausfuehren.');
  END IF;
END;
/

SELECT USER AS angemeldet,
       mdb_info.version AS version,
       mdb_info.stand AS stand,
       TO_CHAR(SYSDATE, 'DD.MM.YYYY HH24:MI:SS') AS zeitpunkt
  FROM dual;

@db/50_probedaten/50_erklaervideo_tabelle.sql
@db/50_probedaten/51_erklaervideo_laden.sql
@db/50_probedaten/52_standbilder.sql
@db/50_probedaten/53_url.sql
@db/50_probedaten/59_ergebnis.sql

PROMPT
PROMPT Probedaten geladen.
PROMPT Naechster Schritt: in NetBeans A1Check, A2Check und A3Check als MEDIADB.

SPOOL OFF
WHENEVER SQLERROR CONTINUE
WHENEVER OSERROR CONTINUE
