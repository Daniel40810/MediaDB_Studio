-- ===========================================================================
-- MEDIADB - Stufe F1 / 73: Paket MDB_ABGLEICH, Ordner gegen Mediatabelle
--
-- Der Abgleich vergleicht, was im Ordner einer Quelle liegt, mit dem, was eine
-- Mediatabelle davon weiss (Entscheidungen 2 bis 12 zu Stufe F):
--
--   Zuordnung  zuordnen, loesen, aus_bestand: welche Quelle zu welcher
--              Mediatabelle gehoert. Eine Quelle, die Medien der Tabelle
--              benutzen, laesst sich nicht loesen (ORA-20908).
--
--   Lauf       id := mdb_abgleich.beginnen('FOTO', 'MEDIEN');     -- Art ORDNER
--              mdb_abgleich.datei(id, 'mole.jpg', 81234);         -- je Datei, die
--                                                                 -- das Studio sieht
--              mdb_abgleich.auswerten(id);
--
--              Die Datenbank kann einen Ordner nicht auflisten; deshalb nennt
--              das Studio die Dateien. Alles andere prueft die Datenbank selbst:
--                Textdateien der Mediatabelle   da? SHA-256 wie beim Laden?
--                Verweise (BFILE)               da? Groesse gleich? Mit
--                                               p_gruendlich = 'J' auch SHA-256.
--              Was das Studio gesehen hat und keiner kennt:
--                Textdatei mit Kopfzeilen       NEU - mit der Kennung, die sie
--                                               bekaeme; die Dateien, die sie
--                                               nennt, sind ZU_TEXT
--                Datei, die eingelagert vorliegt  EINGELAGERT (gleicher Name,
--                                               gleiche Groesse)
--                Probedatei der Quelle          HINWEIS - ein Dokument wie videos.json,
--                                               an dem mdb_quellen den Zugriff prueft;
--                                               ein Bild oder Film waere NEU
--                Mediendatei                    NEU
--                Unterordner, anderes           HINWEIS
--              Art VERWEISE laesst das Sichten weg (das Studio sieht den Ordner
--              nicht): dann gibt es keine neuen Dateien, nur den Zustand der
--              Verweise.
--
--   Adressen   id := mdb_abgleich.beginnen('FOTO', NULL, 'ADRESSEN');
--              mdb_abgleich.adresse(id, 4711, 'UNVERAENDERT', 81234);  -- je
--                                              -- Adresse, vom Studio abgefragt
--              mdb_abgleich.beenden(id);
--
--   Folgen     medium_aus_datei     legt zu einer neuen Mediendatei ein Medium
--                                   mit einem Verweis an (Entscheidung 7)
--              fassung_auffrischen  liest Groesse, SHA-256 und Eigenschaften
--                                   eines Verweises neu (Entscheidung 8)
--              Neue und geaenderte Textdateien laedt MDB_LADEN.
--
-- Die Befunde eines Laufs stehen in MDB_ABGLEICH_ZEILE; ein neuer Lauf zur
-- selben Mediatabelle und Quelle ersetzt sie. Die Zahlen jedes Laufs bleiben in
-- MDB_ABGLEICHLAUF. Der Abgleich loescht weder Dateien noch Medien.
--
-- Dateinamen vergleicht das Paket ohne Ruecksicht auf Gross- und Kleinschreibung,
-- wie das Dateisystem unter Windows.
--
-- Die Hinweise zu den Befunden zeigt das Studio, wie sie sind; deshalb kommen
-- sie ohne Woerter aus, die einen Umlaut braeuchten.
--
-- Kein COMMIT: der Aufrufer fasst zusammen, was zusammengehoert.
-- Fehler: ORA-20940 (Lauf unbekannt), ORA-20941 (Lauf passt nicht), dazu die
-- des Katalogs (ORA-20901, 20908, 20910, 20912) und von MDB_MEDIEN.
-- ===========================================================================
PROMPT
PROMPT === 73 MEDIADB: Paket MDB_ABGLEICH ===

ALTER SESSION SET CURRENT_SCHEMA = MEDIADB;

CREATE OR REPLACE PACKAGE mdb_abgleich AUTHID DEFINER AS

  c_ordner   CONSTANT VARCHAR2(10) := 'ORDNER';
  c_verweise CONSTANT VARCHAR2(10) := 'VERWEISE';
  c_adressen CONSTANT VARCHAR2(10) := 'ADRESSEN';

  -- Ordnet eine Quelle einer Mediatabelle zu; schon zugeordnet ist kein Fehler.
  PROCEDURE zuordnen(p_tabelle VARCHAR2, p_quelle VARCHAR2);

  -- Loest die Zuordnung. ORA-20908, solange Medien der Tabelle die Quelle benutzen.
  PROCEDURE loesen(p_tabelle VARCHAR2, p_quelle VARCHAR2);

  -- Wie viele Textdateien und Verweise der Mediatabelle in der Quelle liegen.
  FUNCTION benutzt(p_tabelle VARCHAR2, p_quelle VARCHAR2) RETURN NUMBER;

  -- Ordnet der Mediatabelle alle Quellen zu, die ihre Medien schon benutzen.
  -- Nennt, wie viele dazugekommen sind.
  FUNCTION aus_bestand(p_tabelle VARCHAR2) RETURN NUMBER;

  -- Beginnt einen Lauf und nennt seine Nummer. Verwirft die Befunde des vorigen
  -- Laufs zur selben Mediatabelle und Quelle. p_art: ORDNER, VERWEISE, ADRESSEN.
  FUNCTION beginnen(p_tabelle    VARCHAR2,
                    p_quelle     VARCHAR2,
                    p_art        VARCHAR2 DEFAULT 'ORDNER',
                    p_gruendlich VARCHAR2 DEFAULT 'N',
                    p_bemerkung  VARCHAR2 DEFAULT NULL) RETURN NUMBER;

  -- Eine Datei (oder mit p_ordner = 'J' ein Unterordner), die das Studio im
  -- Ordner der Quelle sieht. Nur in einem Lauf der Art ORDNER.
  PROCEDURE datei(p_abgleich_id NUMBER,
                  p_datei       VARCHAR2,
                  p_bytes       NUMBER,
                  p_ordner      VARCHAR2 DEFAULT 'N');

  -- Prueft die Verweise, bestimmt die gesehenen Dateien, zaehlt und schliesst
  -- den Lauf. Fuer ORDNER und VERWEISE.
  PROCEDURE auswerten(p_abgleich_id NUMBER);

  -- Der Befund zu einer Adresse, den das Studio beim Abfragen gewonnen hat:
  -- UNVERAENDERT, GEAENDERT, FEHLT oder HINWEIS. Nur in einem Lauf ADRESSEN.
  PROCEDURE adresse(p_abgleich_id NUMBER,
                    p_fassung_id  NUMBER,
                    p_befund      VARCHAR2,
                    p_bytes_ist   NUMBER   DEFAULT NULL,
                    p_hinweis     VARCHAR2 DEFAULT NULL);

  -- Zaehlt und schliesst einen Lauf ADRESSEN.
  PROCEDURE beenden(p_abgleich_id NUMBER);

  -- Legt zu einer Mediendatei der Quelle ein Medium mit einem Verweis an und
  -- nennt seinen Schluessel. Kennung: Quelle/Dateiname ohne Endung - ist die
  -- vergeben, mit Endung. Titel aus dem Namen, Art aus der Endung.
  FUNCTION medium_aus_datei(p_tabelle VARCHAR2, p_quelle VARCHAR2, p_datei VARCHAR2) RETURN NUMBER;

  -- Liest Groesse, SHA-256 und Eigenschaften eines Verweises (BFILE) neu.
  PROCEDURE fassung_auffrischen(p_tabelle VARCHAR2, p_fassung_id NUMBER);

END mdb_abgleich;
/
SHOW ERRORS PACKAGE mediadb.mdb_abgleich

CREATE OR REPLACE PACKAGE BODY mdb_abgleich AS

  -- ------------------------------------------------------------------ Helfer

  FUNCTION einzeilig(p_text VARCHAR2) RETURN VARCHAR2 IS
  BEGIN
    RETURN SUBSTR(TRIM(REPLACE(REPLACE(p_text, CHR(13), ' '), CHR(10), ' ')), 1, 1000);
  END einzeilig;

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

  FUNCTION quelle(p_name VARCHAR2) RETURN mdb_quelle%ROWTYPE IS
    q mdb_quelle%ROWTYPE;
  BEGIN
    SELECT *
      INTO q
      FROM mdb_quelle
     WHERE name = UPPER(TRIM(p_name));
    RETURN q;
  EXCEPTION
    WHEN NO_DATA_FOUND THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_quelle_unbekannt,
        'Die Quelle ' || NVL(SUBSTR(UPPER(TRIM(p_name)), 1, 60), '(leer)') || ' steht nicht im Katalog.');
  END quelle;

  -- Ein Lauf, der noch laeuft. ORA-20940, ORA-20941.
  FUNCTION lauf(p_abgleich_id NUMBER) RETURN mdb_abgleichlauf%ROWTYPE IS
    a mdb_abgleichlauf%ROWTYPE;
  BEGIN
    BEGIN
      SELECT *
        INTO a
        FROM mdb_abgleichlauf
       WHERE abgleich_id = p_abgleich_id;
    EXCEPTION
      WHEN NO_DATA_FOUND THEN
        RAISE_APPLICATION_ERROR(mdb_fehler.c_abgleich_unbekannt,
          'Den Abgleich ' || NVL(TO_CHAR(p_abgleich_id), '(leer)') || ' gibt es nicht.');
    END;
    IF a.zustand <> 'LAEUFT' THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_abgleich_falsch,
        'Der Abgleich ' || a.abgleich_id || ' ist schon beendet (' || a.zustand || ').');
    END IF;
    RETURN a;
  END lauf;

  -- Der Dateiname ohne Endung; ohne Punkt der ganze Name.
  FUNCTION stamm(p_datei VARCHAR2) RETURN VARCHAR2 IS
  BEGIN
    RETURN CASE WHEN INSTR(p_datei, '.', -1) > 1
                THEN SUBSTR(p_datei, 1, INSTR(p_datei, '.', -1) - 1)
                ELSE p_datei END;
  END stamm;

  -- Zaehlt die Befunde eines Laufs und schliesst ihn.
  PROCEDURE schliesse(p_abgleich_id NUMBER, p_dateien NUMBER, p_verweise NUMBER) IS
  BEGIN
    UPDATE mdb_abgleichlauf a
       SET (a.unveraendert, a.neu, a.geaendert, a.fehlt, a.hinweise) =
           (SELECT COUNT(CASE WHEN z.befund = 'UNVERAENDERT' THEN 1 END),
                   COUNT(CASE WHEN z.befund = 'NEU' THEN 1 END),
                   COUNT(CASE WHEN z.befund = 'GEAENDERT' THEN 1 END),
                   COUNT(CASE WHEN z.befund = 'FEHLT' THEN 1 END),
                   COUNT(CASE WHEN z.befund = 'HINWEIS' THEN 1 END)
              FROM mdb_abgleich_zeile z
             WHERE z.abgleich_id = a.abgleich_id),
           a.dateien  = p_dateien,
           a.verweise = p_verweise,
           a.ende     = SYSTIMESTAMP,
           a.zustand  = 'FERTIG'
     WHERE a.abgleich_id = p_abgleich_id;
  END schliesse;

  -- ------------------------------------------------------------- Zuordnung

  PROCEDURE zuordnen(p_tabelle VARCHAR2, p_quelle VARCHAR2) IS
    t mdb_mediatabelle%ROWTYPE := tabelle(p_tabelle);
    q mdb_quelle%ROWTYPE := quelle(p_quelle);
  BEGIN
    INSERT INTO mdb_tabelle_quelle (tabelle, quelle_id)
    SELECT t.name, q.quelle_id
      FROM dual
     WHERE NOT EXISTS (SELECT 1
                         FROM mdb_tabelle_quelle z
                        WHERE z.tabelle = t.name
                          AND z.quelle_id = q.quelle_id);
  END zuordnen;

  FUNCTION benutzt(p_tabelle VARCHAR2, p_quelle VARCHAR2) RETURN NUMBER IS
    t mdb_mediatabelle%ROWTYPE := tabelle(p_tabelle);
    q mdb_quelle%ROWTYPE := quelle(p_quelle);
    n NUMBER;
  BEGIN
    EXECUTE IMMEDIATE
      'SELECT (SELECT COUNT(*) FROM ' || LOWER(t.name) || ' WHERE text_quelle_id = :q1)' ||
      '     + (SELECT COUNT(*) FROM ' || LOWER(t.name) || '_fassung WHERE quelle_id = :q2)' ||
      '  FROM dual'
      INTO n
      USING q.quelle_id, q.quelle_id;
    RETURN n;
  END benutzt;

  PROCEDURE loesen(p_tabelle VARCHAR2, p_quelle VARCHAR2) IS
    t mdb_mediatabelle%ROWTYPE := tabelle(p_tabelle);
    q mdb_quelle%ROWTYPE := quelle(p_quelle);
    n NUMBER := benutzt(p_tabelle, p_quelle);
  BEGIN
    IF n > 0 THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_quelle_benutzt,
        'Die Quelle ' || q.name || ' bleibt der Mediatabelle ' || t.name || ' zugeordnet: ' || n ||
        ' Textdateien und Verweise ihrer Medien liegen dort.');
    END IF;
    DELETE FROM mdb_tabelle_quelle
     WHERE tabelle = t.name
       AND quelle_id = q.quelle_id;
  END loesen;

  FUNCTION aus_bestand(p_tabelle VARCHAR2) RETURN NUMBER IS
    t mdb_mediatabelle%ROWTYPE := tabelle(p_tabelle);
  BEGIN
    EXECUTE IMMEDIATE
      'INSERT INTO mdb_tabelle_quelle (tabelle, quelle_id)' ||
      ' SELECT :t1, b.qid' ||
      '   FROM (SELECT text_quelle_id AS qid FROM ' || LOWER(t.name) || ' WHERE text_quelle_id IS NOT NULL' ||
      '          UNION' ||
      '         SELECT quelle_id FROM ' || LOWER(t.name) || '_fassung WHERE quelle_id IS NOT NULL) b' ||
      '  WHERE NOT EXISTS (SELECT 1 FROM mdb_tabelle_quelle z WHERE z.tabelle = :t2 AND z.quelle_id = b.qid)'
      USING t.name, t.name;
    RETURN SQL%ROWCOUNT;
  END aus_bestand;

  -- ------------------------------------------------------------------ Lauf

  FUNCTION beginnen(p_tabelle    VARCHAR2,
                    p_quelle     VARCHAR2,
                    p_art        VARCHAR2 DEFAULT 'ORDNER',
                    p_gruendlich VARCHAR2 DEFAULT 'N',
                    p_bemerkung  VARCHAR2 DEFAULT NULL) RETURN NUMBER IS
    t        mdb_mediatabelle%ROWTYPE := tabelle(p_tabelle);
    q        mdb_quelle%ROWTYPE;
    l_art    VARCHAR2(30) := NVL(UPPER(TRIM(p_art)), c_ordner);
    l_gr     VARCHAR2(1) := CASE WHEN UPPER(TRIM(p_gruendlich)) = 'J' THEN 'J' ELSE 'N' END;
    l_quelle VARCHAR2(30);
    l_id     NUMBER;
  BEGIN
    IF l_art NOT IN (c_ordner, c_verweise, c_adressen) THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_angabe_ungueltig,
        'Die Art eines Abgleichs ist ORDNER, VERWEISE oder ADRESSEN, nicht ' || SUBSTR(l_art, 1, 30) || '.');
    END IF;
    IF l_art <> c_adressen THEN
      q := quelle(p_quelle);
      l_quelle := q.name;
    END IF;

    -- Was vom vorigen Lauf zur selben Mediatabelle und Quelle noch steht, geht
    UPDATE mdb_abgleichlauf a
       SET a.zustand = 'ABGEBROCHEN',
           a.ende    = SYSTIMESTAMP
     WHERE a.tabelle = t.name
       AND a.zustand = 'LAEUFT'
       AND ((l_art = c_adressen AND a.art = c_adressen)
         OR (l_art <> c_adressen AND a.art <> c_adressen AND a.quelle = l_quelle));
    DELETE FROM mdb_abgleich_zeile z
     WHERE z.abgleich_id IN (SELECT a.abgleich_id
                               FROM mdb_abgleichlauf a
                              WHERE a.tabelle = t.name
                                AND ((l_art = c_adressen AND a.art = c_adressen)
                                  OR (l_art <> c_adressen AND a.art <> c_adressen AND a.quelle = l_quelle)));

    INSERT INTO mdb_abgleichlauf (tabelle, quelle, art, gruendlich, bemerkung)
    VALUES (t.name, l_quelle, l_art, l_gr, SUBSTR(p_bemerkung, 1, 400))
    RETURNING abgleich_id INTO l_id;
    RETURN l_id;
  END beginnen;

  PROCEDURE datei(p_abgleich_id NUMBER,
                  p_datei       VARCHAR2,
                  p_bytes       NUMBER,
                  p_ordner      VARCHAR2 DEFAULT 'N') IS
    a mdb_abgleichlauf%ROWTYPE := lauf(p_abgleich_id);
  BEGIN
    IF a.art <> c_ordner THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_abgleich_falsch,
        'Dateien nennt das Studio nur einem Abgleich der Art ORDNER; dieser ist ' || a.art || '.');
    END IF;
    IF TRIM(p_datei) IS NULL OR LENGTH(p_datei) > 255 THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_angabe_ungueltig,
        'Ein Dateiname hat 1 bis 255 Zeichen: ' || NVL(SUBSTR(p_datei, 1, 80), '(leer)'));
    END IF;
    INSERT INTO mdb_abgleich_zeile (abgleich_id, datei, was, befund, bytes_ist)
    VALUES (a.abgleich_id, p_datei,
            CASE WHEN UPPER(TRIM(p_ordner)) = 'J' THEN 'ORDNER' ELSE 'DATEI' END,
            'GESEHEN',
            CASE WHEN UPPER(TRIM(p_ordner)) = 'J' THEN NULL ELSE p_bytes END);
  END datei;

  PROCEDURE auswerten(p_abgleich_id NUMBER) IS
    a          mdb_abgleichlauf%ROWTYPE := lauf(p_abgleich_id);
    t          mdb_mediatabelle%ROWTYPE;
    q          mdb_quelle%ROWTYPE;
    n          VARCHAR2(30);
    c          SYS_REFCURSOR;
    l_medium   NUMBER;
    l_fassung  NUMBER;
    l_kennung  VARCHAR2(240);
    l_bez      VARCHAR2(400);
    l_datei    VARCHAR2(1020);
    l_bytes    NUMBER;
    l_sha      VARCHAR2(64);
    l_dateien  NUMBER := 0;
    l_verweise NUMBER := 0;
    l_jetzt    VARCHAR2(15);

    -- Prueft eine Datei, die die Mediatabelle kennt, und haelt den Befund fest.
    PROCEDURE verweis(p_was VARCHAR2, p_medium NUMBER, p_fassung NUMBER, p_kennung VARCHAR2, p_bez VARCHAR2,
                      p_datei VARCHAR2, p_bytes_soll NUMBER, p_sha_soll VARCHAR2) IS
      l_befund  VARCHAR2(15) := 'UNVERAENDERT';
      l_hinweis VARCHAR2(4000);
      l_ist     NUMBER;
    BEGIN
      BEGIN
        IF mdb_datei.vorhanden(q.name, p_datei) <> 1 THEN
          l_befund := 'FEHLT';
          l_hinweis := 'Die Datei liegt nicht im Ordner der Quelle ' || q.name || '.';
        ELSE
          l_ist := mdb_datei.laenge(q.name, p_datei);
          IF p_was = 'TEXT' THEN
            IF p_sha_soll IS NULL OR mdb_datei.sha256(q.name, p_datei) <> p_sha_soll THEN
              l_befund := 'GEAENDERT';
              l_hinweis := 'Der Inhalt ist anders als beim Laden.';
            END IF;
          ELSIF p_bytes_soll IS NOT NULL AND l_ist <> p_bytes_soll THEN
            l_befund := 'GEAENDERT';
            l_hinweis := 'Die Datei hat ' || l_ist || ' Byte, die Fassung nennt ' || p_bytes_soll || '.';
          ELSIF a.gruendlich = 'J' AND p_sha_soll IS NOT NULL
                AND mdb_datei.sha256(q.name, p_datei) <> p_sha_soll THEN
            l_befund := 'GEAENDERT';
            l_hinweis := 'Bytes gleich, Inhalt anders (SHA-256).';
          END IF;
        END IF;
      EXCEPTION
        WHEN OTHERS THEN
          l_befund := 'HINWEIS';
          l_hinweis := 'Nicht zu lesen: ' || einzeilig(SQLERRM);
      END;
      INSERT INTO mdb_abgleich_zeile (abgleich_id, datei, was, befund, medium_id, fassung_id, kennung, bezeichnung,
                                      bytes_soll, bytes_ist, hinweis)
      VALUES (a.abgleich_id, SUBSTR(p_datei, 1, 255), p_was, l_befund, p_medium, p_fassung, SUBSTR(p_kennung, 1, 60),
              SUBSTR(p_bez, 1, 400), p_bytes_soll, l_ist, l_hinweis);
      l_verweise := l_verweise + 1;
    END verweis;

    -- Eine gesehene Textdatei, die keiner kennt: neu, wenn sie Kopfzeilen hat.
    PROCEDURE neuer_text(p_zeile_id NUMBER, p_datei VARCHAR2) IS
      l_text    CLOB;
      l_koepfe  NUMBER := 0;
      l_kenn    VARCHAR2(4000);
      l_titel   VARCHAR2(4000);
      l_da      NUMBER;
      l_hinweis VARCHAR2(4000);
      l_fehlen  VARCHAR2(4000);
      l_kurz    VARCHAR2(240);
    BEGIN
      l_text := mdb_datei.text(q.name, p_datei);
      IF l_text IS NOT NULL THEN
        SELECT COUNT(*) INTO l_koepfe FROM TABLE(mdb_text.koepfe(l_text));
      END IF;
      IF l_koepfe = 0 THEN
        UPDATE mdb_abgleich_zeile
           SET was = 'SONSTIGES', befund = 'HINWEIS',
               hinweis = 'Textdatei ohne Kopfzeilen (NAME: Wert) - keine Beschreibung eines Mediums.'
         WHERE zeile_id = p_zeile_id;
        RETURN;
      END IF;
      l_kenn := TRIM(mdb_text.kopf(l_text, 'MEDIUM'));
      IF l_kenn IS NULL THEN
        l_kenn := q.name || '/' || NVL(TRIM(mdb_text.kopf(l_text, 'KENNUNG')), stamm(p_datei));
      END IF;
      l_titel := mdb_text.kopf(l_text, 'TITEL');
      l_kurz := SUBSTR(l_kenn, 1, 60);
      EXECUTE IMMEDIATE 'SELECT MAX(medium_id) FROM ' || n || ' WHERE kennung = :k' INTO l_da USING l_kurz;
      IF LENGTH(l_kenn) > 60 THEN
        l_hinweis := 'Kennung mit mehr als 60 Zeichen - so ist die Datei nicht zu laden.';
      ELSIF l_da IS NOT NULL THEN
        l_hinweis := 'Die Kennung ' || l_kenn || ' gibt es in ' || t.name || ' schon.';
      END IF;
      -- Die Dateien, die sie nennt, gehoeren zu ihr
      FOR k IN (SELECT name, wert
                  FROM TABLE(mdb_text.koepfe(l_text))
                 WHERE (name = 'DATEI' OR SUBSTR(name, 1, 6) = 'DATEI_')
                   AND wert IS NOT NULL) LOOP
        UPDATE mdb_abgleich_zeile
           SET was = 'MEDIEN', befund = 'ZU_TEXT', kennung = SUBSTR(l_kenn, 1, 60),
               hinweis = 'Zur neuen Textdatei ' || p_datei || '.'
         WHERE abgleich_id = a.abgleich_id
           AND befund = 'GESEHEN'
           AND was = 'DATEI'
           AND UPPER(datei) = UPPER(TRIM(k.wert));
        IF SQL%ROWCOUNT = 0 THEN
          SELECT COUNT(*)
            INTO l_da
            FROM mdb_abgleich_zeile
           WHERE abgleich_id = a.abgleich_id
             AND UPPER(datei) = UPPER(TRIM(k.wert));
          IF l_da = 0 AND LENGTH(NVL(l_fehlen, '-')) < 3000 THEN
            l_fehlen := l_fehlen || CASE WHEN l_fehlen IS NOT NULL THEN ', ' END || SUBSTR(TRIM(k.wert), 1, 255);
          END IF;
        END IF;
      END LOOP;
      IF l_fehlen IS NOT NULL THEN
        l_hinweis := SUBSTR(l_hinweis || CASE WHEN l_hinweis IS NOT NULL THEN ' ' END ||
                            'Sie nennt Dateien, die im Ordner fehlen: ' || l_fehlen || '.', 1, 4000);
      END IF;
      UPDATE mdb_abgleich_zeile
         SET was = 'TEXT', befund = 'NEU', kennung = SUBSTR(l_kenn, 1, 60), bezeichnung = SUBSTR(l_titel, 1, 400),
             hinweis = l_hinweis
       WHERE zeile_id = p_zeile_id;
    EXCEPTION
      WHEN OTHERS THEN
        l_hinweis := 'Nicht lesbar: ' || einzeilig(SQLERRM);
        UPDATE mdb_abgleich_zeile
           SET was = 'TEXT', befund = 'HINWEIS', hinweis = l_hinweis
         WHERE zeile_id = p_zeile_id;
    END neuer_text;

    -- Eine gesehene Datei, die keine Textdatei ist und die keiner kennt.
    PROCEDURE neue_datei(p_zeile_id NUMBER, p_datei VARCHAR2, p_bytes NUMBER) IS
      l_art     VARCHAR2(30) := mdb_laden.art(p_datei);
      l_hinweis VARCHAR2(4000);
    BEGIN
      l_fassung := NULL;
      IF p_bytes IS NOT NULL THEN
        EXECUTE IMMEDIATE
          'SELECT MIN(fassung_id) FROM ' || n || '_fassung' ||
          ' WHERE speicherart = ''BLOB'' AND UPPER(dateiname) = UPPER(:d) AND bytes = :b'
          INTO l_fassung
          USING p_datei, p_bytes;
      END IF;
      IF l_fassung IS NOT NULL THEN
        EXECUTE IMMEDIATE
          'SELECT f.medium_id, m.kennung, f.bezeichnung FROM ' || n || '_fassung f JOIN ' || n || ' m' ||
          ' ON m.medium_id = f.medium_id WHERE f.fassung_id = :f'
          INTO l_medium, l_kennung, l_bez
          USING l_fassung;
        UPDATE mdb_abgleich_zeile
           SET was = 'MEDIEN', befund = 'EINGELAGERT', medium_id = l_medium, fassung_id = l_fassung,
               kennung = l_kennung, bezeichnung = l_bez, bytes_soll = p_bytes,
               hinweis = 'Liegt eingelagert in der Datenbank vor (Name und Bytes gleich).'
         WHERE zeile_id = p_zeile_id;
      ELSIF l_art = 'DOKUMENT' AND UPPER(p_datei) = UPPER(q.probedatei) THEN
        l_hinweis := 'Probedatei der Quelle ' || q.name || ', kein Medium: An ihr liest die Datenbank ab, ob sie ' ||
                     'den Ordner erreicht.';
        UPDATE mdb_abgleich_zeile
           SET was = 'SONSTIGES', befund = 'HINWEIS', hinweis = l_hinweis
         WHERE zeile_id = p_zeile_id;
      ELSIF l_art <> 'SONSTIGES' THEN
        UPDATE mdb_abgleich_zeile
           SET was = 'MEDIEN', befund = 'NEU', hinweis = NULL
         WHERE zeile_id = p_zeile_id;
      ELSE
        UPDATE mdb_abgleich_zeile
           SET was = 'SONSTIGES', befund = 'HINWEIS',
               hinweis = 'Die Art der Datei ist an der Endung nicht zu erkennen.'
         WHERE zeile_id = p_zeile_id;
      END IF;
    END neue_datei;

  BEGIN
    IF a.art = c_adressen THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_abgleich_falsch,
        'Die Befunde zu Adressen meldet das Studio mit adresse(); danach schliesst beenden() den Lauf.');
    END IF;
    t := tabelle(a.tabelle);
    q := quelle(a.quelle);
    n := LOWER(t.name);

    SELECT COUNT(*)
      INTO l_dateien
      FROM mdb_abgleich_zeile
     WHERE abgleich_id = a.abgleich_id
       AND was = 'DATEI';

    -- 1 Die Textdateien, aus denen Medien dieser Tabelle geladen sind
    OPEN c FOR 'SELECT medium_id, kennung, text_datei, text_sha256 FROM ' || n ||
               ' WHERE text_quelle_id = :q AND text_datei IS NOT NULL ORDER BY kennung'
      USING q.quelle_id;
    LOOP
      FETCH c INTO l_medium, l_kennung, l_datei, l_sha;
      EXIT WHEN c%NOTFOUND;
      verweis('TEXT', l_medium, NULL, l_kennung, NULL, l_datei, NULL, l_sha);
    END LOOP;
    CLOSE c;

    -- 2 Die Verweise (BFILE) dieser Tabelle in diese Quelle
    OPEN c FOR 'SELECT f.medium_id, f.fassung_id, m.kennung, f.bezeichnung, f.datei, f.bytes, f.sha256' ||
               '  FROM ' || n || '_fassung f JOIN ' || n || ' m ON m.medium_id = f.medium_id' ||
               ' WHERE f.speicherart = ''BFILE'' AND f.quelle_id = :q ORDER BY m.kennung, f.position, f.fassung_id'
      USING q.quelle_id;
    LOOP
      FETCH c INTO l_medium, l_fassung, l_kennung, l_bez, l_datei, l_bytes, l_sha;
      EXIT WHEN c%NOTFOUND;
      verweis('MEDIEN', l_medium, l_fassung, l_kennung, l_bez, l_datei, l_bytes, l_sha);
    END LOOP;
    CLOSE c;

    -- 3 Was das Studio gesehen hat und die Tabelle schon kennt, ist damit erledigt
    DELETE FROM mdb_abgleich_zeile g
     WHERE g.abgleich_id = a.abgleich_id
       AND g.befund = 'GESEHEN'
       AND g.was = 'DATEI'
       AND EXISTS (SELECT 1
                     FROM mdb_abgleich_zeile v
                    WHERE v.abgleich_id = g.abgleich_id
                      AND v.befund <> 'GESEHEN'
                      AND UPPER(v.datei) = UPPER(g.datei));

    -- 4 Der Rest: Unterordner, neue Textdateien (zuerst - sie nennen ihre Dateien), neue Mediendateien
    UPDATE mdb_abgleich_zeile
       SET befund = 'HINWEIS',
           hinweis = 'Unterordner - der Abgleich sieht nur die oberste Ebene: Ein Ordner ist eine Quelle.'
     WHERE abgleich_id = a.abgleich_id
       AND befund = 'GESEHEN'
       AND was = 'ORDNER';
    FOR g IN (SELECT zeile_id, datei, bytes_ist
                FROM mdb_abgleich_zeile
               WHERE abgleich_id = a.abgleich_id
                 AND befund = 'GESEHEN'
               ORDER BY CASE WHEN LOWER(datei) LIKE '%.txt' THEN 0 ELSE 1 END, UPPER(datei), zeile_id) LOOP
      -- eine fruehere Runde kann die Zeile schon bestimmt haben (ZU_TEXT)
      SELECT befund INTO l_jetzt FROM mdb_abgleich_zeile WHERE zeile_id = g.zeile_id;
      IF l_jetzt = 'GESEHEN' THEN
        IF LOWER(g.datei) LIKE '%.txt' THEN
          neuer_text(g.zeile_id, g.datei);
        ELSE
          neue_datei(g.zeile_id, g.datei, g.bytes_ist);
        END IF;
      END IF;
    END LOOP;

    schliesse(a.abgleich_id, CASE WHEN a.art = c_ordner THEN l_dateien END, l_verweise);
  END auswerten;

  -- -------------------------------------------------------------- Adressen

  PROCEDURE adresse(p_abgleich_id NUMBER,
                    p_fassung_id  NUMBER,
                    p_befund      VARCHAR2,
                    p_bytes_ist   NUMBER   DEFAULT NULL,
                    p_hinweis     VARCHAR2 DEFAULT NULL) IS
    a         mdb_abgleichlauf%ROWTYPE := lauf(p_abgleich_id);
    t         mdb_mediatabelle%ROWTYPE;
    n         VARCHAR2(30);
    l_befund  VARCHAR2(30) := UPPER(TRIM(p_befund));
    l_medium  NUMBER;
    l_kennung VARCHAR2(240);
    l_bez     VARCHAR2(400);
    l_url     VARCHAR2(2000);
    l_bytes   NUMBER;
  BEGIN
    IF a.art <> c_adressen THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_abgleich_falsch,
        'Adressen meldet das Studio nur einem Abgleich der Art ADRESSEN; dieser ist ' || a.art || '.');
    END IF;
    IF l_befund IS NULL OR l_befund NOT IN ('UNVERAENDERT', 'GEAENDERT', 'FEHLT', 'HINWEIS') THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_angabe_ungueltig,
        'Der Befund zu einer Adresse ist UNVERAENDERT, GEAENDERT, FEHLT oder HINWEIS, nicht ' ||
        NVL(SUBSTR(l_befund, 1, 30), '(leer)') || '.');
    END IF;
    t := tabelle(a.tabelle);
    n := LOWER(t.name);
    BEGIN
      EXECUTE IMMEDIATE
        'SELECT f.medium_id, m.kennung, f.bezeichnung, f.url, f.bytes FROM ' || n || '_fassung f JOIN ' || n || ' m' ||
        ' ON m.medium_id = f.medium_id WHERE f.fassung_id = :f AND f.speicherart = ''URL'''
        INTO l_medium, l_kennung, l_bez, l_url, l_bytes
        USING p_fassung_id;
    EXCEPTION
      WHEN NO_DATA_FOUND THEN
        RAISE_APPLICATION_ERROR(mdb_fehler.c_fassung_unbekannt,
          'In ' || t.name || ' gibt es keine Adresse mit der Nummer ' || NVL(TO_CHAR(p_fassung_id), '(leer)') || '.');
    END;
    INSERT INTO mdb_abgleich_zeile (abgleich_id, adresse, was, befund, medium_id, fassung_id, kennung, bezeichnung,
                                    bytes_soll, bytes_ist, hinweis)
    VALUES (a.abgleich_id, l_url, 'ADRESSE', l_befund, l_medium, p_fassung_id, l_kennung, l_bez, l_bytes, p_bytes_ist,
            SUBSTR(p_hinweis, 1, 4000));
  END adresse;

  PROCEDURE beenden(p_abgleich_id NUMBER) IS
    a mdb_abgleichlauf%ROWTYPE := lauf(p_abgleich_id);
    l_verweise NUMBER;
  BEGIN
    IF a.art <> c_adressen THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_abgleich_falsch,
        'Einen Abgleich der Art ' || a.art || ' schliesst auswerten().');
    END IF;
    SELECT COUNT(*) INTO l_verweise FROM mdb_abgleich_zeile WHERE abgleich_id = a.abgleich_id;
    schliesse(a.abgleich_id, NULL, l_verweise);
  END beenden;

  -- ---------------------------------------------------------------- Folgen

  FUNCTION medium_aus_datei(p_tabelle VARCHAR2, p_quelle VARCHAR2, p_datei VARCHAR2) RETURN NUMBER IS
    t         mdb_mediatabelle%ROWTYPE := tabelle(p_tabelle);
    q         mdb_quelle%ROWTYPE := quelle(p_quelle);
    l_datei   VARCHAR2(1020) := TRIM(p_datei);
    l_titel   VARCHAR2(1020);
    l_art     VARCHAR2(30);
    l_medium  NUMBER;
    l_fassung NUMBER;
  BEGIN
    IF l_datei IS NULL OR LENGTH(l_datei) > 255 THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_angabe_ungueltig,
        'Ein Dateiname hat 1 bis 255 Zeichen: ' || NVL(SUBSTR(l_datei, 1, 80), '(leer)'));
    END IF;
    IF mdb_datei.vorhanden(q.name, l_datei) <> 1 THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_datei_fehlt,
        'Die Datei ' || l_datei || ' gibt es in der Quelle ' || q.name || ' nicht.');
    END IF;
    l_titel := NVL(TRIM(REGEXP_REPLACE(TRANSLATE(stamm(l_datei), '_-', '  '), ' +', ' ')), l_datei);
    l_art := mdb_laden.art(l_datei);

    mdb_medien.werte_verwerfen;
    BEGIN
      l_medium := mdb_medien.anlegen(t.name, q.name || '/' || stamm(l_datei), SUBSTR(l_titel, 1, 400), l_art);
    EXCEPTION
      WHEN OTHERS THEN
        -- bild.jpg und bild.png: das zweite bekommt den ganzen Namen als Kennung
        IF SQLCODE = mdb_fehler.c_kennung_vergeben AND stamm(l_datei) <> l_datei THEN
          mdb_medien.werte_verwerfen;
          l_medium := mdb_medien.anlegen(t.name, q.name || '/' || l_datei, SUBSTR(l_titel, 1, 400), l_art);
        ELSE
          RAISE;
        END IF;
    END;
    l_fassung := mdb_medien.fassung_verweis(t.name, l_medium, 'Original', q.name, l_datei);
    zuordnen(t.name, q.name);
    RETURN l_medium;
  END medium_aus_datei;

  PROCEDURE fassung_auffrischen(p_tabelle VARCHAR2, p_fassung_id NUMBER) IS
    t        mdb_mediatabelle%ROWTYPE := tabelle(p_tabelle);
    n        VARCHAR2(30) := LOWER(t.name);
    l_quelle VARCHAR2(30);
    l_datei  VARCHAR2(1020);
    l_bytes  NUMBER;
    l_sha    VARCHAR2(64);
  BEGIN
    BEGIN
      EXECUTE IMMEDIATE
        'SELECT q.name, f.datei FROM ' || n || '_fassung f JOIN mdb_quelle q ON q.quelle_id = f.quelle_id' ||
        ' WHERE f.fassung_id = :f AND f.speicherart = ''BFILE'''
        INTO l_quelle, l_datei
        USING p_fassung_id;
    EXCEPTION
      WHEN NO_DATA_FOUND THEN
        RAISE_APPLICATION_ERROR(mdb_fehler.c_fassung_unbekannt,
          'In ' || t.name || ' gibt es keinen Verweis mit der Nummer ' || NVL(TO_CHAR(p_fassung_id), '(leer)') || '.');
    END;
    l_bytes := mdb_datei.laenge(l_quelle, l_datei);
    l_sha := mdb_datei.sha256(l_quelle, l_datei);
    EXECUTE IMMEDIATE 'UPDATE ' || n || '_fassung SET bytes = :b, sha256 = :s WHERE fassung_id = :f'
      USING l_bytes, l_sha, p_fassung_id;
    mdb_eigenschaften.inhalt_neu(t.name, p_fassung_id);
  END fassung_auffrischen;

END mdb_abgleich;
/
SHOW ERRORS PACKAGE BODY mediadb.mdb_abgleich
