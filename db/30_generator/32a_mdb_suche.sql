-- ===========================================================================
-- MEDIADB - Stufe E1 / 32a: Paket MDB_SUCHE, die Volltextsuche (Oracle Text)
--
-- Jede Mediatabelle bekommt zwei Text-Indizes und einen Trigger
-- (docs/KONZEPT.md, "Entscheidungen zu Stufe E"; ausprobiert in E0):
--
--   x_sx         auf x (kennung)      je Medium ein Suchdokument; die Spalte ist
--                                     nur der Anker - den Inhalt baut die
--                                     Prozedur MDB_SUCHDOK beim Indizieren
--   x_marke_sx   auf x_marke (text)   jede Marke ein kleines Dokument: ein
--                                     Treffer hat seine Sekunde
--   x_sx_bu      BEFORE UPDATE auf x  weist KENNUNG sich selbst zu; nur so merkt
--                                     der Index, dass sich Titel, Schlagworte,
--                                     eigene Spalten oder der Text geaendert haben
--
-- Das Suchdokument eines Mediums (mdb_suche.dokument_von zeigt es):
--
--   <MEDIUM>
--   <KENNUNG>...</KENNUNG> <TITEL>...</TITEL> <SCHLAGWORTE>...</SCHLAGWORTE>
--   <NAME>...</NAME>              je eigene Spalte der Art TEXT oder AUSWAHL
--   <KOPF>...</KOPF>              Werte der uebrigen Kopfzeilen der Textdatei
--   <ABSCHNITT>...</ABSCHNITT>    je Abschnitt der Textdatei; der Name wie
--                                 mdb_suche.bereich ihn bildet
--   </MEDIUM>
--
-- Jeder Teil ist ein Bereich (AUTO_SECTION_GROUP):
--   SELECT kennung FROM erklaervideo WHERE CONTAINS(kennung, 'Thesaurus WITHIN TITEL') > 0;
--   SELECT medium_id, ab_ms FROM erklaervideo_marke WHERE CONTAINS(text, '$suchen') > 0;
--
-- Gemeinsam fuer alle Mediatabellen, von einrichten angelegt, wenn sie fehlen:
--   MDB_DOKUMENT   USER_DATASTORE mit der Prozedur MDB_SUCHDOK
--   MDB_BEREICHE   AUTO_SECTION_GROUP
--   MDB_LEXER      BASIC_LEXER: Gross und klein egal, Umlaut gleich ae, ss gleich
--                  Eszett, alte und neue Rechtschreibung
--   MDB_WORTLISTE  BASIC_WORDLIST: Wortstamm und Aehnlichkeit auf Deutsch
-- Stoppwoerter gibt es nicht (CTXSYS.EMPTY_STOPLIST). Zusammengesetzte Woerter
-- zerlegt Oracle Text hier nicht (E0); dafuer sucht das Studio nach Wortteilen.
--
-- Nachgefuehrt wird beim Commit (SYNC (ON COMMIT)).
--
-- Braucht EXECUTE auf CTXSYS.CTX_DDL direkt an MEDIADB (13_benutzer.sql,
-- nachtrag_0.5.0_system.sql): In einem Paket zaehlt die Rolle CTXAPP nicht.
-- AUTHID DEFINER.
-- ===========================================================================

PROMPT
PROMPT === 32a MEDIADB: Paket MDB_SUCHE ===

ALTER SESSION SET CURRENT_SCHEMA = MEDIADB;

CREATE OR REPLACE PACKAGE mdb_suche AUTHID DEFINER AS

  c_dokument  CONSTANT VARCHAR2(30) := 'MDB_DOKUMENT';
  c_bereiche  CONSTANT VARCHAR2(30) := 'MDB_BEREICHE';
  c_lexer     CONSTANT VARCHAR2(30) := 'MDB_LEXER';
  c_wortliste CONSTANT VARCHAR2(30) := 'MDB_WORTLISTE';

  -- Legt die vier gemeinsamen Einstellungen an, soweit sie fehlen. Wiederholbar.
  PROCEDURE einrichten;

  -- Zahl der gemeinsamen Einstellungen, die es gibt (4 = eingerichtet)
  FUNCTION eingerichtet RETURN NUMBER;

  -- Die drei Anweisungen fuer eine Mediatabelle: Index der Medien, Index der
  -- Marken, Trigger. Der Generator haengt sie an seine eigenen an.
  FUNCTION anweisungen(p_tabelle VARCHAR2) RETURN SYS.ODCIVARCHAR2LIST;

  -- Legt an, was einer angelegten Mediatabelle von den dreien fehlt (Nachtrag,
  -- Reparatur). Wiederholbar. ORA-20910, wenn es die Tabelle nicht gibt.
  PROCEDURE anlegen(p_tabelle VARCHAR2);

  -- Entfernt die beiden Indizes und den Trigger. Wiederholbar.
  PROCEDURE entfernen(p_tabelle VARCHAR2);

  -- Fuehrt nach, was noch aussteht (sonst geschieht das beim Commit).
  PROCEDURE abgleichen(p_tabelle VARCHAR2);

  -- Raeumt die Indizes auf (CTX_DDL.OPTIMIZE_INDEX, FULL).
  PROCEDURE optimieren(p_tabelle VARCHAR2);

  -- Entfernt und legt neu an - mit den Einstellungen, wie sie jetzt sind.
  PROCEDURE neu_aufbauen(p_tabelle VARCHAR2);

  -- Name des Bereichs zu einem Abschnitt der Textdatei oder einer Spalte:
  -- Grossbuchstaben, alles ausser A-Z, 0-9 und _ wird zu _, vor eine Ziffer
  -- am Anfang kommt X_.   GESPROCHENER TEXT -> GESPROCHENER_TEXT
  FUNCTION bereich(p_name VARCHAR2) RETURN VARCHAR2;

  -- Baut das Suchdokument zu einer Zeile irgendeiner Mediatabelle. Ruft Oracle
  -- Text ueber MDB_SUCHDOK; die Tabelle ergibt sich aus der ROWID.
  PROCEDURE dokument(p_rid ROWID, p_text IN OUT NOCOPY CLOB);

  -- Das Suchdokument eines Mediums, wie der Index es sieht. ORA-20924, wenn es
  -- das Medium nicht gibt.
  FUNCTION dokument_von(p_tabelle VARCHAR2, p_medium_id NUMBER) RETURN CLOB;

END mdb_suche;
/
SHOW ERRORS PACKAGE mediadb.mdb_suche

CREATE OR REPLACE PACKAGE BODY mdb_suche AS

  c_nl      CONSTANT VARCHAR2(1)  := CHR(10);
  c_erlaubt CONSTANT VARCHAR2(40) := 'ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789_';
  c_worte   CONSTANT VARCHAR2(200) :=
    'LEXER MDB_LEXER WORDLIST MDB_WORTLISTE STOPLIST CTXSYS.EMPTY_STOPLIST SYNC (ON COMMIT)';

  -- die Mediatabelle der zuletzt gelesenen Zeile (dokument)
  g_objekt  NUMBER;
  g_tabelle VARCHAR2(128);
  g_id      mdb_mediatabelle.tabelle_id%TYPE;

  -- ----------------------------------------------------------------- intern
  FUNCTION einzeilig(p_text VARCHAR2) RETURN VARCHAR2 IS
  BEGIN
    RETURN SUBSTR(REPLACE(REPLACE(p_text, CHR(13)), CHR(10), ' '), 1, 3000);
  END einzeilig;

  -- Der Name einer Mediatabelle aus dem Katalog; ORA-20910, wenn es sie nicht gibt.
  FUNCTION tabelle(p_tabelle VARCHAR2) RETURN VARCHAR2 IS
    l_name mdb_mediatabelle.name%TYPE;
  BEGIN
    SELECT name
      INTO l_name
      FROM mdb_mediatabelle
     WHERE name = UPPER(TRIM(p_tabelle));
    RETURN l_name;
  EXCEPTION
    WHEN NO_DATA_FOUND THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_tabelle_unbekannt,
        'Eine Mediatabelle ' || NVL(UPPER(TRIM(p_tabelle)), '(leer)') || ' gibt es nicht.');
  END tabelle;

  FUNCTION gibt_es(p_art VARCHAR2, p_name VARCHAR2) RETURN BOOLEAN IS
    n PLS_INTEGER;
  BEGIN
    SELECT COUNT(*)
      INTO n
      FROM user_objects
     WHERE object_type = p_art
       AND object_name = p_name;
    RETURN n > 0;
  END gibt_es;

  PROCEDURE fuehre_aus(p_sql VARCHAR2) IS
  BEGIN
    EXECUTE IMMEDIATE p_sql;
  EXCEPTION
    WHEN OTHERS THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_suche_gescheitert,
        'Die Anweisung zur Suche ist gescheitert: ' || SUBSTR(einzeilig(p_sql), 1, 200) || ' ... - ' ||
        einzeilig(SQLERRM));
  END fuehre_aus;

  FUNCTION x(p_text VARCHAR2) RETURN VARCHAR2 IS
  BEGIN
    RETURN REPLACE(REPLACE(REPLACE(p_text, '&', '&' || 'amp;'), '<', '&' || 'lt;'), '>', '&' || 'gt;');
  END x;

  -- ------------------------------------------------------------- oeffentlich
  FUNCTION eingerichtet RETURN NUMBER IS
    l_einstellungen PLS_INTEGER;
    l_gruppen       PLS_INTEGER;
  BEGIN
    SELECT COUNT(*)
      INTO l_einstellungen
      FROM ctx_user_preferences
     WHERE pre_name IN (c_dokument, c_lexer, c_wortliste);
    SELECT COUNT(*)
      INTO l_gruppen
      FROM ctx_user_section_groups
     WHERE sgp_name = c_bereiche;
    RETURN l_einstellungen + l_gruppen;
  END eingerichtet;

  PROCEDURE einrichten IS
    n PLS_INTEGER;
  BEGIN
    SELECT COUNT(*) INTO n FROM ctx_user_preferences WHERE pre_name = c_dokument;
    IF n = 0 THEN
      ctx_ddl.create_preference(c_dokument, 'USER_DATASTORE');
      ctx_ddl.set_attribute(c_dokument, 'PROCEDURE', 'MDB_SUCHDOK');
      ctx_ddl.set_attribute(c_dokument, 'OUTPUT_TYPE', 'CLOB');
    END IF;
    SELECT COUNT(*) INTO n FROM ctx_user_section_groups WHERE sgp_name = c_bereiche;
    IF n = 0 THEN
      ctx_ddl.create_section_group(c_bereiche, 'AUTO_SECTION_GROUP');
    END IF;
    SELECT COUNT(*) INTO n FROM ctx_user_preferences WHERE pre_name = c_lexer;
    IF n = 0 THEN
      ctx_ddl.create_preference(c_lexer, 'BASIC_LEXER');
      ctx_ddl.set_attribute(c_lexer, 'ALTERNATE_SPELLING', 'GERMAN');
      ctx_ddl.set_attribute(c_lexer, 'BASE_LETTER', 'YES');
      ctx_ddl.set_attribute(c_lexer, 'OVERRIDE_BASE_LETTER', 'TRUE');
      ctx_ddl.set_attribute(c_lexer, 'NEW_GERMAN_SPELLING', 'YES');
    END IF;
    SELECT COUNT(*) INTO n FROM ctx_user_preferences WHERE pre_name = c_wortliste;
    IF n = 0 THEN
      ctx_ddl.create_preference(c_wortliste, 'BASIC_WORDLIST');
      ctx_ddl.set_attribute(c_wortliste, 'STEMMER', 'GERMAN');
      ctx_ddl.set_attribute(c_wortliste, 'FUZZY_MATCH', 'GERMAN');
    END IF;
  EXCEPTION
    WHEN OTHERS THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_suche_gescheitert,
        'Die Einstellungen der Suche lassen sich nicht anlegen - ' || einzeilig(SQLERRM));
  END einrichten;

  FUNCTION anweisungen(p_tabelle VARCHAR2) RETURN SYS.ODCIVARCHAR2LIST IS
    n VARCHAR2(30) := LOWER(TRIM(p_tabelle));
  BEGIN
    RETURN SYS.ODCIVARCHAR2LIST(
      'CREATE INDEX ' || n || '_sx ON ' || n || ' (kennung) INDEXTYPE IS CTXSYS.CONTEXT' || c_nl ||
      '  PARAMETERS (''DATASTORE MDB_DOKUMENT FILTER CTXSYS.NULL_FILTER SECTION GROUP MDB_BEREICHE ' ||
      c_worte || ''')',
      'CREATE INDEX ' || n || '_marke_sx ON ' || n || '_marke (text) INDEXTYPE IS CTXSYS.CONTEXT' || c_nl ||
      '  PARAMETERS (''' || c_worte || ''')',
      'CREATE OR REPLACE TRIGGER ' || n || '_sx_bu' || c_nl ||
      '  BEFORE UPDATE ON ' || n || c_nl ||
      '  FOR EACH ROW' || c_nl ||
      'BEGIN' || c_nl ||
      '  :NEW.kennung := :NEW.kennung;' || c_nl ||
      'END ' || n || '_sx_bu;');
  END anweisungen;

  PROCEDURE anlegen(p_tabelle VARCHAR2) IS
    t       VARCHAR2(30) := tabelle(p_tabelle);
    l_liste SYS.ODCIVARCHAR2LIST := anweisungen(t);
  BEGIN
    IF NOT gibt_es('TABLE', t) THEN
      RETURN;   -- ein Entwurf: der Generator legt die Suche mit der Tabelle an
    END IF;
    einrichten;
    IF NOT gibt_es('INDEX', t || '_SX') THEN
      fuehre_aus(l_liste(1));
    END IF;
    IF NOT gibt_es('INDEX', t || '_MARKE_SX') THEN
      fuehre_aus(l_liste(2));
    END IF;
    fuehre_aus(l_liste(3));
  END anlegen;

  PROCEDURE entfernen(p_tabelle VARCHAR2) IS
    t VARCHAR2(30) := tabelle(p_tabelle);
  BEGIN
    IF gibt_es('INDEX', t || '_SX') THEN
      fuehre_aus('DROP INDEX ' || LOWER(t) || '_sx FORCE');
    END IF;
    IF gibt_es('INDEX', t || '_MARKE_SX') THEN
      fuehre_aus('DROP INDEX ' || LOWER(t) || '_marke_sx FORCE');
    END IF;
    IF gibt_es('TRIGGER', t || '_SX_BU') THEN
      fuehre_aus('DROP TRIGGER ' || LOWER(t) || '_sx_bu');
    END IF;
  END entfernen;

  PROCEDURE abgleichen(p_tabelle VARCHAR2) IS
    t VARCHAR2(30) := tabelle(p_tabelle);
  BEGIN
    IF gibt_es('INDEX', t || '_SX') THEN
      ctx_ddl.sync_index(t || '_SX');
    END IF;
    IF gibt_es('INDEX', t || '_MARKE_SX') THEN
      ctx_ddl.sync_index(t || '_MARKE_SX');
    END IF;
  EXCEPTION
    WHEN OTHERS THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_suche_gescheitert,
        'Der Abgleich der Suche zu ' || t || ' ist gescheitert - ' || einzeilig(SQLERRM));
  END abgleichen;

  PROCEDURE optimieren(p_tabelle VARCHAR2) IS
    t VARCHAR2(30) := tabelle(p_tabelle);
  BEGIN
    IF gibt_es('INDEX', t || '_SX') THEN
      ctx_ddl.optimize_index(t || '_SX', 'FULL');
    END IF;
    IF gibt_es('INDEX', t || '_MARKE_SX') THEN
      ctx_ddl.optimize_index(t || '_MARKE_SX', 'FULL');
    END IF;
  EXCEPTION
    WHEN OTHERS THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_suche_gescheitert,
        'Das Optimieren der Suche zu ' || t || ' ist gescheitert - ' || einzeilig(SQLERRM));
  END optimieren;

  PROCEDURE neu_aufbauen(p_tabelle VARCHAR2) IS
  BEGIN
    entfernen(p_tabelle);
    anlegen(p_tabelle);
  END neu_aufbauen;

  FUNCTION bereich(p_name VARCHAR2) RETURN VARCHAR2 IS
    l_name VARCHAR2(400) := UPPER(TRIM(SUBSTR(p_name, 1, 100)));
    l_rest VARCHAR2(400);
  BEGIN
    IF l_name IS NULL THEN
      RETURN NULL;
    END IF;
    l_rest := TRANSLATE(l_name, '#' || c_erlaubt, '#');
    IF l_rest IS NOT NULL THEN
      l_name := TRANSLATE(l_name, l_rest, RPAD('_', LENGTH(l_rest), '_'));
    END IF;
    IF TRANSLATE(SUBSTR(l_name, 1, 1), '#0123456789_', '#') IS NULL THEN
      l_name := 'X_' || l_name;
    END IF;
    RETURN l_name;
  END bereich;

  PROCEDURE dokument(p_rid ROWID, p_text IN OUT NOCOPY CLOB) IS
    l_tabelle  VARCHAR2(128);
    l_id       mdb_mediatabelle.tabelle_id%TYPE;
    l_sql      VARCHAR2(32767);
    l_kennung  VARCHAR2(400);
    l_titel    VARCHAR2(4000);
    l_worte    VARCHAR2(32767);
    l_eigene   CLOB;
    l_datei    CLOB;
    l_zeile    VARCHAR2(32767);
    l_pos      PLS_INTEGER := 1;
    l_ende     PLS_INTEGER;
    l_len      PLS_INTEGER;
    l_stueck   PLS_INTEGER;
    l_offen    VARCHAR2(400);
    l_kopf     VARCHAR2(400);
    l_trenner  PLS_INTEGER;
    l_objekt   NUMBER;

    PROCEDURE dazu(p VARCHAR2) IS
    BEGIN
      IF p IS NOT NULL THEN
        DBMS_LOB.WRITEAPPEND(p_text, LENGTH(p), p);
      END IF;
    END dazu;

    PROCEDURE feld(p_tag VARCHAR2, p_wert VARCHAR2) IS
    BEGIN
      IF p_wert IS NOT NULL THEN
        dazu('<' || p_tag || '>' || x(p_wert) || '</' || p_tag || '>' || c_nl);
      END IF;
    END feld;

    PROCEDURE schliessen IS
    BEGIN
      IF l_offen IS NOT NULL THEN
        dazu('</' || l_offen || '>' || c_nl);
        l_offen := NULL;
      END IF;
    END schliessen;
  BEGIN
    -- Zu welcher Mediatabelle gehoert die Zeile? Beim Aufbau eines Index kommt
    -- dieselbe Tabelle Zeile fuer Zeile, deshalb wird die letzte gemerkt.
    l_objekt := DBMS_ROWID.ROWID_OBJECT(p_rid);
    IF g_objekt = l_objekt THEN
      l_tabelle := g_tabelle;
      l_id := g_id;
    ELSE
      BEGIN
        SELECT o.object_name, t.tabelle_id
          INTO l_tabelle, l_id
          FROM user_objects o
          JOIN mdb_mediatabelle t
            ON t.name = o.object_name
         WHERE o.object_type = 'TABLE'
           AND o.data_object_id = l_objekt;
      EXCEPTION
        WHEN NO_DATA_FOUND THEN
          RETURN;   -- keine Mediatabelle: ein leeres Dokument
      END;
      g_objekt := l_objekt;
      g_tabelle := l_tabelle;
      g_id := l_id;
    END IF;

    -- Eigene Spalten der Art TEXT und AUSWAHL, schon als Bereiche
    l_sql := 'SELECT kennung, titel, schlagworte, text, TO_CLOB('''')';
    FOR s IN (SELECT name
                FROM mdb_spalte
               WHERE tabelle_id = l_id
                 AND zustand = 'ANGELEGT'
                 AND art IN ('TEXT', 'AUSWAHL')
               ORDER BY position, spalte_id) LOOP
      -- als CLOB gerechnet: mit umgeschriebenen Sonderzeichen kann ein Wert laenger werden als 4000 Byte
      l_sql := l_sql || ' || CASE WHEN ' || LOWER(s.name) || ' IS NOT NULL THEN TO_CLOB(''<' || bereich(s.name) ||
               '>'') || REPLACE(REPLACE(REPLACE(TO_CLOB(' || LOWER(s.name) ||
               '), ''&'', ''&'' || ''amp;''), ''<'', ''&'' || ''lt;''), ''>'', ''&'' || ''gt;'') || ''</' ||
               bereich(s.name) || '>'' || CHR(10) END';
    END LOOP;
    l_sql := l_sql || ' FROM ' || LOWER(l_tabelle) || ' WHERE ROWID = :rid';
    BEGIN
      EXECUTE IMMEDIATE l_sql INTO l_kennung, l_titel, l_worte, l_datei, l_eigene USING p_rid;
    EXCEPTION
      WHEN NO_DATA_FOUND THEN
        RETURN;
    END;

    dazu('<MEDIUM>' || c_nl);
    feld('KENNUNG', l_kennung);
    feld('TITEL', l_titel);
    feld('SCHLAGWORTE', l_worte);
    IF l_eigene IS NOT NULL AND DBMS_LOB.GETLENGTH(l_eigene) > 0 THEN
      DBMS_LOB.APPEND(p_text, l_eigene);
    END IF;

    -- Die Textdatei: Kopfzeilen bis zum ersten Abschnitt, dann die Abschnitte
    IF l_datei IS NOT NULL THEN
      l_len := DBMS_LOB.GETLENGTH(l_datei);
      IF l_len > 0 AND DBMS_LOB.SUBSTR(l_datei, 1, 1) = UNISTR('\FEFF') THEN
        l_pos := 2;
      END IF;
      l_kopf := 'KOPF';
      WHILE l_pos <= l_len LOOP
        l_ende := DBMS_LOB.INSTR(l_datei, c_nl, l_pos);
        IF l_ende IS NULL OR l_ende = 0 THEN
          l_ende := l_len + 1;
        END IF;
        l_stueck := LEAST(l_ende - l_pos, 4000);
        IF l_stueck > 0 THEN
          l_zeile := RTRIM(DBMS_LOB.SUBSTR(l_datei, l_stueck, l_pos), CHR(13) || ' ');
        ELSE
          l_zeile := NULL;
        END IF;
        -- eine Zeile ueber 4000 Zeichen geht in Stuecken weiter
        l_pos := CASE WHEN l_ende - l_pos > 4000 THEN l_pos + 4000 ELSE l_ende + 1 END;

        IF l_zeile LIKE '== % ==' THEN
          schliessen;
          l_kopf := NULL;
          l_offen := bereich(SUBSTR(l_zeile, 4, LENGTH(l_zeile) - 6));
          IF l_offen IS NOT NULL THEN
            dazu('<' || l_offen || '>' || c_nl);
          END IF;
        ELSIF l_zeile IS NULL THEN
          NULL;
        ELSIF l_kopf IS NOT NULL THEN
          -- Kopfzeile NAME: Wert - der Wert, ausser was schon in den Spalten steht
          l_trenner := INSTR(l_zeile, ':');
          IF l_trenner > 1
             AND UPPER(TRIM(SUBSTR(l_zeile, 1, l_trenner - 1))) NOT IN ('KENNUNG', 'TITEL', 'SCHLAGWORTE') THEN
            IF l_offen IS NULL THEN
              l_offen := l_kopf;
              dazu('<' || l_offen || '>' || c_nl);
            END IF;
            dazu(x(TRIM(SUBSTR(l_zeile, l_trenner + 1))) || c_nl);
          END IF;
        ELSIF l_offen IS NOT NULL THEN
          dazu(x(l_zeile) || c_nl);
        END IF;
      END LOOP;
      schliessen;
    END IF;
    dazu('</MEDIUM>' || c_nl);
  END dokument;

  FUNCTION dokument_von(p_tabelle VARCHAR2, p_medium_id NUMBER) RETURN CLOB IS
    t      VARCHAR2(30) := tabelle(p_tabelle);
    l_rid  ROWID;
    l_text CLOB;
  BEGIN
    BEGIN
      EXECUTE IMMEDIATE 'SELECT ROWID FROM ' || LOWER(t) || ' WHERE medium_id = :id' INTO l_rid USING p_medium_id;
    EXCEPTION
      WHEN NO_DATA_FOUND THEN
        RAISE_APPLICATION_ERROR(mdb_fehler.c_medium_unbekannt,
          'Die Mediatabelle ' || t || ' hat kein Medium mit der Nummer ' || NVL(TO_CHAR(p_medium_id), '(leer)') || '.');
    END;
    DBMS_LOB.CREATETEMPORARY(l_text, TRUE, DBMS_LOB.SESSION);
    dokument(l_rid, l_text);
    RETURN l_text;
  END dokument_von;

END mdb_suche;
/
SHOW ERRORS PACKAGE BODY mediadb.mdb_suche

-- Die Prozedur, die Oracle Text beim Indizieren ruft (Einstellung MDB_DOKUMENT)
CREATE OR REPLACE PROCEDURE mdb_suchdok(rid IN ROWID, tlob IN OUT NOCOPY CLOB) AUTHID DEFINER IS
BEGIN
  mdb_suche.dokument(rid, tlob);
END mdb_suchdok;
/
SHOW ERRORS PROCEDURE mediadb.mdb_suchdok

-- Stand der Suche je Mediatabelle: eine Zeile je vorhandenem Index
CREATE OR REPLACE VIEW mdb_suche_v AS
SELECT t.name AS tabelle,
       CASE WHEN i.idx_name = t.name || '_SX' THEN 'MEDIEN' ELSE 'MARKEN' END AS teil,
       i.idx_name AS index_name,
       i.idx_status AS zustand,
       (SELECT COUNT(*) FROM ctx_user_pending p WHERE p.pnd_index_name = i.idx_name) AS ausstehend,
       (SELECT COUNT(*) FROM ctx_user_index_errors e WHERE e.err_index_name = i.idx_name) AS fehler,
       (SELECT MAX(SUBSTR(e.err_text, 1, 1000)) KEEP (DENSE_RANK LAST ORDER BY e.err_timestamp)
          FROM ctx_user_index_errors e
         WHERE e.err_index_name = i.idx_name) AS letzter_fehler
  FROM mdb_mediatabelle t
  JOIN ctx_user_indexes i
    ON i.idx_name IN (t.name || '_SX', t.name || '_MARKE_SX')
 WHERE t.zustand = 'ANGELEGT';

COMMENT ON TABLE mdb_suche_v IS 'MediaDB: Stand der Volltextsuche je Mediatabelle (Stufe E1)';
