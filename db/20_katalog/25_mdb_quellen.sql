-- ===========================================================================
-- MEDIADB - Stufe A1 / 25: Paket MDB_QUELLEN, die Quellen des Katalogs
--
-- Eine Quelle ist ein Verzeichnisobjekt, das ein Installationsskript als DBA
-- angelegt hat (Entscheidung 8). Dieses Paket traegt vorhandene
-- Verzeichnisobjekte in den Katalog ein und prueft, ob die Datenbank den
-- Ordner dahinter wirklich erreicht.
--
--   mdb_quellen.eintragen('FOTOS', 'Meine Fotos', 'MEDIADB_FOTOS', 'LESEN', 'index.txt');
--   SELECT mdb_quellen.zustand('FOTOS'), mdb_quellen.hinweis('FOTOS') FROM dual;
--
-- Zustaende von pruefen / zustand:
--   OK                 die Datenbank liest (bei SCHREIBEN: und schreibt) im Ordner
--   VERZEICHNIS_FEHLT  das Verzeichnisobjekt gibt es nicht (mehr)
--   RECHT_FEHLT        MEDIADB fehlt READ oder WRITE auf dem Verzeichnisobjekt
--   NICHT_LESBAR       der Datenbankdienst kommt nicht an den Ordner (Windows-Rechte)
--   NICHT_BESCHREIBBAR die Schreibprobe ist gescheitert (Windows-Recht Aendern)
--   PROBEDATEI_FEHLT   die eingetragene Probedatei gibt es im Ordner nicht
--   UNGEPRUEFT         Art LESEN ohne Probedatei - der Zugriff laesst sich nicht pruefen
--
-- Warum eine Probedatei: Ohne Rechte am Ordner meldet die Datenbank fuer jede
-- Datei dasselbe (ORA-22288). Erst an einer Datei, die es sicher gibt, zeigt
-- sich, ob der Ordner lesbar ist (Befund der Stufe 0).
--
-- Bei der Art SCHREIBEN legt die Pruefung eine Datei mdb_probe_<Sitzung>.tmp
-- mit 16 Byte an, liest sie zurueck und loescht sie wieder.
--
-- eintragen und austragen schliessen die Transaktion nicht ab (kein COMMIT).
-- AUTHID DEFINER.
-- ===========================================================================

PROMPT
PROMPT === 25 MEDIADB: Paket MDB_QUELLEN ===

ALTER SESSION SET CURRENT_SCHEMA = MEDIADB;

CREATE OR REPLACE PACKAGE mdb_quellen AUTHID DEFINER AS

  c_lesen     CONSTANT VARCHAR2(10) := 'LESEN';
  c_schreiben CONSTANT VARCHAR2(10) := 'SCHREIBEN';

  c_ok                 CONSTANT VARCHAR2(20) := 'OK';
  c_verzeichnis_fehlt  CONSTANT VARCHAR2(20) := 'VERZEICHNIS_FEHLT';
  c_recht_fehlt        CONSTANT VARCHAR2(20) := 'RECHT_FEHLT';
  c_nicht_lesbar       CONSTANT VARCHAR2(20) := 'NICHT_LESBAR';
  c_nicht_beschreibbar CONSTANT VARCHAR2(20) := 'NICHT_BESCHREIBBAR';
  c_probedatei_fehlt   CONSTANT VARCHAR2(20) := 'PROBEDATEI_FEHLT';
  c_ungeprueft         CONSTANT VARCHAR2(20) := 'UNGEPRUEFT';

  -- Traegt ein vorhandenes Verzeichnisobjekt als Quelle ein.
  -- ORA-20906 Name oder Art ungueltig, ORA-20902 Verzeichnisobjekt fehlt oder
  -- MEDIADB fehlt das Recht (READ, bei SCHREIBEN auch WRITE), ORA-20907 schon eingetragen.
  PROCEDURE eintragen(p_name        VARCHAR2,
                      p_titel       VARCHAR2,
                      p_verzeichnis VARCHAR2,
                      p_art         VARCHAR2 DEFAULT 'LESEN',
                      p_probedatei  VARCHAR2 DEFAULT NULL,
                      p_bemerkung   VARCHAR2 DEFAULT NULL);

  -- Nimmt eine Quelle aus dem Katalog. Das Verzeichnisobjekt bleibt. ORA-20901 unbekannt,
  -- ORA-20908, solange Medien auf die Quelle verweisen.
  PROCEDURE austragen(p_name VARCHAR2);

  -- Name des Verzeichnisobjekts einer Quelle. ORA-20901 unbekannt.
  FUNCTION verzeichnis(p_name VARCHAR2) RETURN VARCHAR2;

  -- Ordner hinter der Quelle, NULL, wenn das Verzeichnisobjekt fehlt. ORA-20901 unbekannt.
  FUNCTION pfad(p_name VARCHAR2) RETURN VARCHAR2;

  -- Prueft den Zugriff und nennt Zustand und Hinweis (was zu tun ist). ORA-20901 unbekannt.
  PROCEDURE pruefen(p_name    IN  VARCHAR2,
                    p_zustand OUT VARCHAR2,
                    p_hinweis OUT VARCHAR2);

  -- Wie pruefen, nur der Zustand - auch aus SQL aufrufbar
  FUNCTION zustand(p_name VARCHAR2) RETURN VARCHAR2;

  -- Wie pruefen, nur der Hinweis - auch aus SQL aufrufbar
  FUNCTION hinweis(p_name VARCHAR2) RETURN VARCHAR2;

  -- Zustand und Hinweis aus einer einzigen Probe, getrennt durch |, z. B. "OK|" oder
  -- "RECHT_FEHLT|Das Recht READ fehlt." (seit 0.3.1, fuer die Startseite des Studios)
  FUNCTION befund(p_name VARCHAR2) RETURN VARCHAR2;

END mdb_quellen;
/
SHOW ERRORS PACKAGE mediadb.mdb_quellen

CREATE OR REPLACE PACKAGE BODY mdb_quellen AS

  c_schema CONSTANT VARCHAR2(30) := 'MEDIADB';

  FUNCTION einzeilig(p_text VARCHAR2) RETURN VARCHAR2 IS
  BEGIN
    RETURN SUBSTR(TRIM(REPLACE(REPLACE(p_text, CHR(13), ''), CHR(10), ' ')), 1, 1000);
  END einzeilig;

  -- Ein Name aus A-Z, 0-9 und _, der mit einem Buchstaben beginnt. Mit TRANSLATE
  -- statt REGEXP_LIKE: Bereiche wie [A-Z] richten sich dort nach NLS_SORT.
  FUNCTION ist_name(p_name VARCHAR2) RETURN BOOLEAN IS
  BEGIN
    RETURN p_name IS NOT NULL
       AND TRANSLATE(p_name, '#ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789_', '#') IS NULL
       AND TRANSLATE(SUBSTR(p_name, 1, 1), '#0123456789_', '#') IS NOT NULL;
  END ist_name;

  FUNCTION zeile(p_name VARCHAR2) RETURN mdb_quelle%ROWTYPE IS
    r mdb_quelle%ROWTYPE;
  BEGIN
    SELECT *
      INTO r
      FROM mdb_quelle
     WHERE name = UPPER(TRIM(p_name));
    RETURN r;
  EXCEPTION
    WHEN NO_DATA_FOUND THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_quelle_unbekannt,
        'Die Quelle ' || NVL(UPPER(TRIM(p_name)), '(leer)') || ' ist nicht eingetragen.');
  END zeile;

  FUNCTION pfad_von(p_verzeichnis VARCHAR2) RETURN VARCHAR2 IS
    l_pfad VARCHAR2(4000);
  BEGIN
    SELECT directory_path
      INTO l_pfad
      FROM all_directories
     WHERE directory_name = p_verzeichnis;
    RETURN l_pfad;
  EXCEPTION
    WHEN NO_DATA_FOUND THEN
      RETURN NULL;
  END pfad_von;

  FUNCTION hat_recht(p_verzeichnis VARCHAR2, p_recht VARCHAR2) RETURN BOOLEAN IS
    n PLS_INTEGER;
  BEGIN
    SELECT COUNT(*)
      INTO n
      FROM all_tab_privs
     WHERE table_name = p_verzeichnis
       AND type = 'DIRECTORY'
       AND privilege = p_recht
       AND grantee IN (c_schema, 'PUBLIC');
    RETURN n > 0;
  END hat_recht;

  PROCEDURE eintragen(p_name        VARCHAR2,
                      p_titel       VARCHAR2,
                      p_verzeichnis VARCHAR2,
                      p_art         VARCHAR2 DEFAULT 'LESEN',
                      p_probedatei  VARCHAR2 DEFAULT NULL,
                      p_bemerkung   VARCHAR2 DEFAULT NULL) IS
    l_name VARCHAR2(200) := UPPER(TRIM(p_name));
    l_verz VARCHAR2(200) := UPPER(TRIM(p_verzeichnis));
    l_art  VARCHAR2(200) := UPPER(TRIM(p_art));
  BEGIN
    IF l_name IS NULL OR LENGTH(l_name) > 30 OR NOT ist_name(l_name) THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_angabe_ungueltig,
        'Der Name einer Quelle beginnt mit einem Buchstaben und besteht aus hoechstens 30 ' ||
        'Buchstaben, Ziffern und Unterstrichen: ' || NVL(l_name, '(leer)'));
    END IF;
    IF TRIM(p_titel) IS NULL THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_angabe_ungueltig, 'Der Titel der Quelle ' || l_name || ' fehlt.');
    END IF;
    IF l_art IS NULL OR l_art NOT IN (c_lesen, c_schreiben) THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_angabe_ungueltig,
        'Die Art einer Quelle ist LESEN oder SCHREIBEN, nicht ' || NVL(l_art, '(leer)') || '.');
    END IF;
    IF l_verz IS NULL OR pfad_von(l_verz) IS NULL THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_verzeichnis_fehlt,
        'Das Verzeichnisobjekt ' || NVL(l_verz, '(leer)') || ' gibt es nicht, oder MEDIADB hat kein ' ||
        'Recht darauf. Verzeichnisobjekte legt ein Installationsskript als DBA an.');
    END IF;
    IF NOT hat_recht(l_verz, 'READ') THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_verzeichnis_fehlt,
        'MEDIADB fehlt das Recht READ auf dem Verzeichnisobjekt ' || l_verz || '.');
    END IF;
    IF l_art = c_schreiben AND NOT hat_recht(l_verz, 'WRITE') THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_verzeichnis_fehlt,
        'MEDIADB fehlt das Recht WRITE auf dem Verzeichnisobjekt ' || l_verz ||
        ' - als Quelle der Art SCHREIBEN laesst es sich so nicht eintragen.');
    END IF;

    INSERT INTO mdb_quelle (name, titel, verzeichnis, art, probedatei, bemerkung)
    VALUES (l_name, TRIM(p_titel), l_verz, l_art, TRIM(p_probedatei), p_bemerkung);
  EXCEPTION
    WHEN DUP_VAL_ON_INDEX THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_schon_eingetragen,
        'Die Quelle ' || l_name || ' oder das Verzeichnisobjekt ' || l_verz || ' ist schon eingetragen.');
  END eintragen;

  PROCEDURE austragen(p_name VARCHAR2) IS
    q         mdb_quelle%ROWTYPE := zeile(p_name);
    e_benutzt EXCEPTION;
    PRAGMA EXCEPTION_INIT(e_benutzt, -2292);
  BEGIN
    DELETE FROM mdb_quelle
     WHERE quelle_id = q.quelle_id;
  EXCEPTION
    WHEN e_benutzt THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_quelle_benutzt,
        'Die Quelle ' || q.name || ' wird noch von Medien benutzt (Beschreibung oder Fassung) und ' ||
        'laesst sich deshalb nicht austragen.');
  END austragen;

  FUNCTION verzeichnis(p_name VARCHAR2) RETURN VARCHAR2 IS
  BEGIN
    RETURN zeile(p_name).verzeichnis;
  END verzeichnis;

  FUNCTION pfad(p_name VARCHAR2) RETURN VARCHAR2 IS
  BEGIN
    RETURN pfad_von(zeile(p_name).verzeichnis);
  END pfad;

  PROCEDURE pruefen(p_name    IN  VARCHAR2,
                    p_zustand OUT VARCHAR2,
                    p_hinweis OUT VARCHAR2) IS
    q        mdb_quelle%ROWTYPE := zeile(p_name);
    l_pfad   VARCHAR2(4000);
    l_zeiger BFILE;
    l_datei  UTL_FILE.FILE_TYPE;
    l_probe  VARCHAR2(60);
    l_da     BOOLEAN;
    l_laenge NUMBER;
    l_block  BINARY_INTEGER;
  BEGIN
    l_pfad := pfad_von(q.verzeichnis);
    IF l_pfad IS NULL THEN
      p_zustand := c_verzeichnis_fehlt;
      p_hinweis := 'Das Verzeichnisobjekt ' || q.verzeichnis || ' gibt es nicht mehr, oder MEDIADB hat ' ||
                   'kein Recht darauf. Ein DBA muss es neu anlegen (db/install.sql).';
      RETURN;
    END IF;
    IF NOT hat_recht(q.verzeichnis, 'READ') THEN
      p_zustand := c_recht_fehlt;
      p_hinweis := 'MEDIADB fehlt das Recht READ auf dem Verzeichnisobjekt ' || q.verzeichnis || '.';
      RETURN;
    END IF;
    IF q.art = c_schreiben AND NOT hat_recht(q.verzeichnis, 'WRITE') THEN
      p_zustand := c_recht_fehlt;
      p_hinweis := 'MEDIADB fehlt das Recht WRITE auf dem Verzeichnisobjekt ' || q.verzeichnis || '.';
      RETURN;
    END IF;

    IF q.art = c_schreiben THEN
      l_probe := 'mdb_probe_' || SYS_CONTEXT('USERENV', 'SID') || '.tmp';
      BEGIN
        l_datei := UTL_FILE.FOPEN(q.verzeichnis, l_probe, 'wb', 32767);
        UTL_FILE.PUT_RAW(l_datei, UTL_RAW.COPIES(HEXTORAW('4D'), 16), TRUE);
        UTL_FILE.FCLOSE(l_datei);
        UTL_FILE.FGETATTR(q.verzeichnis, l_probe, l_da, l_laenge, l_block);
        l_zeiger := BFILENAME(q.verzeichnis, l_probe);
        IF l_da AND l_laenge = 16
           AND DBMS_LOB.FILEEXISTS(l_zeiger) = 1
           AND DBMS_LOB.GETLENGTH(l_zeiger) = 16 THEN
          p_zustand := c_ok;
          p_hinweis := l_pfad;
        ELSE
          p_zustand := c_nicht_beschreibbar;
          p_hinweis := 'Die Probedatei wurde geschrieben, laesst sich aber nicht zuruecklesen: ' || l_pfad;
        END IF;
        UTL_FILE.FREMOVE(q.verzeichnis, l_probe);
      EXCEPTION
        WHEN OTHERS THEN
          p_zustand := c_nicht_beschreibbar;
          p_hinweis := 'Der Datenbankdienst kann in ' || l_pfad || ' nicht schreiben. Meist fehlt seinem ' ||
                       'Windows-Konto das Recht Aendern am Ordner: icacls "' || l_pfad ||
                       '" /grant <Dienstkonto>:(OI)(CI)(M) - Meldung: ' || einzeilig(SQLERRM);
          BEGIN
            IF UTL_FILE.IS_OPEN(l_datei) THEN
              UTL_FILE.FCLOSE(l_datei);
            END IF;
          EXCEPTION
            WHEN OTHERS THEN
              NULL;
          END;
          BEGIN
            UTL_FILE.FREMOVE(q.verzeichnis, l_probe);
          EXCEPTION
            WHEN OTHERS THEN
              NULL;
          END;
      END;
      RETURN;
    END IF;

    IF q.probedatei IS NULL THEN
      p_zustand := c_ungeprueft;
      p_hinweis := 'Fuer die Quelle ' || q.name || ' ist keine Probedatei eingetragen - ob der ' ||
                   'Datenbankdienst den Ordner liest, zeigt sich erst an einer Datei: ' || l_pfad;
      RETURN;
    END IF;

    l_zeiger := BFILENAME(q.verzeichnis, q.probedatei);
    BEGIN
      IF DBMS_LOB.FILEEXISTS(l_zeiger) = 1 THEN
        DBMS_LOB.FILEOPEN(l_zeiger, DBMS_LOB.FILE_READONLY);
        DBMS_LOB.FILECLOSE(l_zeiger);
        p_zustand := c_ok;
        p_hinweis := l_pfad;
      ELSE
        p_zustand := c_probedatei_fehlt;
        p_hinweis := 'Die Probedatei ' || q.probedatei || ' gibt es in ' || l_pfad || ' nicht.';
      END IF;
    EXCEPTION
      WHEN OTHERS THEN
        p_zustand := c_nicht_lesbar;
        p_hinweis := 'Der Datenbankdienst kann ' || l_pfad || ' nicht lesen. Meist fehlt seinem ' ||
                     'Windows-Konto das Leserecht am Ordner: icacls "' || l_pfad ||
                     '" /grant <Dienstkonto>:(OI)(CI)(RX) - Meldung: ' || einzeilig(SQLERRM);
        BEGIN
          IF DBMS_LOB.FILEISOPEN(l_zeiger) = 1 THEN
            DBMS_LOB.FILECLOSE(l_zeiger);
          END IF;
        EXCEPTION
          WHEN OTHERS THEN
            NULL;
        END;
    END;
  END pruefen;

  FUNCTION zustand(p_name VARCHAR2) RETURN VARCHAR2 IS
    l_zustand VARCHAR2(20);
    l_hinweis VARCHAR2(4000);
  BEGIN
    pruefen(p_name, l_zustand, l_hinweis);
    RETURN l_zustand;
  END zustand;

  FUNCTION hinweis(p_name VARCHAR2) RETURN VARCHAR2 IS
    l_zustand VARCHAR2(20);
    l_hinweis VARCHAR2(4000);
  BEGIN
    pruefen(p_name, l_zustand, l_hinweis);
    RETURN l_hinweis;
  END hinweis;

  FUNCTION befund(p_name VARCHAR2) RETURN VARCHAR2 IS
    l_zustand VARCHAR2(20);
    l_hinweis VARCHAR2(4000);
  BEGIN
    pruefen(p_name, l_zustand, l_hinweis);
    RETURN SUBSTR(l_zustand || '|' || REPLACE(l_hinweis, '|', '/'), 1, 4000);
  END befund;

END mdb_quellen;
/
SHOW ERRORS PACKAGE BODY mediadb.mdb_quellen
