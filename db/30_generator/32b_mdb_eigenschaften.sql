-- ===========================================================================
-- MEDIADB - Stufe E3 / 32b: Paket MDB_EIGENSCHAFTEN, was ORDX ueber eine
-- Fassung herausfindet
--
-- Jede Fassung traegt die ganze Antwort von ORDX als JSON
-- (docs/KONZEPT.md, "Entscheidungen zu Stufe E", 12 und 13; ausprobiert in E0):
--
--   x_fassung.eigenschaften     CLOB, IS JSON - z. B.
--                               {"status":"OK","art":"VIDEO","format":"MP4",
--                                "breite":1920,"hoehe":1080,"dauer_ms":63034,...}
--   x_fassung.eig_gelesen_am    wann gelesen
--   x_fassung.eig_gelesen_von   ORDX (in der Datenbank) oder STUDIO
--
-- Die Sicht x_fassung_v zeigt die wichtigen Werte als Spalten (eig_status,
-- eig_art, eig_format, eig_kompression, eig_breite, eig_hoehe, eig_dauer_ms,
-- eig_bildrate, eig_seiten, eig_hinweis):
--   SELECT kennung, bezeichnung, eig_breite, eig_hoehe, eig_dauer_ms
--     FROM erklaervideo_fassung_v WHERE eig_hoehe >= 1080;
--
-- Wer liest:
--   BLOB, BFILE   die Datenbank ueber ORDX.ORDX_FORMAT.ANALYSIEREN, sobald eine
--                 Fassung entsteht oder ihr Inhalt wechselt (Lader, MDB_MEDIEN) -
--                 wenn MEDIADB ORDX erreicht
--   URL           das Studio mit derselben Engine; ebenso alles, wenn es ORDX
--                 in dieser Datenbank nicht gibt. Es legt mit ablegen ab.
--   Bestand       nachlesen holt nach, was fehlt oder nicht lesbar war
--                 (status weder OK noch WARNUNG).
--
-- ORDX wird dynamisch gerufen: Das Paket uebersetzt auch ohne ORDX.
-- Kann ORDX eine Datei nicht lesen, steht das als JSON mit status FEHLER und
-- fehlertext an der Fassung. Ein Lesefehler verhindert nie das Speichern:
-- inhalt_neu und ergaenzen werfen nicht.
--
-- Eigenschaften aendern nichts Eingegebenes: nicht Art, Dauer oder Typ des
-- Mediums. Auch geaendert_am der Fassung bleibt, wenn nur Eigenschaften
-- geschrieben werden (Trigger x_fassung_biu).
--
-- Kein COMMIT: der Aufrufer fasst zusammen, was zusammengehoert.
--
-- Fehler: ORA-20910 Mediatabelle unbekannt, ORA-20912 noch ein Entwurf,
-- ORA-20929 Fassung unbekannt, ORA-20934 kein JSON.
-- AUTHID DEFINER.
-- ===========================================================================

PROMPT
PROMPT === 32b MEDIADB: Paket MDB_EIGENSCHAFTEN ===

ALTER SESSION SET CURRENT_SCHEMA = MEDIADB;

CREATE OR REPLACE PACKAGE mdb_eigenschaften AUTHID DEFINER AS

  -- so tief liest ORDX: Format, Masse, Dauer, Ton - ohne Pruefsumme
  c_optionen   CONSTANT VARCHAR2(30) := 'tiefe=struktur';

  -- Ergebnisse von lies
  c_gelesen      CONSTANT VARCHAR2(15) := 'GELESEN';
  c_nicht_lesbar CONSTANT VARCHAR2(15) := 'NICHT_LESBAR';
  c_adresse      CONSTANT VARCHAR2(15) := 'ADRESSE';
  c_ohne_ordx    CONSTANT VARCHAR2(15) := 'OHNE_ORDX';

  c_von_ordx   CONSTANT VARCHAR2(10) := 'ORDX';
  c_von_studio CONSTANT VARCHAR2(10) := 'STUDIO';

  -- Die Version von ORDX in dieser Datenbank; NULL, wenn MEDIADB es nicht erreicht.
  FUNCTION ordx RETURN VARCHAR2;

  -- Liest die Eigenschaften einer Fassung ueber ORDX und legt sie ab.
  --   GELESEN       ORDX hat die Datei erkannt (status OK oder WARNUNG - eine
  --                 Warnung ist etwa eine Endung, die nicht zum Inhalt passt)
  --   NICHT_LESBAR  ORDX kennt das Format nicht oder kam nicht an die Datei;
  --                 der Grund steht als fehlertext an der Fassung
  --   ADRESSE       die Fassung ist eine Adresse - das liest das Studio
  --   OHNE_ORDX     MEDIADB erreicht ORDX nicht - das liest das Studio
  -- Bei ADRESSE und OHNE_ORDX bleibt, was an der Fassung steht.
  FUNCTION lies(p_tabelle VARCHAR2, p_fassung_id NUMBER) RETURN VARCHAR2;

  -- Der Inhalt einer Fassung ist neu (angelegt oder ersetzt): verwirft, was an
  -- ihr stand, und liest neu. Wirft nicht.
  PROCEDURE inhalt_neu(p_tabelle VARCHAR2, p_fassung_id NUMBER);

  -- Liest nur, wenn an der Fassung nichts oder nichts Brauchbares steht. Wirft nicht.
  PROCEDURE ergaenzen(p_tabelle VARCHAR2, p_fassung_id NUMBER);

  -- Legt ab, was das Studio gelesen hat. ORA-20934, wenn p_json kein JSON ist.
  PROCEDURE ablegen(p_tabelle VARCHAR2, p_fassung_id NUMBER, p_json CLOB);

  -- Nimmt einer Fassung ihre Eigenschaften.
  PROCEDURE verwerfen(p_tabelle VARCHAR2, p_fassung_id NUMBER);

  -- Holt fuer eine Mediatabelle nach, was fehlt oder nicht lesbar war; mit
  -- p_alle => 'J' liest es jede Fassung neu.
  --   p_gelesen       so viele hat ORDX erkannt
  --   p_nicht_lesbar  so viele nicht
  --   p_offen         so viele bleiben dem Studio (Adressen; alle ohne ORDX)
  PROCEDURE nachlesen(p_tabelle      IN  VARCHAR2,
                      p_alle         IN  VARCHAR2,
                      p_gelesen      OUT NUMBER,
                      p_nicht_lesbar OUT NUMBER,
                      p_offen        OUT NUMBER);

END mdb_eigenschaften;
/
SHOW ERRORS PACKAGE mediadb.mdb_eigenschaften

CREATE OR REPLACE PACKAGE BODY mdb_eigenschaften AS

  FUNCTION einzeilig(p_text VARCHAR2) RETURN VARCHAR2 IS
  BEGIN
    RETURN SUBSTR(TRIM(REPLACE(REPLACE(p_text, CHR(13), ''), CHR(10), ' ')), 1, 1000);
  END einzeilig;

  -- Der Name der angelegten Mediatabelle, klein. ORA-20910 unbekannt, ORA-20912 Entwurf.
  FUNCTION tabelle(p_name VARCHAR2) RETURN VARCHAR2 IS
    l_name    mdb_mediatabelle.name%TYPE;
    l_zustand mdb_mediatabelle.zustand%TYPE;
  BEGIN
    BEGIN
      SELECT name, zustand
        INTO l_name, l_zustand
        FROM mdb_mediatabelle
       WHERE name = UPPER(TRIM(p_name));
    EXCEPTION
      WHEN NO_DATA_FOUND THEN
        RAISE_APPLICATION_ERROR(mdb_fehler.c_tabelle_unbekannt,
          'Die Mediatabelle ' || NVL(SUBSTR(UPPER(TRIM(p_name)), 1, 60), '(leer)') || ' steht nicht im Katalog.');
    END;
    IF l_zustand <> 'ANGELEGT' THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_zustand_falsch,
        'Die Mediatabelle ' || l_name || ' ist noch ein Entwurf - erst mdb_tabellen.anlegen.');
    END IF;
    RETURN LOWER(l_name);
  END tabelle;

  -- Speicherart und Dateiname einer Fassung. ORA-20929, wenn es sie nicht gibt.
  PROCEDURE lies_fassung(p_t VARCHAR2, p_fassung_id NUMBER, p_art OUT VARCHAR2, p_name OUT VARCHAR2) IS
  BEGIN
    EXECUTE IMMEDIATE 'SELECT speicherart, dateiname FROM ' || p_t || '_fassung WHERE fassung_id = :1'
      INTO p_art, p_name USING p_fassung_id;
  EXCEPTION
    WHEN NO_DATA_FOUND THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_fassung_unbekannt,
        'Die Mediatabelle ' || UPPER(p_t) || ' hat keine Fassung mit der Nummer ' ||
        NVL(TO_CHAR(p_fassung_id), '(leer)') || '.');
  END lies_fassung;

  -- Ein JSON fuer einen Fehler, der nicht von ORDX selbst gemeldet wurde.
  FUNCTION fehler_json(p_text VARCHAR2) RETURN CLOB IS
    l_json VARCHAR2(4000);
  BEGIN
    SELECT JSON_OBJECT('status' VALUE 'FEHLER', 'fehlertext' VALUE SUBSTR(p_text, 1, 1000))
      INTO l_json
      FROM dual;
    RETURN TO_CLOB(l_json);
  END fehler_json;

  -- Der status eines JSON; NULL, wenn es keinen nennt oder kein JSON ist.
  FUNCTION status(p_json CLOB) RETURN VARCHAR2 IS
    l_status VARCHAR2(4000);
  BEGIN
    IF p_json IS NULL THEN
      RETURN NULL;
    END IF;
    SELECT JSON_VALUE(p_json, '$.status')
      INTO l_status
      FROM dual;
    RETURN SUBSTR(l_status, 1, 30);
  EXCEPTION
    WHEN OTHERS THEN
      RETURN NULL;
  END status;

  PROCEDURE schreibe(p_t VARCHAR2, p_fassung_id NUMBER, p_json CLOB, p_von VARCHAR2) IS
  BEGIN
    EXECUTE IMMEDIATE
      'UPDATE ' || p_t || '_fassung SET eigenschaften = :1, eig_gelesen_am = SYSDATE, eig_gelesen_von = :2' ||
      ' WHERE fassung_id = :3'
      USING p_json, p_von, p_fassung_id;
  END schreibe;

  FUNCTION ordx RETURN VARCHAR2 IS
    l_version VARCHAR2(100);
  BEGIN
    EXECUTE IMMEDIATE 'BEGIN :1 := ordx.ordx_info.version; END;' USING OUT l_version;
    RETURN NVL(l_version, '?');
  EXCEPTION
    WHEN OTHERS THEN
      RETURN NULL;
  END ordx;

  -- Wie lies, mit dem schon geprueften Namen der Mediatabelle.
  FUNCTION lies_in(p_t VARCHAR2, p_fassung_id NUMBER) RETURN VARCHAR2 IS
    l_art   VARCHAR2(5);
    l_name  VARCHAR2(1020);
    l_text  VARCHAR2(32767);
    l_json  CLOB;
  BEGIN
    lies_fassung(p_t, p_fassung_id, l_art, l_name);
    l_name := NVL(l_name, 'datei');
    IF l_art = 'URL' THEN
      RETURN c_adresse;
    END IF;
    IF ordx IS NULL THEN
      RETURN c_ohne_ordx;
    END IF;
    BEGIN
      IF l_art = 'BLOB' THEN
        EXECUTE IMMEDIATE
          'DECLARE l_b BLOB; BEGIN SELECT inhalt INTO l_b FROM ' || p_t || '_fassung WHERE fassung_id = :1;' ||
          ' :2 := ordx.ordx_format.analysieren(l_b, :3, :4); END;'
          USING IN p_fassung_id, OUT l_text, IN l_name, IN c_optionen;
      ELSE
        EXECUTE IMMEDIATE
          'DECLARE l_f BFILE; BEGIN SELECT zeiger INTO l_f FROM ' || p_t || '_fassung_v WHERE fassung_id = :1;' ||
          ' :2 := ordx.ordx_format.analysieren(l_f, :3, :4); END;'
          USING IN p_fassung_id, OUT l_text, IN l_name, IN c_optionen;
      END IF;
      l_json := TO_CLOB(l_text);
      IF l_text IS NULL THEN
        l_json := fehler_json('ORDX hat nichts geantwortet.');
      END IF;
    EXCEPTION
      WHEN OTHERS THEN
        l_json := fehler_json(einzeilig(SQLERRM));
    END;
    BEGIN
      schreibe(p_t, p_fassung_id, l_json, c_von_ordx);
    EXCEPTION
      WHEN OTHERS THEN
        -- was ORDX geantwortet hat, nimmt die Spalte nicht (kein JSON): dann steht das an der Fassung
        l_json := fehler_json('Die Antwort von ORDX liess sich nicht ablegen (' || einzeilig(SQLERRM) || '): ' ||
                              SUBSTR(einzeilig(l_text), 1, 200));
        schreibe(p_t, p_fassung_id, l_json, c_von_ordx);
    END;
    RETURN CASE WHEN status(l_json) IN ('OK', 'WARNUNG') THEN c_gelesen ELSE c_nicht_lesbar END;
  END lies_in;

  FUNCTION lies(p_tabelle VARCHAR2, p_fassung_id NUMBER) RETURN VARCHAR2 IS
  BEGIN
    RETURN lies_in(tabelle(p_tabelle), p_fassung_id);
  END lies;

  PROCEDURE verwerfen(p_tabelle VARCHAR2, p_fassung_id NUMBER) IS
    t VARCHAR2(130) := tabelle(p_tabelle);
  BEGIN
    EXECUTE IMMEDIATE
      'UPDATE ' || t || '_fassung SET eigenschaften = NULL, eig_gelesen_am = NULL, eig_gelesen_von = NULL' ||
      ' WHERE fassung_id = :1 AND (eigenschaften IS NOT NULL OR eig_gelesen_am IS NOT NULL)'
      USING p_fassung_id;
  END verwerfen;

  PROCEDURE inhalt_neu(p_tabelle VARCHAR2, p_fassung_id NUMBER) IS
    l_ergebnis VARCHAR2(15);
  BEGIN
    verwerfen(p_tabelle, p_fassung_id);
    l_ergebnis := lies(p_tabelle, p_fassung_id);
  EXCEPTION
    WHEN OTHERS THEN
      NULL;   -- ein Lesefehler verhindert nie das Speichern
  END inhalt_neu;

  PROCEDURE ergaenzen(p_tabelle VARCHAR2, p_fassung_id NUMBER) IS
    t          VARCHAR2(130);
    l_json     CLOB;
    l_ergebnis VARCHAR2(15);
  BEGIN
    t := tabelle(p_tabelle);
    EXECUTE IMMEDIATE 'SELECT eigenschaften FROM ' || t || '_fassung WHERE fassung_id = :1'
      INTO l_json USING p_fassung_id;
    IF NVL(status(l_json), '-') NOT IN ('OK', 'WARNUNG') THEN
      l_ergebnis := lies_in(t, p_fassung_id);
    END IF;
  EXCEPTION
    WHEN OTHERS THEN
      NULL;   -- ein Lesefehler verhindert nie das Speichern
  END ergaenzen;

  PROCEDURE ablegen(p_tabelle VARCHAR2, p_fassung_id NUMBER, p_json CLOB) IS
    t       VARCHAR2(130) := tabelle(p_tabelle);
    l_art   VARCHAR2(5);
    l_name  VARCHAR2(1020);
    l_json  NUMBER;
  BEGIN
    lies_fassung(t, p_fassung_id, l_art, l_name);
    IF p_json IS NULL OR DBMS_LOB.GETLENGTH(p_json) = 0 THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_eigenschaften_falsch,
        'Die Eigenschaften sind leer - zum Entfernen gibt es mdb_eigenschaften.verwerfen.');
    END IF;
    SELECT CASE WHEN p_json IS JSON THEN 1 ELSE 0 END
      INTO l_json
      FROM dual;
    IF l_json = 0 THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_eigenschaften_falsch,
        'Die Eigenschaften sind kein JSON: ' || SUBSTR(einzeilig(DBMS_LOB.SUBSTR(p_json, 200, 1)), 1, 200));
    END IF;
    schreibe(t, p_fassung_id, p_json, c_von_studio);
  END ablegen;

  PROCEDURE nachlesen(p_tabelle      IN  VARCHAR2,
                      p_alle         IN  VARCHAR2,
                      p_gelesen      OUT NUMBER,
                      p_nicht_lesbar OUT NUMBER,
                      p_offen        OUT NUMBER) IS
    t          VARCHAR2(130) := tabelle(p_tabelle);
    l_alle     VARCHAR2(1) := CASE WHEN UPPER(TRIM(p_alle)) = 'J' THEN 'J' ELSE 'N' END;
    l_cursor   SYS_REFCURSOR;
    l_id       NUMBER;
    l_ergebnis VARCHAR2(15);
  BEGIN
    p_gelesen      := 0;
    p_nicht_lesbar := 0;
    p_offen        := 0;
    OPEN l_cursor FOR
      'SELECT fassung_id FROM ' || t || '_fassung' ||
      ' WHERE :1 = ''J'' OR eigenschaften IS NULL' ||
      ' OR NVL(JSON_VALUE(eigenschaften, ''$.status''), ''-'') NOT IN (''OK'', ''WARNUNG'')' ||
      ' ORDER BY fassung_id'
      USING l_alle;
    LOOP
      FETCH l_cursor INTO l_id;
      EXIT WHEN l_cursor%NOTFOUND;
      l_ergebnis := lies_in(t, l_id);
      IF l_ergebnis = c_gelesen THEN
        p_gelesen := p_gelesen + 1;
      ELSIF l_ergebnis = c_nicht_lesbar THEN
        p_nicht_lesbar := p_nicht_lesbar + 1;
      ELSE
        p_offen := p_offen + 1;
      END IF;
    END LOOP;
    CLOSE l_cursor;
  EXCEPTION
    WHEN OTHERS THEN
      IF l_cursor%ISOPEN THEN
        CLOSE l_cursor;
      END IF;
      RAISE;
  END nachlesen;

END mdb_eigenschaften;
/
SHOW ERRORS PACKAGE BODY mediadb.mdb_eigenschaften
