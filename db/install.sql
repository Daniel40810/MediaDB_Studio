-- ===========================================================================
-- MediaDB_Studio - Schema MEDIADB 0.6.2 (Stufe F3) - Installation
--
-- Legt an: den Tablespace MEDIADB_DATA, den Benutzer MEDIADB mit seinen
-- Rechten, die sechs Verzeichnisobjekte MEDIADB_* (vier Videoordner und die
-- Standbilder zum Lesen, der Ordner medien zum Lesen und Schreiben) und den Katalog der Quellen
-- (Tabelle MDB_QUELLE, Sicht MDB_V_QUELLE, die Pakete MDB_INFO, MDB_FEHLER,
-- MDB_QUELLEN und MDB_DATEI) und ab A2 den Tabellen-Generator (Tabellen
-- MDB_MEDIATABELLE, MDB_SPALTE, MDB_PROTOKOLL, Sicht MDB_V_MEDIATABELLE, Paket
-- MDB_TABELLEN) und ab A3 den Lader (Tabellen MDB_LADELAUF, MDB_LADEZEILE,
-- Pakete MDB_TEXT und MDB_LADEN), ab C2 das Paket MDB_MEDIEN und ab E1 die
-- Volltextsuche (Paket MDB_SUCHE, Prozedur MDB_SUCHDOK, Sicht MDB_SUCHE_V) und ab
-- E3 die Eigenschaften der Fassungen ueber ORDX (Paket MDB_EIGENSCHAFTEN) und ab
-- F1 den Abgleich mit den Ordnern (Tabellen MDB_TABELLE_QUELLE, MDB_ABGLEICHLAUF,
-- MDB_ABGLEICH_ZEILE, drei Sichten, Paket MDB_ABGLEICH) und ab F2 das Umlagern
-- zwischen den Speicherarten (Tabelle MDB_UMLAGERUNG, Paket MDB_UMLAGERN) und ab
-- F3 die Zahlen des Dashboards (Sicht MDB_V_ABGLEICHSTAND, Paket MDB_DASHBOARD).
-- Was in welcher Stufe dazukommt, steht in docs/KONZEPT.md. Die Probedaten laedt danach db/laden.sql als MEDIADB.
--
-- Aufruf als SYSTEM (oder SYS AS SYSDBA) direkt in der PDB, aus dem
-- Projektordner MediaDB_Studio:
--   sqlplus system@pdborcl
--   @db/install.sql
-- Als SYSTEM muss vorher einmal @db/einmalig_als_sys.sql gelaufen sein.
--
-- ACHTUNG: Ein vorhandener Benutzer MEDIADB (mit allen Objekten und Daten,
-- also auch allen Mediatabellen und den Medien, die als BLOB darin liegen),
-- alle Verzeichnisobjekte, deren Name mit MEDIADB_ beginnt, und der Tablespace
-- MEDIADB_DATA werden geloescht und neu angelegt. Dateien auf der Platte
-- bleiben unberuehrt.
--
-- Abgefragt werden: Bestaetigung, Passwort fuer MEDIADB (verdeckt, steht in
-- keiner Datei) und der Ordner, in dem die NetBeans-Projekte liegen.
-- Protokoll: docs/pruefung/install.txt
--
-- Alle Unterskripte werden relativ zum Projektordner aufgerufen (@db/...).
-- SQL*Plus muss deshalb dort gestartet werden. Fehlt ein Unterskript, bricht
-- der Lauf sofort ab (WHENEVER OSERROR).
-- ===========================================================================
SET ECHO OFF
SET VERIFY OFF
SET FEEDBACK ON
SET LINESIZE 200
SET PAGESIZE 1000
SET TRIMSPOOL ON
SET SQLBLANKLINES ON
SET SERVEROUTPUT ON SIZE UNLIMITED
SET DEFINE ON

PROMPT
PROMPT MediaDB_Studio - Schema MEDIADB 0.6.2 (Stufe F3) - Installation
PROMPT ================================================================
PROMPT Ein vorhandener Benutzer MEDIADB, die Verzeichnisobjekte MEDIADB_* und der
PROMPT Tablespace MEDIADB_DATA werden geloescht und neu angelegt - mit allen Mediatabellen.
PROMPT
ACCEPT mdb_bestaetigung CHAR PROMPT 'Fortfahren? (JA eingeben): '
ACCEPT mdb_pw           CHAR PROMPT 'Passwort fuer MEDIADB: ' HIDE
ACCEPT mdb_wurzel       CHAR DEFAULT 'C:\Users\Dan40810\Documents\NetBeansProjects' -
                        PROMPT 'Ordner der NetBeans-Projekte (Enter = C:\Users\Dan40810\Documents\NetBeansProjects): '

WHENEVER SQLERROR EXIT SQL.SQLCODE ROLLBACK
WHENEVER OSERROR EXIT FAILURE ROLLBACK
SPOOL docs/pruefung/install.txt

PROMPT
PROMPT Start: Installation MEDIADB 0.6.2
SELECT USER AS angemeldet,
       SYS_CONTEXT('USERENV', 'CON_NAME') AS container,
       TO_CHAR(SYSDATE, 'DD.MM.YYYY HH24:MI:SS') AS zeitpunkt,
       '&mdb_wurzel' AS projektordner
  FROM dual;

@db/10_fundament/10_vorab.sql
@db/10_fundament/10a_vorab_install.sql
@db/10_fundament/11_aufraeumen.sql
@db/10_fundament/12_tablespace.sql
@db/10_fundament/13_benutzer.sql
@db/10_fundament/14_directory.sql

-- ab hier keine Ersetzungsvariablen mehr
SET DEFINE OFF

@db/20_katalog/20_mdb_info.sql
@db/20_katalog/21_sequenzen.sql
@db/20_katalog/22_tabellen.sql
@db/20_katalog/23_trigger.sql
@db/20_katalog/24_mdb_fehler.sql
@db/20_katalog/25_mdb_quellen.sql
@db/20_katalog/26_mdb_datei.sql
@db/20_katalog/27_sichten.sql
@db/20_katalog/28_quellen_eintragen.sql
@db/30_generator/30_sequenzen.sql
@db/30_generator/31_tabellen.sql
@db/30_generator/32_trigger.sql
@db/30_generator/32a_mdb_suche.sql
@db/30_generator/32b_mdb_eigenschaften.sql
@db/30_generator/33_mdb_tabellen.sql
@db/30_generator/34_sichten.sql
@db/40_lader/40_sequenzen.sql
@db/40_lader/41_tabellen.sql
@db/40_lader/42_trigger.sql
@db/40_lader/43_mdb_text.sql
@db/40_lader/44_mdb_laden.sql
@db/60_medien/60_mdb_medien.sql
@db/70_abgleich/70_sequenzen.sql
@db/70_abgleich/71_tabellen.sql
@db/70_abgleich/72_trigger.sql
@db/70_abgleich/73_mdb_abgleich.sql
@db/70_abgleich/74_sichten.sql
@db/80_umlagern/80_sequenzen.sql
@db/80_umlagern/81_tabellen.sql
@db/80_umlagern/82_trigger.sql
@db/80_umlagern/83_mdb_umlagern.sql
@db/85_dashboard/85_sichten.sql
@db/85_dashboard/86_mdb_dashboard.sql

PROMPT
PROMPT === Neu uebersetzen, was ungueltig ist ===
DECLARE
  l_vorher PLS_INTEGER;
BEGIN
  SELECT COUNT(*) INTO l_vorher
    FROM dba_objects
   WHERE owner = 'MEDIADB'
     AND status <> 'VALID';
  IF l_vorher > 0 THEN
    DBMS_UTILITY.COMPILE_SCHEMA(schema => 'MEDIADB', compile_all => FALSE);
  END IF;
  DBMS_OUTPUT.PUT_LINE('  ' || l_vorher || ' Objekte waren nach dem Anlegen ungueltig.');
  EXECUTE IMMEDIATE 'ALTER SESSION SET CURRENT_SCHEMA = ' || USER;
END;
/

@db/90_pruefung/90_install_pruefen.sql

PROMPT
PROMPT Installation MEDIADB 0.6.2 abgeschlossen.
PROMPT Naechster Schritt: als MEDIADB die Probedaten laden:  sqlplus mediadb@pdborcl  und  @db/laden.sql

SPOOL OFF
WHENEVER SQLERROR CONTINUE
WHENEVER OSERROR CONTINUE
UNDEFINE mdb_pw
UNDEFINE mdb_bestaetigung
UNDEFINE mdb_wurzel
