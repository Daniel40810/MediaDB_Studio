-- ===========================================================================
-- MEDIADB - Stufe F2 / 83: Paket MDB_UMLAGERN, eine Fassung wechselt die Speicherart
--
-- Dieselbe Fassung bekommt eine andere Speicherart; ihre Nummer, ihre
-- Bezeichnung und ihre Eigenschaften bleiben (Entscheidungen 13 bis 17 zu
-- Stufe F):
--
--   einlagern    Verweis (BFILE)  ->  eingelagert (BLOB)
--                Die Datenbank liest die Datei in die Tabelle. Die Datei bleibt
--                liegen.
--   auslagern    eingelagert (BLOB)  ->  Verweis (BFILE) in eine Quelle zum
--                Schreiben. Die Datenbank schreibt die Datei, liest sie wieder,
--                vergleicht SHA-256 und leert erst dann den Inhalt in der Tabelle.
--   aus_adresse  Adresse (URL)  ->  eingelagert oder, mit p_quelle, Verweis.
--                Den Inhalt holt das Studio und reicht ihn herein.
--
-- SHA-256 muss vorher und nachher gleich sein; sonst bleibt die Fassung, wie
-- sie war (ORA-20943). Ueberschrieben wird nie: Liegt am Ziel schon eine Datei
-- des Namens, wird bei gleichem Inhalt nur verwiesen, bei anderem abgebrochen
-- (ORA-20931). Geloescht wird keine Datei - ausser der, die ein Aufruf selbst
-- geschrieben hat und die dann nicht stimmt oder nicht gebraucht wird.
--
-- Auch ein Verweis, den die Textdatei des Mediums nennt (Kopfzeilen DATEI...),
-- laesst sich einlagern: Der Lader laesst eine Fassung, die nicht mehr BFILE
-- ist, wie sie ist (MDB_LADEN, seit A3). Wird sie spaeter wieder ausgelagert,
-- ist sie ein Verweis wie jeder andere ihres Mediums.
--
-- Jeder Aufruf hinterlaesst eine Zeile in MDB_UMLAGERUNG - bei Erfolg in der
-- Transaktion des Aufrufers, bei einem Fehler in einer eigenen, damit sie das
-- Zuruecknehmen uebersteht.
--
-- Weiterreichen (Stand F2-2): Im Fehlerzweig haelt das Paket erst Nummer und
-- Meldung fest, schreibt das Protokoll und reicht einen eigenen Fehler
-- (ORA-20000 bis ORA-20999) dann mit derselben Nummer und Meldung neu weiter.
-- Ein blosses RAISE verliert in 21c die Nummer, sobald dazwischen ein
-- Unterprogramm einen anderen Fehler abgefangen hat: Beim Aufrufer kam
-- ORA-06512 an (F2Check, 25.12.2026). Deshalb faengt merke_fehler im
-- gewoehnlichen Ablauf auch selbst nichts mehr ab.
--
-- Kein COMMIT: der Aufrufer schliesst ab. Fehler: ORA-20942 (die Speicherart
-- passt nicht zur Richtung), ORA-20943 (Inhalt anders), dazu ORA-20901, 20903,
-- 20905, 20906, 20910, 20912, 20929, 20931.
-- ===========================================================================
PROMPT
PROMPT === 83 MEDIADB: Paket MDB_UMLAGERN ===

ALTER SESSION SET CURRENT_SCHEMA = MEDIADB;

CREATE OR REPLACE PACKAGE mdb_umlagern AUTHID DEFINER AS

  -- Eine neue Laufnummer; sie fasst im Protokoll zusammen, was zusammengehoert.
  FUNCTION lauf RETURN NUMBER;

  -- Verweis -> eingelagert.
  PROCEDURE einlagern(p_tabelle    VARCHAR2,
                      p_fassung_id NUMBER,
                      p_lauf_id    NUMBER DEFAULT NULL);

  -- Eingelagert -> Verweis in eine Quelle zum Schreiben. Ohne p_datei unter dem
  -- Dateinamen der Fassung.
  PROCEDURE auslagern(p_tabelle    VARCHAR2,
                      p_fassung_id NUMBER,
                      p_quelle     VARCHAR2,
                      p_datei      VARCHAR2 DEFAULT NULL,
                      p_lauf_id    NUMBER   DEFAULT NULL);

  -- Adresse -> eingelagert (ohne p_quelle) oder Verweis (mit p_quelle). Den
  -- Inhalt hat das Studio von der Adresse geholt.
  PROCEDURE aus_adresse(p_tabelle    VARCHAR2,
                        p_fassung_id NUMBER,
                        p_inhalt     BLOB,
                        p_quelle     VARCHAR2 DEFAULT NULL,
                        p_datei      VARCHAR2 DEFAULT NULL,
                        p_lauf_id    NUMBER   DEFAULT NULL);

  -- Haelt fest, dass ein Umlagern schon im Studio scheiterte (die Adresse
  -- antwortet nicht). Eigene Transaktion.
  PROCEDURE gescheitert(p_tabelle    VARCHAR2,
                        p_fassung_id NUMBER,
                        p_nach       VARCHAR2,
                        p_meldung    VARCHAR2,
                        p_lauf_id    NUMBER DEFAULT NULL);

END mdb_umlagern;
/
SHOW ERRORS PACKAGE mediadb.mdb_umlagern

CREATE OR REPLACE PACKAGE BODY mdb_umlagern AS

  c_drinnen CONSTANT VARCHAR2(30) := 'in der Datenbank';

  TYPE t_fassung IS RECORD (
    medium_id   NUMBER,
    kennung     VARCHAR2(240),
    bezeichnung VARCHAR2(400),
    speicherart VARCHAR2(5),
    quelle      VARCHAR2(30),
    datei       VARCHAR2(1020),
    url         VARCHAR2(2000),
    dateiname   VARCHAR2(1020),
    bytes       NUMBER,
    sha256      VARCHAR2(64));

  -- ------------------------------------------------------------------ Helfer

  FUNCTION einzeilig(p_text VARCHAR2) RETURN VARCHAR2 IS
  BEGIN
    RETURN SUBSTR(TRIM(REPLACE(REPLACE(p_text, CHR(13), ' '), CHR(10), ' ')), 1, 2000);
  END einzeilig;

  FUNCTION ms_seit(p_beginn TIMESTAMP) RETURN NUMBER IS
    l_d INTERVAL DAY TO SECOND := LOCALTIMESTAMP - p_beginn;
  BEGIN
    RETURN ROUND((EXTRACT(DAY FROM l_d) * 86400 + EXTRACT(HOUR FROM l_d) * 3600 + EXTRACT(MINUTE FROM l_d) * 60
                  + EXTRACT(SECOND FROM l_d)) * 1000);
  END ms_seit;

  FUNCTION tabelle(p_name VARCHAR2) RETURN mdb_mediatabelle%ROWTYPE IS
    t mdb_mediatabelle%ROWTYPE;
  BEGIN
    BEGIN
      SELECT *
        INTO t
        FROM mdb_mediatabelle
       WHERE name = UPPER(TRIM(p_name));
    EXCEPTION
      WHEN NO_DATA_FOUND THEN
        RAISE_APPLICATION_ERROR(mdb_fehler.c_tabelle_unbekannt,
          'Die Mediatabelle ' || NVL(SUBSTR(UPPER(TRIM(p_name)), 1, 60), '(leer)') || ' steht nicht im Katalog.');
    END;
    IF t.zustand <> 'ANGELEGT' THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_zustand_falsch,
        'Die Mediatabelle ' || t.name || ' ist noch ein Entwurf - erst mdb_tabellen.anlegen.');
    END IF;
    RETURN t;
  END tabelle;

  -- Eine Quelle zum Schreiben. ORA-20901, ORA-20905.
  FUNCTION schreibquelle(p_name VARCHAR2) RETURN mdb_quelle%ROWTYPE IS
    q mdb_quelle%ROWTYPE;
  BEGIN
    BEGIN
      SELECT *
        INTO q
        FROM mdb_quelle
       WHERE name = UPPER(TRIM(p_name));
    EXCEPTION
      WHEN NO_DATA_FOUND THEN
        RAISE_APPLICATION_ERROR(mdb_fehler.c_quelle_unbekannt,
          'Die Quelle ' || NVL(SUBSTR(UPPER(TRIM(p_name)), 1, 60), '(leer)') || ' steht nicht im Katalog.');
    END;
    IF q.art <> 'SCHREIBEN' THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_nur_lesen,
        'Die Quelle ' || q.name || ' ist nur zum Lesen eingetragen - dorthin wird nichts ausgelagert.');
    END IF;
    RETURN q;
  END schreibquelle;

  -- Liest, was das Paket von einer Fassung wissen muss. ORA-20929.
  FUNCTION lies(p_tabelle mdb_mediatabelle%ROWTYPE, p_fassung_id NUMBER) RETURN t_fassung IS
    r t_fassung;
    n VARCHAR2(30) := LOWER(p_tabelle.name);
  BEGIN
    EXECUTE IMMEDIATE
      'SELECT f.medium_id, m.kennung, f.bezeichnung, f.speicherart, q.name, f.datei, f.url, f.dateiname, f.bytes,' ||
      '       f.sha256' ||
      '  FROM ' || n || '_fassung f' ||
      '  JOIN ' || n || ' m ON m.medium_id = f.medium_id' ||
      '  LEFT JOIN mdb_quelle q ON q.quelle_id = f.quelle_id' ||
      ' WHERE f.fassung_id = :f'
      INTO r.medium_id, r.kennung, r.bezeichnung, r.speicherart, r.quelle, r.datei, r.url, r.dateiname, r.bytes,
           r.sha256
      USING p_fassung_id;
    RETURN r;
  EXCEPTION
    WHEN NO_DATA_FOUND THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_fassung_unbekannt,
        'In ' || p_tabelle.name || ' gibt es keine Fassung mit der Nummer ' || NVL(TO_CHAR(p_fassung_id), '(leer)') ||
        '.');
  END lies;

  -- Wo der Inhalt einer Fassung liegt, in Worten.
  FUNCTION ort(r t_fassung) RETURN VARCHAR2 IS
  BEGIN
    RETURN CASE r.speicherart
             WHEN 'BFILE' THEN r.quelle || '/' || r.datei
             WHEN 'URL' THEN r.url
             ELSE c_drinnen
           END;
  END ort;

  -- Eine Zeile im Protokoll, in der Transaktion des Aufrufers.
  PROCEDURE merke(p_lauf_id NUMBER, p_tabelle VARCHAR2, p_fassung_id NUMBER, r t_fassung, p_nach VARCHAR2,
                  p_ziel VARCHAR2, p_bytes NUMBER, p_sha VARCHAR2, p_beginn TIMESTAMP) IS
    -- die Helfer des Rumpfs kennt SQL nicht: erst rechnen, dann einfuegen
    l_herkunft VARCHAR2(2000) := SUBSTR(ort(r), 1, 2000);
    l_ms       NUMBER := ms_seit(p_beginn);
  BEGIN
    INSERT INTO mdb_umlagerung (lauf_id, tabelle, fassung_id, medium_id, kennung, bezeichnung, von, nach, herkunft,
                                ziel, bytes, sha256, ergebnis, dauer_ms)
    VALUES (p_lauf_id, p_tabelle, p_fassung_id, r.medium_id, SUBSTR(r.kennung, 1, 60), SUBSTR(r.bezeichnung, 1, 100),
            r.speicherart, p_nach, l_herkunft, SUBSTR(p_ziel, 1, 2000), p_bytes, p_sha, 'OK', l_ms);
  END merke;

  -- Eine Zeile im Protokoll ueber ein gescheitertes Umlagern - in eigener Transaktion.
  -- Im gewoehnlichen Ablauf wird hier kein Fehler abgefangen: Fehlt die
  -- Mediatabelle oder die Fassung, zeigt das eine Abfrage, die immer eine Zeile
  -- liefert. Sonst ginge dem Aufrufer beim Weiterreichen die Fehlernummer verloren.
  PROCEDURE merke_fehler(p_lauf_id NUMBER, p_tabelle VARCHAR2, p_fassung_id NUMBER, p_nach VARCHAR2,
                         p_meldung VARCHAR2, p_beginn TIMESTAMP) IS
    PRAGMA AUTONOMOUS_TRANSACTION;
    r          t_fassung;
    l_da       NUMBER;
    l_name     VARCHAR2(30);
    l_herkunft VARCHAR2(2000);
    l_meldung  VARCHAR2(4000);
    l_ms       NUMBER;
    l_nach     VARCHAR2(5);
  BEGIN
    l_meldung := SUBSTRB(einzeilig(p_meldung), 1, 2000);
    l_ms      := ms_seit(p_beginn);
    l_nach    := CASE WHEN UPPER(TRIM(p_nach)) = 'BFILE' THEN 'BFILE' ELSE 'BLOB' END;
    SELECT COUNT(*), MAX(name)
      INTO l_da, l_name
      FROM mdb_mediatabelle
     WHERE name = UPPER(TRIM(p_tabelle))
       AND zustand = 'ANGELEGT';
    IF l_da = 0 THEN
      -- ohne Mediatabelle gibt es nichts, woran die Zeile haengen koennte
      RETURN;
    END IF;
    -- MAX: eine Zeile, auch wenn es die Fassung nicht gibt
    EXECUTE IMMEDIATE
      'SELECT MAX(f.medium_id), MAX(m.kennung), MAX(f.bezeichnung), MAX(f.speicherart), MAX(q.name), MAX(f.datei),' ||
      '       MAX(f.url)' ||
      '  FROM ' || LOWER(l_name) || '_fassung f' ||
      '  JOIN ' || LOWER(l_name) || ' m ON m.medium_id = f.medium_id' ||
      '  LEFT JOIN mdb_quelle q ON q.quelle_id = f.quelle_id' ||
      ' WHERE f.fassung_id = :f'
      INTO r.medium_id, r.kennung, r.bezeichnung, r.speicherart, r.quelle, r.datei, r.url
      USING p_fassung_id;
    IF r.speicherart IS NOT NULL THEN
      l_herkunft := SUBSTR(ort(r), 1, 2000);
    END IF;
    INSERT INTO mdb_umlagerung (lauf_id, tabelle, fassung_id, medium_id, kennung, bezeichnung, von, nach, herkunft,
                                ergebnis, meldung, dauer_ms)
    VALUES (p_lauf_id, l_name, p_fassung_id, r.medium_id, SUBSTR(r.kennung, 1, 60), SUBSTR(r.bezeichnung, 1, 100),
            r.speicherart, l_nach, l_herkunft, 'FEHLER', l_meldung, l_ms);
    COMMIT;
  EXCEPTION
    WHEN OTHERS THEN
      -- das Protokoll darf das Umlagern nie aufhalten
      ROLLBACK;
  END merke_fehler;

  -- Reicht einen eigenen Fehler (ORA-20000 bis ORA-20999) mit derselben Nummer
  -- und Meldung neu weiter. Kehrt bei jedem anderen Fehler zurueck - dann
  -- folgt beim Aufrufer RAISE.
  PROCEDURE reiche_weiter(p_code NUMBER, p_meldung VARCHAR2) IS
    l_text VARCHAR2(4000) := p_meldung;
  BEGIN
    IF p_code BETWEEN -20999 AND -20000 THEN
      IF INSTR(l_text, CHR(10)) > 0 THEN
        l_text := SUBSTR(l_text, 1, INSTR(l_text, CHR(10)) - 1);
      END IF;
      RAISE_APPLICATION_ERROR(p_code, SUBSTRB(REGEXP_REPLACE(l_text, '^ORA-[0-9]+: '), 1, 2000));
    END IF;
  END reiche_weiter;

  -- Schreibt einen Inhalt als Datei. Gelingt es nicht, bleibt keine halbe Datei. ORA-20903.
  PROCEDURE schreibe(q mdb_quelle%ROWTYPE, p_datei VARCHAR2, p_inhalt BLOB) IS
    l_datei  UTL_FILE.FILE_TYPE;
    l_laenge NUMBER := NVL(DBMS_LOB.GETLENGTH(p_inhalt), 0);
    l_ab     NUMBER := 1;
    l_n      BINARY_INTEGER;
    l_stueck RAW(32767);
  BEGIN
    BEGIN
      l_datei := UTL_FILE.FOPEN(q.verzeichnis, p_datei, 'wb', 32767);
      WHILE l_ab <= l_laenge LOOP
        l_n := 32767;
        DBMS_LOB.READ(p_inhalt, l_n, l_ab, l_stueck);
        UTL_FILE.PUT_RAW(l_datei, l_stueck, TRUE);
        l_ab := l_ab + l_n;
      END LOOP;
      UTL_FILE.FCLOSE(l_datei);
    EXCEPTION
      WHEN OTHERS THEN
        DECLARE
          l_meldung VARCHAR2(4000) := einzeilig(SQLERRM);
        BEGIN
          IF UTL_FILE.IS_OPEN(l_datei) THEN
            UTL_FILE.FCLOSE(l_datei);
          END IF;
          BEGIN
            UTL_FILE.FREMOVE(q.verzeichnis, p_datei);
          EXCEPTION
            WHEN OTHERS THEN
              NULL;
          END;
          RAISE_APPLICATION_ERROR(mdb_fehler.c_nicht_lesbar,
            'Der Datenbankdienst kann ' || p_datei || ' in der Quelle ' || q.name || ' nicht schreiben - Meldung: ' ||
            l_meldung);
        END;
    END;
  END schreibe;

  -- Sorgt dafuer, dass am Ziel eine Datei mit genau diesem Inhalt liegt.
  -- p_geschrieben sagt, ob dieser Aufruf sie geschrieben hat. ORA-20906, 20931, 20943.
  PROCEDURE lege_ab(q mdb_quelle%ROWTYPE, p_datei VARCHAR2, p_inhalt BLOB, p_sha VARCHAR2,
                    p_geschrieben OUT BOOLEAN) IS
  BEGIN
    p_geschrieben := FALSE;
    IF TRIM(p_datei) IS NULL THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_angabe_ungueltig,
        'Die Fassung hat keinen Dateinamen - bitte einen nennen: in der Bibliothek, Blatt Fassungen, Umlagern.');
    END IF;
    IF LENGTH(p_datei) > 255 OR INSTR(p_datei, '\') > 0 OR INSTR(p_datei, '/') > 0
       OR INSTR(p_datei, '..') > 0 THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_angabe_ungueltig,
        'Ein Dateiname ohne Ordneranteil wird erwartet, nicht: ' || NVL(SUBSTR(p_datei, 1, 80), '(leer)'));
    END IF;
    IF mdb_datei.vorhanden(q.name, p_datei) = 1 THEN
      IF mdb_datei.sha256(q.name, p_datei) = p_sha THEN
        RETURN;
      END IF;
      RAISE_APPLICATION_ERROR(mdb_fehler.c_datei_vorhanden,
        'In der Quelle ' || q.name || ' liegt schon eine Datei ' || p_datei || ' mit anderem Inhalt - sie bleibt, wie' ||
        ' sie ist. Bitte einen anderen Dateinamen nennen: in der Bibliothek, Blatt Fassungen, Umlagern.');
    END IF;
    schreibe(q, p_datei, p_inhalt);
    p_geschrieben := TRUE;
    IF mdb_datei.sha256(q.name, p_datei) <> p_sha THEN
      BEGIN
        UTL_FILE.FREMOVE(q.verzeichnis, p_datei);
      EXCEPTION
        WHEN OTHERS THEN
          NULL;
      END;
      p_geschrieben := FALSE;
      RAISE_APPLICATION_ERROR(mdb_fehler.c_inhalt_anders,
        'Die geschriebene Datei ' || p_datei || ' ist anders als der Inhalt der Fassung (SHA-256) - sie ist wieder' ||
        ' entfernt, die Fassung ist, wie sie war.');
    END IF;
  END lege_ab;

  -- Nimmt die Datei zurueck, die dieser Aufruf geschrieben hat.
  PROCEDURE nimm_zurueck(q mdb_quelle%ROWTYPE, p_datei VARCHAR2, p_geschrieben BOOLEAN) IS
  BEGIN
    IF p_geschrieben THEN
      UTL_FILE.FREMOVE(q.verzeichnis, p_datei);
    END IF;
  EXCEPTION
    WHEN OTHERS THEN
      NULL;
  END nimm_zurueck;

  -- Der Dateiname am Ende einer Adresse, ohne Abfrage und Anker.
  FUNCTION name_aus(p_url VARCHAR2) RETURN VARCHAR2 IS
  BEGIN
    RETURN SUBSTR(REGEXP_SUBSTR(REGEXP_REPLACE(p_url, '[?#].*$', ''), '[^/]+$'), 1, 255);
  END name_aus;

  -- ------------------------------------------------------------- oeffentlich

  FUNCTION lauf RETURN NUMBER IS
  BEGIN
    RETURN mdb_umlagerlauf_seq.NEXTVAL;
  END lauf;

  PROCEDURE einlagern(p_tabelle    VARCHAR2,
                      p_fassung_id NUMBER,
                      p_lauf_id    NUMBER DEFAULT NULL) IS
    l_beginn TIMESTAMP := LOCALTIMESTAMP;
    t        mdb_mediatabelle%ROWTYPE;
    r        t_fassung;
    l_inhalt BLOB;
    l_sha    VARCHAR2(64);
    l_bytes  NUMBER;
    l_name   VARCHAR2(1020);
    l_code   NUMBER;
    l_fehler VARCHAR2(4000);
  BEGIN
    t := tabelle(p_tabelle);
    r := lies(t, p_fassung_id);
    IF r.speicherart <> 'BFILE' THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_umlagern_falsch,
        'Einlagern geht von einem Verweis aus; die Fassung "' || r.bezeichnung || '" von ' || r.kennung || ' ist ' ||
        CASE r.speicherart WHEN 'BLOB' THEN 'schon eingelagert' ELSE 'eine Adresse - die holt aus_adresse herein' END
        || '.');
    END IF;
    l_inhalt := mdb_datei.inhalt(r.quelle, r.datei);
    l_sha := mdb_datei.sha256(l_inhalt);
    l_bytes := DBMS_LOB.GETLENGTH(l_inhalt);
    IF r.sha256 IS NOT NULL AND l_sha <> r.sha256 THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_inhalt_anders,
        'Die Datei ' || r.datei || ' in ' || r.quelle || ' ist anders, als die Fassung sie kennt (SHA-256) - erst im' ||
        ' Abgleich auffrischen, dann einlagern.');
    END IF;
    l_name := NVL(r.dateiname, r.datei);
    EXECUTE IMMEDIATE
      'UPDATE ' || LOWER(t.name) || '_fassung' ||
      '   SET speicherart = ''BLOB'', inhalt = :i, quelle_id = NULL, datei = NULL, dateiname = :n, bytes = :b,' ||
      '       sha256 = :s' ||
      ' WHERE fassung_id = :f'
      USING l_inhalt, l_name, l_bytes, l_sha, p_fassung_id;
    merke(p_lauf_id, t.name, p_fassung_id, r, 'BLOB', c_drinnen, l_bytes, l_sha, l_beginn);
    IF DBMS_LOB.ISTEMPORARY(l_inhalt) = 1 THEN
      DBMS_LOB.FREETEMPORARY(l_inhalt);
    END IF;
  EXCEPTION
    WHEN OTHERS THEN
      l_code   := SQLCODE;
      l_fehler := SQLERRM;
      BEGIN
        IF l_inhalt IS NOT NULL AND DBMS_LOB.ISTEMPORARY(l_inhalt) = 1 THEN
          DBMS_LOB.FREETEMPORARY(l_inhalt);
        END IF;
      EXCEPTION
        WHEN OTHERS THEN
          NULL;
      END;
      merke_fehler(p_lauf_id, p_tabelle, p_fassung_id, 'BLOB', l_fehler, l_beginn);
      reiche_weiter(l_code, l_fehler);
      RAISE;
  END einlagern;

  PROCEDURE auslagern(p_tabelle    VARCHAR2,
                      p_fassung_id NUMBER,
                      p_quelle     VARCHAR2,
                      p_datei      VARCHAR2 DEFAULT NULL,
                      p_lauf_id    NUMBER   DEFAULT NULL) IS
    l_beginn      TIMESTAMP := LOCALTIMESTAMP;
    t             mdb_mediatabelle%ROWTYPE;
    q             mdb_quelle%ROWTYPE;
    r             t_fassung;
    l_inhalt      BLOB;
    l_sha         VARCHAR2(64);
    l_bytes       NUMBER;
    l_datei       VARCHAR2(1020);
    l_geschrieben BOOLEAN := FALSE;
    l_code        NUMBER;
    l_fehler      VARCHAR2(4000);
  BEGIN
    t := tabelle(p_tabelle);
    r := lies(t, p_fassung_id);
    IF r.speicherart <> 'BLOB' THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_umlagern_falsch,
        'Auslagern geht von einer eingelagerten Fassung aus; die Fassung "' || r.bezeichnung || '" von ' || r.kennung ||
        ' ist ' || CASE r.speicherart WHEN 'BFILE' THEN 'schon ein Verweis' ELSE 'eine Adresse - die holt' ||
        ' aus_adresse herein' END || '.');
    END IF;
    q := schreibquelle(p_quelle);
    l_datei := NVL(TRIM(p_datei), r.dateiname);
    EXECUTE IMMEDIATE 'SELECT inhalt FROM ' || LOWER(t.name) || '_fassung WHERE fassung_id = :f'
      INTO l_inhalt
      USING p_fassung_id;
    l_sha := mdb_datei.sha256(l_inhalt);
    l_bytes := DBMS_LOB.GETLENGTH(l_inhalt);
    IF r.sha256 IS NOT NULL AND l_sha <> r.sha256 THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_inhalt_anders,
        'Der eingelagerte Inhalt der Fassung "' || r.bezeichnung || '" von ' || r.kennung || ' passt nicht zu ihrer' ||
        ' SHA-256 - ausgelagert wird so nichts.');
    END IF;
    lege_ab(q, l_datei, l_inhalt, l_sha, l_geschrieben);
    BEGIN
      EXECUTE IMMEDIATE
        'UPDATE ' || LOWER(t.name) || '_fassung' ||
        '   SET speicherart = ''BFILE'', inhalt = NULL, quelle_id = :q, datei = :d, dateiname = :n, bytes = :b,' ||
        '       sha256 = :s' ||
        ' WHERE fassung_id = :f'
        USING q.quelle_id, l_datei, l_datei, l_bytes, l_sha, p_fassung_id;
      mdb_abgleich.zuordnen(t.name, q.name);
      merke(p_lauf_id, t.name, p_fassung_id, r, 'BFILE', q.name || '/' || l_datei, l_bytes, l_sha, l_beginn);
    EXCEPTION
      WHEN OTHERS THEN
        l_code   := SQLCODE;
        l_fehler := SQLERRM;
        nimm_zurueck(q, l_datei, l_geschrieben);
        reiche_weiter(l_code, l_fehler);
        RAISE;
    END;
  EXCEPTION
    WHEN OTHERS THEN
      l_code   := SQLCODE;
      l_fehler := SQLERRM;
      merke_fehler(p_lauf_id, p_tabelle, p_fassung_id, 'BFILE', l_fehler, l_beginn);
      reiche_weiter(l_code, l_fehler);
      RAISE;
  END auslagern;

  PROCEDURE aus_adresse(p_tabelle    VARCHAR2,
                        p_fassung_id NUMBER,
                        p_inhalt     BLOB,
                        p_quelle     VARCHAR2 DEFAULT NULL,
                        p_datei      VARCHAR2 DEFAULT NULL,
                        p_lauf_id    NUMBER   DEFAULT NULL) IS
    l_beginn      TIMESTAMP := LOCALTIMESTAMP;
    t             mdb_mediatabelle%ROWTYPE;
    q             mdb_quelle%ROWTYPE;
    r             t_fassung;
    l_sha         VARCHAR2(64);
    l_bytes       NUMBER;
    l_datei       VARCHAR2(1020);
    l_geschrieben BOOLEAN := FALSE;
    l_code        NUMBER;
    l_fehler      VARCHAR2(4000);
  BEGIN
    t := tabelle(p_tabelle);
    r := lies(t, p_fassung_id);
    IF r.speicherart <> 'URL' THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_umlagern_falsch,
        'Die Fassung "' || r.bezeichnung || '" von ' || r.kennung || ' ist keine Adresse.');
    END IF;
    l_bytes := NVL(DBMS_LOB.GETLENGTH(p_inhalt), 0);
    IF l_bytes = 0 THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_angabe_ungueltig,
        'Von der Adresse kam kein Inhalt - umgelagert wird so nichts.');
    END IF;
    l_sha := mdb_datei.sha256(p_inhalt);
    IF r.sha256 IS NOT NULL AND l_sha <> r.sha256 THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_inhalt_anders,
        'Hinter der Adresse liegt etwas anderes, als die Fassung kennt (SHA-256) - sie bleibt eine Adresse.');
    END IF;
    l_datei := NVL(TRIM(p_datei), NVL(r.dateiname, name_aus(r.url)));
    IF p_quelle IS NULL THEN
      EXECUTE IMMEDIATE
        'UPDATE ' || LOWER(t.name) || '_fassung' ||
        '   SET speicherart = ''BLOB'', inhalt = :i, url = NULL, dateiname = :n, bytes = :b, sha256 = :s' ||
        ' WHERE fassung_id = :f'
        USING p_inhalt, l_datei, l_bytes, l_sha, p_fassung_id;
      merke(p_lauf_id, t.name, p_fassung_id, r, 'BLOB', c_drinnen, l_bytes, l_sha, l_beginn);
    ELSE
      q := schreibquelle(p_quelle);
      lege_ab(q, l_datei, p_inhalt, l_sha, l_geschrieben);
      BEGIN
        EXECUTE IMMEDIATE
          'UPDATE ' || LOWER(t.name) || '_fassung' ||
          '   SET speicherart = ''BFILE'', url = NULL, quelle_id = :q, datei = :d, dateiname = :n, bytes = :b,' ||
          '       sha256 = :s' ||
          ' WHERE fassung_id = :f'
          USING q.quelle_id, l_datei, l_datei, l_bytes, l_sha, p_fassung_id;
        mdb_abgleich.zuordnen(t.name, q.name);
        merke(p_lauf_id, t.name, p_fassung_id, r, 'BFILE', q.name || '/' || l_datei, l_bytes, l_sha, l_beginn);
      EXCEPTION
        WHEN OTHERS THEN
          l_code   := SQLCODE;
          l_fehler := SQLERRM;
          nimm_zurueck(q, l_datei, l_geschrieben);
          reiche_weiter(l_code, l_fehler);
          RAISE;
      END;
    END IF;
    -- jetzt kann die Datenbank lesen, was bisher nur das Studio lesen konnte; wirft nicht
    mdb_eigenschaften.ergaenzen(t.name, p_fassung_id);
  EXCEPTION
    WHEN OTHERS THEN
      l_code   := SQLCODE;
      l_fehler := SQLERRM;
      merke_fehler(p_lauf_id, p_tabelle, p_fassung_id, CASE WHEN p_quelle IS NULL THEN 'BLOB' ELSE 'BFILE' END,
                   l_fehler, l_beginn);
      reiche_weiter(l_code, l_fehler);
      RAISE;
  END aus_adresse;

  PROCEDURE gescheitert(p_tabelle    VARCHAR2,
                        p_fassung_id NUMBER,
                        p_nach       VARCHAR2,
                        p_meldung    VARCHAR2,
                        p_lauf_id    NUMBER DEFAULT NULL) IS
  BEGIN
    merke_fehler(p_lauf_id, p_tabelle, p_fassung_id, p_nach, p_meldung, LOCALTIMESTAMP);
  END gescheitert;

END mdb_umlagern;
/
SHOW ERRORS PACKAGE BODY mediadb.mdb_umlagern
