-- ===========================================================================
-- MEDIADB - Stufe F3 / 86: Paket MDB_DASHBOARD, die Zahlen des Dashboards
--
-- Rechnet ueber alle angelegten Mediatabellen des Katalogs (Entscheidung 19 zu
-- Stufe F); das Studio zeigt nur. Jede Funktion liefert einen Zeiger auf das
-- Ergebnis einer Abfrage (SYS_REFCURSOR). In SQL*Plus:
--
--   VARIABLE c REFCURSOR
--   EXECUTE :c := mdb_dashboard.tabellen
--   PRINT c
--
--   Bestand    tabellen, arten, speicherarten, formate, zuwachs
--   Speicher   platz, tablespaces, quellen, groesste, doppelte
--   Laeufe     laeufe, laufzeilen
--   Zustand    zustand (Zahlen je Bereich), offen (jede Zeile, die fehlt)
--
-- Kein Schnappschuss (Entscheidung 20): Der Zuwachs kommt aus angelegt_am,
-- zeigt also nur, was es heute noch gibt; die Laeufe kommen aus MDB_LADELAUF,
-- MDB_ABGLEICHLAUF und MDB_UMLAGERUNG.
--
-- Die Abfragen ueber die Mediatabellen baut ueber_alle: eine Vorlage, in der
-- {t} fuer den Namen klein und {T} fuer den Namen gross steht, je Mediatabelle
-- einmal, verbunden mit UNION ALL. Die Namen kommen aus dem Katalog, wo eine
-- Pruefbedingung nur A-Z, 0-9 und _ zulaesst.
--
-- Ob der Datenbankdienst den Ordner einer Quelle erreicht, zeigt erst ein Zugriff
-- auf die Platte, und der dauert. quellen, zustand und offen brauchen diesen
-- Befund alle drei. Wer sie hintereinander fragt, wie das Studio, laesst die
-- Quellen vorher einmal pruefen:
--
--   EXECUTE mdb_dashboard.quellen_pruefen
--   ... quellen, zustand, offen ...
--   EXECUTE mdb_dashboard.quellen_vergessen
--
-- Ohne das prueft jede der drei fuer sich.
--
-- Liest nur. Kein COMMIT. Fehler: ORA-20906 (Art eines Laufs).
-- AUTHID DEFINER.
-- ===========================================================================
PROMPT
PROMPT === 86 MEDIADB: Paket MDB_DASHBOARD ===

ALTER SESSION SET CURRENT_SCHEMA = MEDIADB;

CREATE OR REPLACE PACKAGE mdb_dashboard AUTHID DEFINER AS

  -- Arten eines Laufs
  c_laden    CONSTANT VARCHAR2(10) := 'LADEN';
  c_abgleich CONSTANT VARCHAR2(10) := 'ABGLEICH';
  c_umlagern CONSTANT VARCHAR2(10) := 'UMLAGERN';
  c_einzeln  CONSTANT VARCHAR2(10) := 'EINZELN';

  -- -------------------------------------------------------- Quellen pruefen

  -- Prueft jede Quelle einmal und merkt sich die Befunde: nur in dieser Sitzung
  -- und hoechstens 60 Sekunden, damit kein alter Befund stehen bleibt.
  PROCEDURE quellen_pruefen;

  -- Verwirft die gemerkten Befunde.
  PROCEDURE quellen_vergessen;

  -- Der gemerkte Befund einer Quelle, sonst der von mdb_quellen.befund. Hier
  -- oben, weil die Abfragen des Pakets ihn aus SQL aufrufen.
  FUNCTION quelle_befund(p_name VARCHAR2) RETURN VARCHAR2;

  -- ---------------------------------------------------------------- Bestand

  -- Alle Mediatabellen des Katalogs, auch Entwuerfe: name, titel, zustand,
  -- erzeugt_am, medien, mit_text, fassungen, marken, bytes, zuletzt
  FUNCTION tabellen RETURN SYS_REFCURSOR;

  -- Je Mediatabelle und Art des Mediums: tabelle, art, medien, dauer_ms
  FUNCTION arten RETURN SYS_REFCURSOR;

  -- Je Mediatabelle, Art des Mediums und Speicherart: tabelle, art,
  -- speicherart, fassungen, bytes, ohne_groesse
  FUNCTION speicherarten RETURN SYS_REFCURSOR;

  -- Je Mediatabelle und Format laut ORDX: tabelle, art, eig_format, fassungen,
  -- medien, bytes. Art und Format sind leer, wo nichts gelesen ist.
  FUNCTION formate RETURN SYS_REFCURSOR;

  -- Je Mediatabelle und Tag, an dem etwas angelegt wurde: tabelle, tag, medien,
  -- fassungen, bytes. Nur, was es heute noch gibt.
  FUNCTION zuwachs RETURN SYS_REFCURSOR;

  -- --------------------------------------------------------------- Speicher

  -- Belegter Platz des Schemas: tabelle, teil, segmente, bytes. Teile: INHALT
  -- (eingelagerte Fassungen), TEXT (Beschreibungen), SUCHE (Text-Indizes),
  -- ZEILEN (Zeilen, Indizes, Eigenschaften); ohne Mediatabelle KATALOG
  -- (Katalog und Protokolle) und UEBRIGE.
  FUNCTION platz RETURN SYS_REFCURSOR;

  -- Belegter Platz je Tablespace: name, bytes, kontingent (-1 = unbegrenzt)
  FUNCTION tablespaces RETURN SYS_REFCURSOR;

  -- Die Quellen: name, titel, art, pfad, befund (wie mdb_quellen.befund),
  -- tabellen, verweise, dateien, bytes, texte. dateien und bytes zaehlen eine
  -- Datei einmal, auch wenn mehrere Fassungen auf sie verweisen.
  FUNCTION quellen RETURN SYS_REFCURSOR;

  -- Der letzte Abgleich je Mediatabelle und Quelle (MDB_V_ABGLEICHSTAND)
  FUNCTION abgleiche RETURN SYS_REFCURSOR;

  -- Die groessten Fassungen: tabelle, medium_id, kennung, titel, art,
  -- bezeichnung, speicherart, ort, bytes
  FUNCTION groesste(p_hoechstens NUMBER DEFAULT 10) RETURN SYS_REFCURSOR;

  -- Inhalte, die mehrfach daliegen (gleiche SHA-256 an verschiedenen Stellen):
  -- Spalten wie groesste, dazu sha256 und stelle. Zwei Verweise auf dieselbe
  -- Datei sind eine Stelle; Adressen zaehlen nicht.
  FUNCTION doppelte(p_hoechstens NUMBER DEFAULT 500) RETURN SYS_REFCURSOR;

  -- ----------------------------------------------------------------- Laeufe

  -- Die juengsten Laeufe aller Protokolle: was, lauf_id, tabelle, gegenstand,
  -- beginn, dauer_ms, zustand, gesamt, neu, geaendert, unveraendert, fehler,
  -- hinweise, benutzer, alle (so viele gibt es im Ganzen)
  --   LADEN     neu = geladen, geaendert = aktualisiert
  --   ABGLEICH  gegenstand = Quelle (leer: Adressen), fehler = fehlt
  --   UMLAGERN  gegenstand = BLOB oder BFILE (wohin), neu = umgelagert
  --   EINZELN   eine einzeln umgelagerte Fassung, lauf_id = umlagerung_id
  FUNCTION laeufe(p_hoechstens NUMBER DEFAULT 200) RETURN SYS_REFCURSOR;

  -- Was ein Lauf getan hat, was scheiterte zuerst: datei, kennung, medium_id,
  -- ergebnis, hinweis, bytes, dauer_ms, alle. Die Befunde eines Abgleichs gibt
  -- es nur zum letzten Lauf je Quelle. ORA-20906 bei einer unbekannten Art.
  FUNCTION laufzeilen(p_was VARCHAR2, p_lauf_id NUMBER, p_hoechstens NUMBER DEFAULT 200) RETURN SYS_REFCURSOR;

  -- ---------------------------------------------------------------- Zustand

  -- Je Bereich und Mediatabelle: bereich, tabelle, gesamt, gut, zuletzt.
  --   EIGENSCHAFTEN  Fassungen, die ORDX gelesen hat
  --   PRUEFSUMMEN    Fassungen mit SHA-256 (ohne Adressen)
  --   SUCHE          Text-Indizes: bereit, nichts ausstehend, kein Fehler
  --   ABGLEICH       Quellen, deren letzter Abgleich nichts offen liess
  --   ADRESSEN       Adressen, die beim letzten Pruefen in Ordnung waren
  --   QUELLEN        Quellen, die der Datenbankdienst erreicht (ohne Mediatabelle)
  --   SCHEMA         gueltige Objekte (ohne Mediatabelle)
  FUNCTION zustand RETURN SYS_REFCURSOR;

  -- Was in zustand an gut fehlt, je Zeile eines: bereich, tabelle, medium_id,
  -- kennung, was, grund, neu, geaendert, fehlt, hinweis, alle
  FUNCTION offen(p_hoechstens NUMBER DEFAULT 200) RETURN SYS_REFCURSOR;

END mdb_dashboard;
/
SHOW ERRORS PACKAGE mediadb.mdb_dashboard

CREATE OR REPLACE PACKAGE BODY mdb_dashboard AS

  -- Befunde der Quellen, die quellen_pruefen sich gemerkt hat, nach ihrem Namen
  TYPE t_befunde IS TABLE OF VARCHAR2(16000) INDEX BY VARCHAR2(128);
  c_merken  CONSTANT NUMBER := 60;   -- Sekunden
  g_befunde t_befunde;
  g_bis     DATE;                    -- so lange gelten sie; leer: keine gemerkt

  -- ------------------------------------------------------------------ Helfer

  -- Setzt eine Vorlage fuer jede angelegte Mediatabelle ein und verbindet die
  -- Teile mit UNION ALL. Gibt es keine, ist das Ergebnis eine Abfrage ohne
  -- Zeilen mit denselben Spalten: p_spalten nennt sie, durch Komma getrennt, mit
  -- ihrem Typ dahinter (:T Text, :N Zahl, :D Datum). Ohne Typ waere eine leere
  -- Spalte ein Text und passte in einem UNION ALL nicht zu einer Zahl.
  FUNCTION ueber_alle(p_vorlage VARCHAR2, p_spalten VARCHAR2) RETURN CLOB IS
    l_sql  CLOB;
    l_teil VARCHAR2(32767);
  BEGIN
    FOR t IN (SELECT name
                FROM mdb_mediatabelle
               WHERE zustand = 'ANGELEGT'
               ORDER BY name) LOOP
      l_teil := REPLACE(REPLACE(p_vorlage, '{T}', t.name), '{t}', LOWER(t.name));
      IF l_sql IS NULL THEN
        l_sql := TO_CLOB(l_teil);
      ELSE
        l_sql := l_sql || ' UNION ALL ' || l_teil;
      END IF;
    END LOOP;
    IF l_sql IS NULL THEN
      l_teil := REGEXP_REPLACE(p_spalten, '([a-z0-9_]+):T', 'CAST(NULL AS VARCHAR2(4000)) AS \1');
      l_teil := REGEXP_REPLACE(l_teil, '([a-z0-9_]+):N', 'CAST(NULL AS NUMBER) AS \1');
      l_teil := REGEXP_REPLACE(l_teil, '([a-z0-9_]+):D', 'CAST(NULL AS DATE) AS \1');
      l_sql  := TO_CLOB('SELECT ' || l_teil || ' FROM dual WHERE 1 = 0');
    END IF;
    RETURN l_sql;
  END ueber_alle;

  -- Eine Zahl von 1 bis 5000 fuer die Zahl der Zeilen.
  FUNCTION grenze(p_hoechstens NUMBER) RETURN NUMBER IS
  BEGIN
    RETURN LEAST(GREATEST(NVL(TRUNC(p_hoechstens), 200), 1), 5000);
  END grenze;

  -- -------------------------------------------------------- Quellen pruefen

  PROCEDURE quellen_vergessen IS
  BEGIN
    g_bis := NULL;
    g_befunde.DELETE;
  END quellen_vergessen;

  PROCEDURE quellen_pruefen IS
  BEGIN
    quellen_vergessen;
    FOR q IN (SELECT name FROM mdb_quelle ORDER BY quelle_id) LOOP
      g_befunde(q.name) := mdb_quellen.befund(q.name);
    END LOOP;
    g_bis := SYSDATE + c_merken / 86400;
  END quellen_pruefen;

  FUNCTION quelle_befund(p_name VARCHAR2) RETURN VARCHAR2 IS
  BEGIN
    IF g_bis IS NOT NULL AND SYSDATE <= g_bis AND g_befunde.EXISTS(p_name) THEN
      RETURN g_befunde(p_name);
    END IF;
    RETURN mdb_quellen.befund(p_name);
  END quelle_befund;

  -- ---------------------------------------------------------------- Bestand

  FUNCTION tabellen RETURN SYS_REFCURSOR IS
    c     SYS_REFCURSOR;
    l_sql CLOB;
  BEGIN
    l_sql := ueber_alle(
      q'[SELECT CAST('{T}' AS VARCHAR2(20)) AS tabelle, m.medien, m.mit_text, f.fassungen, k.marken, f.bytes, m.zuletzt
           FROM (SELECT COUNT(*) AS medien, COUNT(text_datei) AS mit_text, MAX(angelegt_am) AS zuletzt FROM {t}) m
          CROSS JOIN (SELECT COUNT(*) AS fassungen, SUM(bytes) AS bytes FROM {t}_fassung) f
          CROSS JOIN (SELECT COUNT(*) AS marken FROM {t}_marke) k]',
      'tabelle:T, medien:N, mit_text:N, fassungen:N, marken:N, bytes:N, zuletzt:D');
    l_sql :=
      q'[SELECT t.name, t.titel, t.zustand, t.erzeugt_am, NVL(x.medien, 0) AS medien, NVL(x.mit_text, 0) AS mit_text,
                NVL(x.fassungen, 0) AS fassungen, NVL(x.marken, 0) AS marken, NVL(x.bytes, 0) AS bytes, x.zuletzt
           FROM mdb_mediatabelle t
           LEFT JOIN (]' || l_sql || q'[) x
             ON x.tabelle = t.name
          ORDER BY t.name]';
    OPEN c FOR l_sql;
    RETURN c;
  END tabellen;

  FUNCTION arten RETURN SYS_REFCURSOR IS
    c     SYS_REFCURSOR;
    l_sql CLOB;
  BEGIN
    l_sql := ueber_alle(
      q'[SELECT CAST('{T}' AS VARCHAR2(20)) AS tabelle, art, COUNT(*) AS medien, NVL(SUM(dauer_ms), 0) AS dauer_ms
           FROM {t}
          GROUP BY art]',
      'tabelle:T, art:T, medien:N, dauer_ms:N');
    l_sql := 'SELECT tabelle, art, medien, dauer_ms FROM (' || l_sql || ') ORDER BY tabelle, art';
    OPEN c FOR l_sql;
    RETURN c;
  END arten;

  FUNCTION speicherarten RETURN SYS_REFCURSOR IS
    c     SYS_REFCURSOR;
    l_sql CLOB;
  BEGIN
    l_sql := ueber_alle(
      q'[SELECT CAST('{T}' AS VARCHAR2(20)) AS tabelle, m.art, f.speicherart, COUNT(*) AS fassungen,
                NVL(SUM(f.bytes), 0) AS bytes, COUNT(*) - COUNT(f.bytes) AS ohne_groesse
           FROM {t}_fassung f
           JOIN {t} m
             ON m.medium_id = f.medium_id
          GROUP BY m.art, f.speicherart]',
      'tabelle:T, art:T, speicherart:T, fassungen:N, bytes:N, ohne_groesse:N');
    l_sql := 'SELECT tabelle, art, speicherart, fassungen, bytes, ohne_groesse FROM (' || l_sql ||
             ') ORDER BY tabelle, art, speicherart';
    OPEN c FOR l_sql;
    RETURN c;
  END speicherarten;

  FUNCTION formate RETURN SYS_REFCURSOR IS
    c     SYS_REFCURSOR;
    l_sql CLOB;
  BEGIN
    l_sql := ueber_alle(
      q'[SELECT CAST('{T}' AS VARCHAR2(20)) AS tabelle, medium_id, bytes,
                CASE WHEN JSON_VALUE(eigenschaften, '$.status') IN ('OK', 'WARNUNG')
                     THEN JSON_VALUE(eigenschaften, '$.art') END AS art,
                CASE WHEN JSON_VALUE(eigenschaften, '$.status') IN ('OK', 'WARNUNG')
                     THEN JSON_VALUE(eigenschaften, '$.format') END AS eig_format
           FROM {t}_fassung]',
      'tabelle:T, medium_id:N, bytes:N, art:T, eig_format:T');
    l_sql := 'SELECT tabelle, art, eig_format, COUNT(*) AS fassungen, COUNT(DISTINCT medium_id) AS medien,' ||
             ' NVL(SUM(bytes), 0) AS bytes FROM (' || l_sql || ') GROUP BY tabelle, art, eig_format' ||
             ' ORDER BY COUNT(*) DESC, tabelle, art, eig_format';
    OPEN c FOR l_sql;
    RETURN c;
  END formate;

  FUNCTION zuwachs RETURN SYS_REFCURSOR IS
    c     SYS_REFCURSOR;
    l_sql CLOB;
  BEGIN
    l_sql := ueber_alle(
      q'[SELECT CAST('{T}' AS VARCHAR2(20)) AS tabelle, TRUNC(angelegt_am) AS tag, 1 AS medien, 0 AS fassungen,
                0 AS bytes
           FROM {t}
          UNION ALL
         SELECT CAST('{T}' AS VARCHAR2(20)), TRUNC(angelegt_am), 0, 1, NVL(bytes, 0)
           FROM {t}_fassung]',
      'tabelle:T, tag:D, medien:N, fassungen:N, bytes:N');
    l_sql := 'SELECT tabelle, tag, SUM(medien) AS medien, SUM(fassungen) AS fassungen, SUM(bytes) AS bytes FROM (' ||
             l_sql || ') GROUP BY tabelle, tag ORDER BY tag, tabelle';
    OPEN c FOR l_sql;
    RETURN c;
  END zuwachs;

  -- --------------------------------------------------------------- Speicher

  FUNCTION platz RETURN SYS_REFCURSOR IS
    c SYS_REFCURSOR;
  BEGIN
    OPEN c FOR
      WITH stuecke AS (
        SELECT segment_name, segment_type, SUM(bytes) AS bytes
          FROM user_segments
         GROUP BY segment_name, segment_type
      ), lobs AS (
        SELECT segment_name AS name, table_name, column_name FROM user_lobs
         UNION ALL
        SELECT index_name, table_name, column_name FROM user_lobs
      ), herkunft AS (
        -- zu welcher Tabelle ein Segment gehoert, bei einem LOB auch zu welcher Spalte
        SELECT CASE WHEN s.segment_type LIKE 'LOB%' THEN l.table_name
                    WHEN s.segment_type LIKE 'INDEX%' THEN i.table_name
                    ELSE s.segment_name END AS objekt,
               l.column_name AS spalte,
               s.bytes
          FROM stuecke s
          LEFT JOIN lobs l
            ON l.name = s.segment_name
          LEFT JOIN user_indexes i
            ON i.index_name = s.segment_name
      ), geordnet AS (
        -- Oracle Text legt seine Tabellen als DR$<Index>$I, $K, $N ... an
        SELECT h.objekt, h.spalte, h.bytes,
               CASE WHEN h.objekt LIKE 'DR$%' AND INSTR(h.objekt, '$', 4) > 4
                    THEN SUBSTR(h.objekt, 4, INSTR(h.objekt, '$', 4) - 4) END AS textindex
          FROM herkunft h
      ), verteilt AS (
        SELECT t.name AS tabelle,
               CASE WHEN t.name IS NULL AND g.objekt LIKE 'MDB\_%' ESCAPE '\' THEN 'KATALOG'
                    WHEN t.name IS NULL THEN 'UEBRIGE'
                    WHEN g.textindex IS NOT NULL THEN 'SUCHE'
                    WHEN g.spalte = 'INHALT' THEN 'INHALT'
                    WHEN g.spalte = 'TEXT' THEN 'TEXT'
                    ELSE 'ZEILEN' END AS teil,
               g.bytes
          FROM geordnet g
          LEFT JOIN mdb_mediatabelle t
            ON t.zustand = 'ANGELEGT'
           AND (g.objekt IN (t.name, t.name || '_FASSUNG', t.name || '_MARKE')
             OR g.textindex IN (t.name || '_SX', t.name || '_MARKE_SX'))
      )
      SELECT tabelle, teil, COUNT(*) AS segmente, SUM(bytes) AS bytes
        FROM verteilt
       GROUP BY tabelle, teil
       ORDER BY tabelle, teil;
    RETURN c;
  END platz;

  FUNCTION tablespaces RETURN SYS_REFCURSOR IS
    c SYS_REFCURSOR;
  BEGIN
    OPEN c FOR
      SELECT s.tablespace_name AS name, s.bytes, q.max_bytes AS kontingent
        FROM (SELECT tablespace_name, SUM(bytes) AS bytes
                FROM user_segments
               GROUP BY tablespace_name) s
        LEFT JOIN user_ts_quotas q
          ON q.tablespace_name = s.tablespace_name
       ORDER BY s.bytes DESC, s.tablespace_name;
    RETURN c;
  END tablespaces;

  FUNCTION quellen RETURN SYS_REFCURSOR IS
    c          SYS_REFCURSOR;
    l_verweise CLOB;
    l_texte    CLOB;
    l_sql      CLOB;
  BEGIN
    l_verweise := ueber_alle(
      q'[SELECT quelle_id, datei, bytes
           FROM {t}_fassung
          WHERE speicherart = 'BFILE']',
      'quelle_id:N, datei:T, bytes:N');
    l_texte := ueber_alle(
      q'[SELECT text_quelle_id AS quelle_id, text_datei AS datei
           FROM {t}
          WHERE text_quelle_id IS NOT NULL]',
      'quelle_id:N, datei:T');
    l_sql :=
      q'[SELECT q.name, q.titel, q.art, d.directory_path AS pfad, mdb_dashboard.quelle_befund(q.name) AS befund,
                (SELECT COUNT(*) FROM mdb_tabelle_quelle z WHERE z.quelle_id = q.quelle_id) AS tabellen,
                NVL(v.verweise, 0) AS verweise, NVL(v.dateien, 0) AS dateien, NVL(v.bytes, 0) AS bytes,
                NVL(x.texte, 0) AS texte
           FROM mdb_quelle q
           LEFT JOIN all_directories d
             ON d.directory_name = q.verzeichnis
           LEFT JOIN (SELECT quelle_id, SUM(verweise) AS verweise, COUNT(*) AS dateien, SUM(bytes) AS bytes
                        FROM (SELECT quelle_id, UPPER(datei) AS name, COUNT(*) AS verweise, MAX(bytes) AS bytes
                                FROM (]' || l_verweise || q'[)
                               GROUP BY quelle_id, UPPER(datei))
                       GROUP BY quelle_id) v
             ON v.quelle_id = q.quelle_id
           LEFT JOIN (SELECT quelle_id, COUNT(*) AS texte
                        FROM (]' || l_texte || q'[)
                       GROUP BY quelle_id) x
             ON x.quelle_id = q.quelle_id
          ORDER BY q.quelle_id]';
    OPEN c FOR l_sql;
    RETURN c;
  END quellen;

  FUNCTION abgleiche RETURN SYS_REFCURSOR IS
    c SYS_REFCURSOR;
  BEGIN
    OPEN c FOR
      SELECT tabelle, quelle, abgleich_id, art, gruendlich, ende, dateien, verweise, unveraendert, neu, geaendert,
             fehlt, hinweise, ordner_bytes
        FROM mdb_v_abgleichstand
       ORDER BY tabelle, quelle;
    RETURN c;
  END abgleiche;

  FUNCTION groesste(p_hoechstens NUMBER DEFAULT 10) RETURN SYS_REFCURSOR IS
    c     SYS_REFCURSOR;
    l_n   NUMBER := grenze(p_hoechstens);
    l_sql CLOB;
  BEGIN
    l_sql := ueber_alle(
      q'[SELECT CAST('{T}' AS VARCHAR2(20)) AS tabelle, f.fassung_id, m.medium_id, m.kennung, m.titel, m.art,
                f.bezeichnung, f.speicherart,
                CASE f.speicherart WHEN 'BFILE' THEN q.name || '/' || f.datei ELSE f.dateiname END AS ort, f.bytes
           FROM {t}_fassung f
           JOIN {t} m
             ON m.medium_id = f.medium_id
           LEFT JOIN mdb_quelle q
             ON q.quelle_id = f.quelle_id
          WHERE f.bytes > 0]',
      'tabelle:T, fassung_id:N, medium_id:N, kennung:T, titel:T, art:T, bezeichnung:T, speicherart:T, ort:T, bytes:N');
    l_sql := 'SELECT tabelle, medium_id, kennung, titel, art, bezeichnung, speicherart, ort, bytes FROM (' ||
             'SELECT * FROM (' || l_sql || ') ORDER BY bytes DESC, tabelle, fassung_id) WHERE ROWNUM <= :n';
    OPEN c FOR l_sql USING l_n;
    RETURN c;
  END groesste;

  FUNCTION doppelte(p_hoechstens NUMBER DEFAULT 500) RETURN SYS_REFCURSOR IS
    c     SYS_REFCURSOR;
    l_n   NUMBER := grenze(p_hoechstens);
    l_sql CLOB;
  BEGIN
    l_sql := ueber_alle(
      q'[SELECT CAST('{T}' AS VARCHAR2(20)) AS tabelle, f.fassung_id, m.medium_id, m.kennung, m.titel, m.art,
                f.bezeichnung, f.speicherart,
                CASE f.speicherart WHEN 'BFILE' THEN q.name || '/' || f.datei ELSE f.dateiname END AS ort, f.bytes,
                f.sha256,
                CASE f.speicherart WHEN 'BFILE' THEN q.name || '/' || UPPER(f.datei)
                                   ELSE '{T}#' || f.fassung_id END AS stelle
           FROM {t}_fassung f
           JOIN {t} m
             ON m.medium_id = f.medium_id
           LEFT JOIN mdb_quelle q
             ON q.quelle_id = f.quelle_id
          WHERE f.speicherart IN ('BLOB', 'BFILE')
            AND f.sha256 IS NOT NULL
            AND f.bytes > 0]',
      'tabelle:T, fassung_id:N, medium_id:N, kennung:T, titel:T, art:T, bezeichnung:T, speicherart:T, ort:T, bytes:N, sha256:T, stelle:T');
    l_sql := 'SELECT tabelle, medium_id, kennung, titel, art, bezeichnung, speicherart, ort, bytes, sha256, stelle' ||
             ' FROM (SELECT * FROM (SELECT x.*, COUNT(DISTINCT x.stelle) OVER (PARTITION BY x.sha256) AS stellen' ||
             ' FROM (' || l_sql || ') x) WHERE stellen > 1' ||
             ' ORDER BY bytes DESC, sha256, tabelle, fassung_id) WHERE ROWNUM <= :n';
    OPEN c FOR l_sql USING l_n;
    RETURN c;
  END doppelte;

  -- ----------------------------------------------------------------- Laeufe

  FUNCTION laeufe(p_hoechstens NUMBER DEFAULT 200) RETURN SYS_REFCURSOR IS
    c   SYS_REFCURSOR;
    l_n NUMBER := grenze(p_hoechstens);
  BEGIN
    OPEN c FOR
      WITH alles AS (
        SELECT 'LADEN' AS was, l.lauf_id, l.tabelle, l.bemerkung AS gegenstand, l.beginn,
               ROUND((EXTRACT(DAY    FROM (l.ende - l.beginn)) * 86400
                    + EXTRACT(HOUR   FROM (l.ende - l.beginn)) * 3600
                    + EXTRACT(MINUTE FROM (l.ende - l.beginn)) * 60
                    + EXTRACT(SECOND FROM (l.ende - l.beginn))) * 1000) AS dauer_ms,
               l.zustand,
               NVL(l.geladen, 0) + NVL(l.aktualisiert, 0) + NVL(l.unveraendert, 0) + NVL(l.fehler, 0) AS gesamt,
               NVL(l.geladen, 0) AS neu, NVL(l.aktualisiert, 0) AS geaendert, NVL(l.unveraendert, 0) AS unveraendert,
               NVL(l.fehler, 0) AS fehler, 0 AS hinweise, l.benutzer
          FROM mdb_ladelauf l
         UNION ALL
        SELECT 'ABGLEICH', a.abgleich_id, a.tabelle, a.quelle, a.beginn, a.dauer_ms, a.zustand,
               NVL(a.unveraendert, 0) + NVL(a.neu, 0) + NVL(a.geaendert, 0) + NVL(a.fehlt, 0) + NVL(a.hinweise, 0),
               NVL(a.neu, 0), NVL(a.geaendert, 0), NVL(a.unveraendert, 0), NVL(a.fehlt, 0), NVL(a.hinweise, 0),
               a.benutzer
          FROM mdb_v_abgleich a
         UNION ALL
        SELECT 'UMLAGERN', u.lauf_id, u.tabelle, MIN(u.nach), MIN(u.zeitpunkt), SUM(u.dauer_ms), 'FERTIG', COUNT(*),
               COUNT(CASE WHEN u.ergebnis = 'OK' THEN 1 END), 0, 0, COUNT(CASE WHEN u.ergebnis <> 'OK' THEN 1 END), 0,
               MIN(u.benutzer)
          FROM mdb_umlagerung u
         WHERE u.lauf_id IS NOT NULL
         GROUP BY u.lauf_id, u.tabelle
         UNION ALL
        SELECT 'EINZELN', u.umlagerung_id, u.tabelle, u.nach, u.zeitpunkt, u.dauer_ms, 'FERTIG', 1,
               CASE WHEN u.ergebnis = 'OK' THEN 1 ELSE 0 END, 0, 0, CASE WHEN u.ergebnis <> 'OK' THEN 1 ELSE 0 END, 0,
               u.benutzer
          FROM mdb_umlagerung u
         WHERE u.lauf_id IS NULL
      )
      SELECT was, lauf_id, tabelle, gegenstand, beginn, dauer_ms, zustand, gesamt, neu, geaendert, unveraendert,
             fehler, hinweise, benutzer, alle
        FROM (SELECT x.*, COUNT(*) OVER () AS alle
                FROM alles x
               ORDER BY x.beginn DESC, x.was, x.lauf_id DESC)
       WHERE ROWNUM <= l_n;
    RETURN c;
  END laeufe;

  FUNCTION laufzeilen(p_was VARCHAR2, p_lauf_id NUMBER, p_hoechstens NUMBER DEFAULT 200) RETURN SYS_REFCURSOR IS
    c        SYS_REFCURSOR;
    l_n      NUMBER := grenze(p_hoechstens);
    l_was    VARCHAR2(30) := UPPER(TRIM(p_was));
    l_name   VARCHAR2(30);
    l_medium VARCHAR2(200);
  BEGIN
    IF l_was = c_laden THEN
      -- das Ladeprotokoll nennt nur die Kennung; die Nummer des Mediums steht in
      -- der Mediatabelle, wenn es sie noch gibt
      SELECT MAX(t.name)
        INTO l_name
        FROM mdb_ladelauf l
        JOIN mdb_mediatabelle t
          ON t.name = l.tabelle
         AND t.zustand = 'ANGELEGT'
       WHERE l.lauf_id = p_lauf_id;
      l_medium := CASE WHEN l_name IS NULL THEN 'TO_NUMBER(NULL)'
                       ELSE '(SELECT m.medium_id FROM ' || LOWER(l_name) || ' m WHERE m.kennung = z.kennung)' END;
      OPEN c FOR
        'SELECT datei, kennung, medium_id, ergebnis, hinweis, bytes, dauer_ms, alle FROM (' ||
        'SELECT z.quelle || ''/'' || z.datei AS datei, z.kennung, ' || l_medium || ' AS medium_id, z.ergebnis,' ||
        ' NVL(z.meldung, z.hinweis) AS hinweis, TO_NUMBER(NULL) AS bytes, z.dauer_ms, COUNT(*) OVER () AS alle' ||
        ' FROM mdb_ladezeile z WHERE z.lauf_id = :l' ||
        ' ORDER BY CASE WHEN z.ergebnis = ''FEHLER'' THEN 0 ELSE 1 END, z.dauer_ms DESC NULLS LAST, z.zeile_id)' ||
        ' WHERE ROWNUM <= :n'
        USING p_lauf_id, l_n;
    ELSIF l_was = c_abgleich THEN
      OPEN c FOR
        SELECT datei, kennung, medium_id, ergebnis, hinweis, bytes, dauer_ms, alle
          FROM (SELECT NVL(z.datei, z.adresse) AS datei, z.kennung, z.medium_id, z.befund AS ergebnis, z.hinweis,
                       z.bytes_ist AS bytes, TO_NUMBER(NULL) AS dauer_ms, COUNT(*) OVER () AS alle
                  FROM mdb_abgleich_zeile z
                 WHERE z.abgleich_id = p_lauf_id
                 ORDER BY CASE z.befund WHEN 'FEHLT' THEN 1 WHEN 'GEAENDERT' THEN 2 WHEN 'NEU' THEN 3
                                        WHEN 'ZU_TEXT' THEN 4 WHEN 'HINWEIS' THEN 5 WHEN 'EINGELAGERT' THEN 6
                                        ELSE 7 END, UPPER(NVL(z.datei, z.adresse)), z.zeile_id)
         WHERE ROWNUM <= l_n;
    ELSIF l_was IN (c_umlagern, c_einzeln) THEN
      OPEN c FOR
        SELECT datei, kennung, medium_id, ergebnis, hinweis, bytes, dauer_ms, alle
          FROM (SELECT NVL(u.ziel, u.herkunft) AS datei, u.kennung, u.medium_id, u.ergebnis, u.meldung AS hinweis,
                       u.bytes, u.dauer_ms, COUNT(*) OVER () AS alle
                  FROM mdb_umlagerung u
                 WHERE (l_was = 'UMLAGERN' AND u.lauf_id = p_lauf_id)
                    OR (l_was = 'EINZELN' AND u.umlagerung_id = p_lauf_id)
                 ORDER BY CASE WHEN u.ergebnis = 'OK' THEN 1 ELSE 0 END, u.dauer_ms DESC NULLS LAST, u.umlagerung_id)
         WHERE ROWNUM <= l_n;
    ELSE
      RAISE_APPLICATION_ERROR(mdb_fehler.c_angabe_ungueltig,
        'Ein Lauf ist LADEN, ABGLEICH, UMLAGERN oder EINZELN, nicht ' || NVL(l_was, '(leer)') || '.');
    END IF;
    RETURN c;
  END laufzeilen;

  -- ---------------------------------------------------------------- Zustand

  FUNCTION zustand RETURN SYS_REFCURSOR IS
    c_spalten CONSTANT VARCHAR2(200) := 'bereich:T, tabelle:T, gesamt:N, gut:N, zuletzt:D';
    c     SYS_REFCURSOR;
    l_sql CLOB;
  BEGIN
    l_sql := ueber_alle(
      q'[SELECT 'EIGENSCHAFTEN' AS bereich, CAST('{T}' AS VARCHAR2(20)) AS tabelle, COUNT(*) AS gesamt,
                COUNT(CASE WHEN JSON_VALUE(eigenschaften, '$.status') IN ('OK', 'WARNUNG') THEN 1 END) AS gut,
                MAX(eig_gelesen_am) AS zuletzt
           FROM {t}_fassung]', c_spalten);
    l_sql := l_sql || ' UNION ALL ' || ueber_alle(
      q'[SELECT 'PRUEFSUMMEN' AS bereich, CAST('{T}' AS VARCHAR2(20)) AS tabelle, COUNT(*) AS gesamt,
                COUNT(sha256) AS gut, CAST(NULL AS DATE) AS zuletzt
           FROM {t}_fassung
          WHERE speicherart <> 'URL']', c_spalten);
    l_sql := l_sql || ' UNION ALL ' || ueber_alle(
      q'[SELECT 'ADRESSEN' AS bereich, CAST('{T}' AS VARCHAR2(20)) AS tabelle, COUNT(*) AS gesamt,
                COUNT(CASE WHEN z.befund = 'UNVERAENDERT' THEN 1 END) AS gut, CAST(MAX(z.ende) AS DATE) AS zuletzt
           FROM {t}_fassung f
           LEFT JOIN (SELECT y.fassung_id, y.adresse, y.befund, a.ende
                        FROM mdb_abgleich_zeile y
                        JOIN mdb_abgleichlauf a
                          ON a.abgleich_id = y.abgleich_id
                       WHERE a.tabelle = '{T}'
                         AND a.art = 'ADRESSEN'
                         AND a.zustand = 'FERTIG') z
             ON z.fassung_id = f.fassung_id
            AND z.adresse = f.url
          WHERE f.speicherart = 'URL']', c_spalten);
    l_sql := l_sql ||
      q'[ UNION ALL
         SELECT 'SUCHE', t.name, 2, NVL(i.gut, 0), CAST(NULL AS DATE)
           FROM mdb_mediatabelle t
           LEFT JOIN (SELECT v.tabelle, COUNT(CASE WHEN v.zustand = 'INDEXED' AND v.ausstehend = 0 AND v.fehler = 0
                                                   THEN 1 END) AS gut
                        FROM mdb_suche_v v
                       GROUP BY v.tabelle) i
             ON i.tabelle = t.name
          WHERE t.zustand = 'ANGELEGT'
          UNION ALL
         SELECT 'ABGLEICH', s.tabelle, COUNT(*),
                COUNT(CASE WHEN s.abgleich_id IS NOT NULL
                            AND NVL(s.neu, 0) + NVL(s.geaendert, 0) + NVL(s.fehlt, 0) = 0 THEN 1 END),
                CAST(MAX(s.ende) AS DATE)
           FROM mdb_v_abgleichstand s
          GROUP BY s.tabelle
          UNION ALL
         SELECT 'QUELLEN', NULL, COUNT(*), COUNT(CASE WHEN b.befund LIKE 'OK|%' THEN 1 END), CAST(NULL AS DATE)
           FROM (SELECT mdb_dashboard.quelle_befund(q.name) AS befund FROM mdb_quelle q) b
          UNION ALL
         SELECT 'SCHEMA', NULL, COUNT(*), COUNT(CASE WHEN o.status = 'VALID' THEN 1 END), MAX(o.last_ddl_time)
           FROM user_objects o]';
    l_sql := 'SELECT bereich, tabelle, gesamt, gut, zuletzt FROM (' || l_sql || ') ORDER BY bereich, tabelle';
    OPEN c FOR l_sql;
    RETURN c;
  END zustand;

  FUNCTION offen(p_hoechstens NUMBER DEFAULT 200) RETURN SYS_REFCURSOR IS
    c_spalten CONSTANT VARCHAR2(200) :=
      'bereich:T, tabelle:T, medium_id:N, kennung:T, was:T, grund:T, neu:N, geaendert:N, fehlt:N, hinweis:T';
    c     SYS_REFCURSOR;
    l_n   NUMBER := grenze(p_hoechstens);
    l_sql CLOB;
  BEGIN
    l_sql := ueber_alle(
      q'[SELECT 'EIGENSCHAFTEN' AS bereich, CAST('{T}' AS VARCHAR2(20)) AS tabelle, m.medium_id, m.kennung,
                f.bezeichnung AS was,
                CASE WHEN f.eig_gelesen_am IS NULL THEN 'UNGELESEN' ELSE 'NICHT_LESBAR' END AS grund,
                0 AS neu, 0 AS geaendert, 0 AS fehlt, JSON_VALUE(f.eigenschaften, '$.fehlertext') AS hinweis
           FROM {t}_fassung f
           JOIN {t} m
             ON m.medium_id = f.medium_id
          WHERE NVL(JSON_VALUE(f.eigenschaften, '$.status'), '-') NOT IN ('OK', 'WARNUNG')]', c_spalten);
    l_sql := l_sql || ' UNION ALL ' || ueber_alle(
      q'[SELECT 'PRUEFSUMMEN' AS bereich, CAST('{T}' AS VARCHAR2(20)) AS tabelle, m.medium_id, m.kennung,
                f.bezeichnung AS was, 'OHNE_SHA' AS grund, 0 AS neu, 0 AS geaendert, 0 AS fehlt, NULL AS hinweis
           FROM {t}_fassung f
           JOIN {t} m
             ON m.medium_id = f.medium_id
          WHERE f.speicherart <> 'URL'
            AND f.sha256 IS NULL]', c_spalten);
    l_sql := l_sql || ' UNION ALL ' || ueber_alle(
      q'[SELECT 'ADRESSEN' AS bereich, CAST('{T}' AS VARCHAR2(20)) AS tabelle, m.medium_id, m.kennung,
                f.bezeichnung AS was, NVL(z.befund, 'NIE') AS grund, 0 AS neu, 0 AS geaendert, 0 AS fehlt,
                z.hinweis
           FROM {t}_fassung f
           JOIN {t} m
             ON m.medium_id = f.medium_id
           LEFT JOIN (SELECT y.fassung_id, y.adresse, y.befund, y.hinweis
                        FROM mdb_abgleich_zeile y
                        JOIN mdb_abgleichlauf a
                          ON a.abgleich_id = y.abgleich_id
                       WHERE a.tabelle = '{T}'
                         AND a.art = 'ADRESSEN'
                         AND a.zustand = 'FERTIG') z
             ON z.fassung_id = f.fassung_id
            AND z.adresse = f.url
          WHERE f.speicherart = 'URL'
            AND NVL(z.befund, 'NIE') <> 'UNVERAENDERT']', c_spalten);
    l_sql := l_sql ||
      q'[ UNION ALL
         SELECT 'SUCHE', t.name, NULL, i.index_name, p.teil,
                CASE WHEN i.index_name IS NULL THEN 'INDEX_FEHLT'
                     WHEN i.zustand <> 'INDEXED' THEN 'INDEX_ZUSTAND'
                     WHEN i.fehler > 0 THEN 'INDEX_FEHLER'
                     ELSE 'AUSSTEHEND' END,
                NVL(i.ausstehend, 0), 0, NVL(i.fehler, 0),
                CASE WHEN i.zustand <> 'INDEXED' THEN i.zustand ELSE i.letzter_fehler END
           FROM mdb_mediatabelle t
          CROSS JOIN (SELECT 'MEDIEN' AS teil FROM dual UNION ALL SELECT 'MARKEN' AS teil FROM dual) p
           LEFT JOIN (SELECT v.tabelle, v.teil, v.index_name, v.zustand, v.ausstehend, v.fehler, v.letzter_fehler
                        FROM mdb_suche_v v) i
             ON i.tabelle = t.name
            AND i.teil = p.teil
          WHERE t.zustand = 'ANGELEGT'
            AND (i.index_name IS NULL OR i.zustand <> 'INDEXED' OR i.ausstehend > 0 OR i.fehler > 0)
          UNION ALL
         SELECT 'ABGLEICH', s.tabelle, NULL, s.quelle, NULL,
                CASE WHEN s.abgleich_id IS NULL THEN 'NIE' ELSE 'BEFUNDE' END,
                NVL(s.neu, 0), NVL(s.geaendert, 0), NVL(s.fehlt, 0), NULL
           FROM mdb_v_abgleichstand s
          WHERE s.abgleich_id IS NULL
             OR NVL(s.neu, 0) + NVL(s.geaendert, 0) + NVL(s.fehlt, 0) > 0
          UNION ALL
         SELECT 'QUELLEN', NULL, NULL, b.name, NULL, SUBSTR(b.befund, 1, INSTR(b.befund, '|') - 1), 0, 0, 0,
                SUBSTR(b.befund, INSTR(b.befund, '|') + 1)
           FROM (SELECT q.name, mdb_dashboard.quelle_befund(q.name) AS befund, ROWNUM AS nr FROM mdb_quelle q) b
          WHERE b.befund IS NULL
             OR b.befund NOT LIKE 'OK|%'
          UNION ALL
         SELECT 'SCHEMA', NULL, NULL, o.object_name, o.object_type, 'UNGUELTIG', 0, 0, 0, NULL
           FROM user_objects o
          WHERE o.status <> 'VALID']';
    l_sql := 'SELECT bereich, tabelle, medium_id, kennung, was, grund, neu, geaendert, fehlt, hinweis, alle FROM (' ||
             'SELECT x.*, COUNT(*) OVER () AS alle FROM (' || l_sql || ') x' ||
             ' ORDER BY CASE x.bereich WHEN ''SCHEMA'' THEN 1 WHEN ''QUELLEN'' THEN 2 WHEN ''SUCHE'' THEN 3' ||
             ' WHEN ''ABGLEICH'' THEN 4 WHEN ''ADRESSEN'' THEN 5 WHEN ''EIGENSCHAFTEN'' THEN 6 ELSE 7 END,' ||
             ' x.tabelle, x.kennung, x.was) WHERE ROWNUM <= :n';
    OPEN c FOR l_sql USING l_n;
    RETURN c;
  END offen;

END mdb_dashboard;
/
SHOW ERRORS PACKAGE BODY mediadb.mdb_dashboard
