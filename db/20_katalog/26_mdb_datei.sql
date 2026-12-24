-- ===========================================================================
-- MEDIADB - Stufe A1 / 26: Paket MDB_DATEI, der Zugriff auf Dateien einer Quelle
--
-- Liest Dateien ueber BFILE aus dem Ordner einer Quelle. Darauf baut der Lader
-- (Stufe A3) auf. Die vier Wege sind in Stufe 0 gegen die Videoordner geprueft.
--
--   SELECT mdb_datei.vorhanden('VIDEOS_CTX', 'videos.json') FROM dual;        -- 1
--   SELECT mdb_datei.sha256('VIDEOS_CTX', 'e01_ctx_rundgang.txt') FROM dual;
--   SELECT mdb_datei.text('VIDEOS_CTX', 'e01_ctx_rundgang.txt') FROM dual;
--
-- Fehler: ORA-20901 Quelle unbekannt, ORA-20906 Dateiname ungueltig,
-- ORA-20904 Datei fehlt, ORA-20902 Verzeichnisobjekt fehlt oder ohne Recht,
-- ORA-20903 Ordner fuer den Datenbankdienst nicht lesbar (Windows-Rechte).
-- Die Meldungen ORA-22285 bis ORA-22290 von DBMS_LOB werden so uebersetzt.
--
-- Dateinamen ohne Ordneranteil: kein \ und kein / und kein .. darin.
-- AUTHID DEFINER.
-- ===========================================================================

PROMPT
PROMPT === 26 MEDIADB: Paket MDB_DATEI ===

ALTER SESSION SET CURRENT_SCHEMA = MEDIADB;

CREATE OR REPLACE PACKAGE mdb_datei AUTHID DEFINER AS

  -- SHA-256 einer leeren Datei
  c_sha256_leer CONSTANT VARCHAR2(64) := 'e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855';

  -- Der BFILE-Zeiger auf eine Datei der Quelle (prueft nicht, ob es sie gibt)
  FUNCTION zeiger(p_quelle VARCHAR2, p_datei VARCHAR2) RETURN BFILE;

  -- 1 = die Datei ist da, 0 = nicht
  FUNCTION vorhanden(p_quelle VARCHAR2, p_datei VARCHAR2) RETURN NUMBER;

  -- Laenge in Byte
  FUNCTION laenge(p_quelle VARCHAR2, p_datei VARCHAR2) RETURN NUMBER;

  -- SHA-256 des Inhalts, 64 Hexziffern in Kleinbuchstaben
  FUNCTION sha256(p_quelle VARCHAR2, p_datei VARCHAR2) RETURN VARCHAR2;

  -- Inhalt einer Textdatei in UTF-8 als CLOB (temporaer, gilt fuer die Sitzung)
  FUNCTION text(p_quelle VARCHAR2, p_datei VARCHAR2) RETURN CLOB;

  -- Inhalt einer Datei als BLOB (temporaer, gilt fuer die Sitzung) - zum
  -- Einlagern (ab A3). Der Aufrufer gibt ihn mit DBMS_LOB.FREETEMPORARY frei.
  FUNCTION inhalt(p_quelle VARCHAR2, p_datei VARCHAR2) RETURN BLOB;

  -- SHA-256 eines Inhalts, 64 Hexziffern in Kleinbuchstaben
  FUNCTION sha256(p_inhalt BLOB) RETURN VARCHAR2;

  -- Der BFILE-Zeiger aus Verzeichnisobjekt und Dateiname, NULL, wenn eines von
  -- beiden fehlt. Fuer die Sichten der Mediatabellen (X_V, X_FASSUNG_V, ab A2).
  FUNCTION verweis(p_verzeichnis VARCHAR2, p_datei VARCHAR2) RETURN BFILE;

END mdb_datei;
/
SHOW ERRORS PACKAGE mediadb.mdb_datei

CREATE OR REPLACE PACKAGE BODY mdb_datei AS

  -- Uebersetzt die Meldungen von DBMS_LOB zu BFILE. Andere Fehler laesst es
  -- stehen: Der Aufrufer wirft sie danach mit RAISE unveraendert weiter.
  PROCEDURE uebersetze(p_code PLS_INTEGER, p_meldung VARCHAR2, p_quelle VARCHAR2, p_datei VARCHAR2) IS
    l_meldung VARCHAR2(1000) :=
      SUBSTR(TRIM(REPLACE(REPLACE(p_meldung, CHR(13), ''), CHR(10), ' ')), 1, 1000);
    l_ort VARCHAR2(600) := p_datei || ' in der Quelle ' || UPPER(TRIM(p_quelle));
  BEGIN
    IF p_code IN (-22285, -22286, -22287) THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_verzeichnis_fehlt,
        'Das Verzeichnisobjekt der Quelle ' || UPPER(TRIM(p_quelle)) || ' fehlt, oder MEDIADB hat kein ' ||
        'Recht darauf - Meldung: ' || l_meldung);
    ELSIF p_code BETWEEN -22290 AND -22288 THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_nicht_lesbar,
        'Der Datenbankdienst kann ' || l_ort || ' nicht lesen. Meist fehlt seinem Windows-Konto das ' ||
        'Leserecht am Ordner (mdb_quellen.hinweis nennt den Befehl) - Meldung: ' || l_meldung);
    END IF;
  END uebersetze;

  PROCEDURE schliesse(p_zeiger IN OUT NOCOPY BFILE) IS
  BEGIN
    IF DBMS_LOB.FILEISOPEN(p_zeiger) = 1 THEN
      DBMS_LOB.FILECLOSE(p_zeiger);
    END IF;
  EXCEPTION
    WHEN OTHERS THEN
      NULL;
  END schliesse;

  FUNCTION zeiger(p_quelle VARCHAR2, p_datei VARCHAR2) RETURN BFILE IS
  BEGIN
    IF TRIM(p_datei) IS NULL
       OR INSTR(p_datei, '\') > 0
       OR INSTR(p_datei, '/') > 0
       OR INSTR(p_datei, '..') > 0 THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_angabe_ungueltig,
        'Ein Dateiname ohne Ordneranteil wird erwartet, nicht: ' || NVL(p_datei, '(leer)'));
    END IF;
    RETURN BFILENAME(mdb_quellen.verzeichnis(p_quelle), p_datei);
  END zeiger;

  -- Der Zeiger auf eine Datei, die es gibt. ORA-20904, wenn nicht.
  FUNCTION zeiger_da(p_quelle VARCHAR2, p_datei VARCHAR2) RETURN BFILE IS
    l_zeiger BFILE := zeiger(p_quelle, p_datei);
  BEGIN
    IF DBMS_LOB.FILEEXISTS(l_zeiger) <> 1 THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_datei_fehlt,
        'Die Datei ' || p_datei || ' gibt es in der Quelle ' || UPPER(TRIM(p_quelle)) || ' nicht.');
    END IF;
    RETURN l_zeiger;
  END zeiger_da;

  FUNCTION vorhanden(p_quelle VARCHAR2, p_datei VARCHAR2) RETURN NUMBER IS
  BEGIN
    RETURN DBMS_LOB.FILEEXISTS(zeiger(p_quelle, p_datei));
  EXCEPTION
    WHEN OTHERS THEN
      uebersetze(SQLCODE, SQLERRM, p_quelle, p_datei);
      RAISE;
  END vorhanden;

  FUNCTION laenge(p_quelle VARCHAR2, p_datei VARCHAR2) RETURN NUMBER IS
  BEGIN
    RETURN DBMS_LOB.GETLENGTH(zeiger_da(p_quelle, p_datei));
  EXCEPTION
    WHEN OTHERS THEN
      uebersetze(SQLCODE, SQLERRM, p_quelle, p_datei);
      RAISE;
  END laenge;

  FUNCTION sha256(p_quelle VARCHAR2, p_datei VARCHAR2) RETURN VARCHAR2 IS
    l_zeiger  BFILE;
    l_inhalt  BLOB;
    l_ziel    INTEGER := 1;
    l_quelle  INTEGER := 1;
    l_summe   VARCHAR2(64);
    l_code    PLS_INTEGER;
    l_meldung VARCHAR2(4000);
  BEGIN
    l_zeiger := zeiger_da(p_quelle, p_datei);
    IF DBMS_LOB.GETLENGTH(l_zeiger) = 0 THEN
      RETURN c_sha256_leer;
    END IF;
    DBMS_LOB.CREATETEMPORARY(l_inhalt, TRUE, DBMS_LOB.CALL);
    DBMS_LOB.FILEOPEN(l_zeiger, DBMS_LOB.FILE_READONLY);
    DBMS_LOB.LOADBLOBFROMFILE(l_inhalt, l_zeiger, DBMS_LOB.LOBMAXSIZE, l_ziel, l_quelle);
    DBMS_LOB.FILECLOSE(l_zeiger);
    l_summe := LOWER(RAWTOHEX(DBMS_CRYPTO.HASH(l_inhalt, DBMS_CRYPTO.HASH_SH256)));
    DBMS_LOB.FREETEMPORARY(l_inhalt);
    RETURN l_summe;
  EXCEPTION
    WHEN OTHERS THEN
      l_code    := SQLCODE;
      l_meldung := SQLERRM;
      schliesse(l_zeiger);
      uebersetze(l_code, l_meldung, p_quelle, p_datei);
      RAISE;
  END sha256;

  FUNCTION text(p_quelle VARCHAR2, p_datei VARCHAR2) RETURN CLOB IS
    l_zeiger  BFILE;
    l_text    CLOB;
    l_ziel    INTEGER := 1;
    l_quelle  INTEGER := 1;
    l_sprache INTEGER := 0;
    l_warnung INTEGER := 0;
    l_code    PLS_INTEGER;
    l_meldung VARCHAR2(4000);
  BEGIN
    l_zeiger := zeiger_da(p_quelle, p_datei);
    IF DBMS_LOB.GETLENGTH(l_zeiger) = 0 THEN
      RETURN NULL;
    END IF;
    DBMS_LOB.CREATETEMPORARY(l_text, TRUE, DBMS_LOB.SESSION);
    DBMS_LOB.FILEOPEN(l_zeiger, DBMS_LOB.FILE_READONLY);
    DBMS_LOB.LOADCLOBFROMFILE(l_text, l_zeiger, DBMS_LOB.LOBMAXSIZE, l_ziel, l_quelle,
                              NLS_CHARSET_ID('AL32UTF8'), l_sprache, l_warnung);
    DBMS_LOB.FILECLOSE(l_zeiger);
    RETURN l_text;
  EXCEPTION
    WHEN OTHERS THEN
      l_code    := SQLCODE;
      l_meldung := SQLERRM;
      schliesse(l_zeiger);
      uebersetze(l_code, l_meldung, p_quelle, p_datei);
      RAISE;
  END text;

  FUNCTION inhalt(p_quelle VARCHAR2, p_datei VARCHAR2) RETURN BLOB IS
    l_zeiger  BFILE;
    l_inhalt  BLOB;
    l_ziel    INTEGER := 1;
    l_quelle  INTEGER := 1;
    l_code    PLS_INTEGER;
    l_meldung VARCHAR2(4000);
  BEGIN
    l_zeiger := zeiger_da(p_quelle, p_datei);
    DBMS_LOB.CREATETEMPORARY(l_inhalt, TRUE, DBMS_LOB.SESSION);
    IF DBMS_LOB.GETLENGTH(l_zeiger) > 0 THEN
      DBMS_LOB.FILEOPEN(l_zeiger, DBMS_LOB.FILE_READONLY);
      DBMS_LOB.LOADBLOBFROMFILE(l_inhalt, l_zeiger, DBMS_LOB.LOBMAXSIZE, l_ziel, l_quelle);
      DBMS_LOB.FILECLOSE(l_zeiger);
    END IF;
    RETURN l_inhalt;
  EXCEPTION
    WHEN OTHERS THEN
      l_code    := SQLCODE;
      l_meldung := SQLERRM;
      schliesse(l_zeiger);
      uebersetze(l_code, l_meldung, p_quelle, p_datei);
      RAISE;
  END inhalt;

  FUNCTION sha256(p_inhalt BLOB) RETURN VARCHAR2 IS
  BEGIN
    IF p_inhalt IS NULL THEN
      RETURN NULL;
    END IF;
    IF DBMS_LOB.GETLENGTH(p_inhalt) = 0 THEN
      RETURN c_sha256_leer;
    END IF;
    RETURN LOWER(RAWTOHEX(DBMS_CRYPTO.HASH(p_inhalt, DBMS_CRYPTO.HASH_SH256)));
  END sha256;

  FUNCTION verweis(p_verzeichnis VARCHAR2, p_datei VARCHAR2) RETURN BFILE IS
  BEGIN
    IF p_verzeichnis IS NULL OR p_datei IS NULL THEN
      RETURN NULL;
    END IF;
    RETURN BFILENAME(p_verzeichnis, p_datei);
  END verweis;

END mdb_datei;
/
SHOW ERRORS PACKAGE BODY mediadb.mdb_datei
