-- ===========================================================================
-- MediaDB_Studio - Schema MEDIADB - Nachtrag 0.6.2 (Stufe F3)
--
-- Bringt das Schema von 0.3.0 bis 0.6.1 auf 0.6.2, ohne es neu anzulegen -
-- Mediatabellen, Medien und Ladeprotokoll bleiben:
--   MDB_INFO             Version 0.6.2, Teilstufe F3, Stand F3-2
--   MDB_V_ABGLEICHSTAND  neu: je Mediatabelle und Quelle der letzte Abgleich
--   MDB_DASHBOARD        neu: die Zahlen des Dashboards - Bestand, Speicher,
--                        Laeufe, Zustand; liest nur
--   alles Uebrige        wie seit 0.6.1 (Umlagern, Abgleich, Suche,
--                        Eigenschaften, Lader, Medien)
-- Neu mit Stand F3-2: MDB_DASHBOARD prueft je Lesen jede Quelle nur einmal,
-- MDB_ABGLEICH fuehrt die Probedatei einer Quelle (videos.json) als Hinweis. Wer
-- den Nachtrag mit Stand F3-1 schon hat, laesst ihn einfach noch einmal laufen.
-- An den Mediatabellen, den Medien und ihrem Aenderungsdatum aendert sich
-- nichts. Am Ende laeuft jede Abfrage des Dashboards einmal zur Probe.
-- Die Nachtraege 0.3.1 bis 0.6.1 sind hierin enthalten: Kommt das Schema von
-- vor 0.6.1, ruestet dieser Nachtrag auch Suche, Eigenschaften, Abgleich und
-- Umlagern nach.
--
-- Kommt das Schema von vor 0.5.0, vorher einmal als SYSTEM:
--   @db/nachtrag_0.5.0_system.sql   (ein Recht fuer die Volltextsuche)
--
-- Aufruf als MEDIADB, aus dem Projektordner MediaDB_Studio:
--   sqlplus mediadb@pdborcl
--   @db/nachtrag_0.6.2.sql
--
-- Wiederholbar. db/install.sql legt denselben Stand von Grund auf an.
-- Protokoll: docs/pruefung/nachtrag_0.6.2.txt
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
SPOOL docs/pruefung/nachtrag_0.6.2.txt

PROMPT
PROMPT MediaDB_Studio - Schema MEDIADB - Nachtrag 0.6.2
PROMPT ================================================
DECLARE
  l_version VARCHAR2(20);
  n         NUMBER;
BEGIN
  IF USER <> 'MEDIADB' THEN
    RAISE_APPLICATION_ERROR(-20101, 'Bitte als MEDIADB ausfuehren (angemeldet: ' || USER || ').');
  END IF;
  EXECUTE IMMEDIATE 'SELECT mdb_info.version FROM dual' INTO l_version;
  DBMS_OUTPUT.PUT_LINE('  vorher: MEDIADB ' || l_version);
  IF l_version NOT IN ('0.3.0', '0.3.1', '0.4.0', '0.4.1', '0.5.0', '0.5.1', '0.6.0', '0.6.1',
                       '0.6.2') THEN
    RAISE_APPLICATION_ERROR(-20102, 'Der Nachtrag setzt 0.3.0 bis 0.6.1 voraus, gefunden ' || l_version ||
      ' - bitte als SYSTEM @db/install.sql ausfuehren.');
  END IF;
  -- Ohne dieses Recht liesse sich MDB_SUCHE nicht uebersetzen. Deshalb hier
  -- anhalten, bevor sich irgendetwas aendert.
  SELECT COUNT(*)
    INTO n
    FROM user_tab_privs
   WHERE owner = 'CTXSYS'
     AND table_name = 'CTX_DDL'
     AND privilege = 'EXECUTE'
     AND grantee = 'MEDIADB';
  IF n = 0 THEN
    RAISE_APPLICATION_ERROR(-20104, 'MEDIADB fehlt EXECUTE auf CTXSYS.CTX_DDL - bitte zuerst als SYSTEM ' ||
      '@db/nachtrag_0.5.0_system.sql ausfuehren. Geaendert wurde nichts.');
  END IF;
  DBMS_OUTPUT.PUT_LINE('  EXECUTE auf CTXSYS.CTX_DDL: vorhanden');
END;
/

WHENEVER SQLERROR CONTINUE
@db/20_katalog/20_mdb_info.sql
@db/20_katalog/24_mdb_fehler.sql
@db/20_katalog/25_mdb_quellen.sql
@db/30_generator/32a_mdb_suche.sql
@db/30_generator/32b_mdb_eigenschaften.sql
@db/30_generator/33_mdb_tabellen.sql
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
WHENEVER SQLERROR EXIT SQL.SQLCODE ROLLBACK

PROMPT
PROMPT === Neu uebersetzen, was ungueltig ist ===
BEGIN
  DBMS_UTILITY.COMPILE_SCHEMA(schema => 'MEDIADB', compile_all => FALSE);
END;
/

PROMPT
PROMPT === Uebersetzt? ===
DECLARE
  n NUMBER;
BEGIN
  FOR e IN (SELECT name, type, line, text
              FROM user_errors
             WHERE name IN ('MDB_SUCHE', 'MDB_SUCHDOK', 'MDB_TABELLEN', 'MDB_SUCHE_V', 'MDB_EIGENSCHAFTEN',
                            'MDB_LADEN', 'MDB_MEDIEN', 'MDB_FEHLER', 'MDB_ABGLEICH', 'MDB_ABGLEICHLAUF_BI',
                            'MDB_ABGLEICH_ZEILE_BI', 'MDB_V_TABELLE_QUELLE', 'MDB_V_ABGLEICH',
                            'MDB_V_ABGLEICH_ZEILE', 'MDB_UMLAGERN', 'MDB_UMLAGERUNG_BI',
                            'MDB_V_ABGLEICHSTAND', 'MDB_DASHBOARD')
             ORDER BY name, type, sequence) LOOP
    DBMS_OUTPUT.PUT_LINE('  ' || e.name || ' (' || e.type || ') Zeile ' || e.line || ': ' ||
                         REPLACE(e.text, CHR(10), ' '));
  END LOOP;
  SELECT COUNT(*) INTO n FROM user_objects WHERE status <> 'VALID';
  IF n > 0 THEN
    FOR o IN (SELECT object_type, object_name FROM user_objects WHERE status <> 'VALID' ORDER BY 1, 2) LOOP
      DBMS_OUTPUT.PUT_LINE('  UNGUELTIG: ' || o.object_type || ' ' || o.object_name);
    END LOOP;
    RAISE_APPLICATION_ERROR(-20103, 'Nach dem Uebersetzen sind Objekte ungueltig, siehe oben. An den ' ||
      'Mediatabellen wurde noch nichts geaendert.');
  END IF;
  DBMS_OUTPUT.PUT_LINE('  alle Objekte gueltig');
END;
/

PROMPT
PROMPT === Suche einrichten: Einstellungen, dann je Mediatabelle zwei Indizes und ein Trigger ===
DECLARE
  l_t0 TIMESTAMP;
  l_ms NUMBER;
  n    NUMBER := 0;
BEGIN
  mdb_suche.einrichten;
  DBMS_OUTPUT.PUT_LINE('  gemeinsame Einstellungen: ' || mdb_suche.eingerichtet || ' von 4');
  FOR t IN (SELECT name FROM mdb_mediatabelle WHERE zustand = 'ANGELEGT' ORDER BY name) LOOP
    l_t0 := SYSTIMESTAMP;
    mdb_suche.anlegen(t.name);
    l_ms := ROUND((EXTRACT(MINUTE FROM (SYSTIMESTAMP - l_t0)) * 60 + EXTRACT(SECOND FROM (SYSTIMESTAMP - l_t0))) * 1000);
    DBMS_OUTPUT.PUT_LINE('  ' || t.name || ': angelegt oder schon da (' || l_ms || ' ms)');
    n := n + 1;
  END LOOP;
  DBMS_OUTPUT.PUT_LINE('  ' || n || ' Mediatabellen');
END;
/

COLUMN tabelle        FORMAT A24
COLUMN teil           FORMAT A8
COLUMN index_name     FORMAT A30
COLUMN zustand        FORMAT A10
COLUMN letzter_fehler FORMAT A60
SELECT tabelle, teil, index_name, zustand, ausstehend, fehler, letzter_fehler
  FROM mdb_suche_v
 ORDER BY tabelle, teil;

PROMPT
PROMPT === Fassungen nachruesten: drei Spalten, Trigger und Sicht je Mediatabelle ===
DECLARE
  n NUMBER := 0;
BEGIN
  FOR t IN (SELECT name FROM mdb_mediatabelle WHERE zustand = 'ANGELEGT' ORDER BY name) LOOP
    mdb_tabellen.nachruesten(t.name);
    DBMS_OUTPUT.PUT_LINE('  ' || t.name || ': nachgeruestet oder schon auf dem Stand');
    n := n + 1;
  END LOOP;
  DBMS_OUTPUT.PUT_LINE('  ' || n || ' Mediatabellen');
END;
/

PROMPT
PROMPT === Eigenschaften nachlesen: was eingelagert oder verwiesen ist, liest ORDX ===
DECLARE
  l_ordx   VARCHAR2(100) := mdb_eigenschaften.ordx;
  l_t0     TIMESTAMP;
  l_ms     NUMBER;
  l_g      NUMBER;
  l_n      NUMBER;
  l_o      NUMBER;
BEGIN
  IF l_ordx IS NULL THEN
    DBMS_OUTPUT.PUT_LINE('  MEDIADB erreicht ORDX in dieser Datenbank nicht - gelesen wird hier nichts.');
    DBMS_OUTPUT.PUT_LINE('  Das Studio liest die Eigenschaften dann selbst: Bibliothek, "Eigenschaften nachlesen".');
  ELSE
    DBMS_OUTPUT.PUT_LINE('  ORDX ' || l_ordx);
  END IF;
  FOR t IN (SELECT name FROM mdb_mediatabelle WHERE zustand = 'ANGELEGT' ORDER BY name) LOOP
    l_t0 := SYSTIMESTAMP;
    mdb_eigenschaften.nachlesen(t.name, 'N', l_g, l_n, l_o);
    COMMIT;
    l_ms := ROUND((EXTRACT(MINUTE FROM (SYSTIMESTAMP - l_t0)) * 60 + EXTRACT(SECOND FROM (SYSTIMESTAMP - l_t0))) * 1000);
    DBMS_OUTPUT.PUT_LINE('  ' || t.name || ': ' || l_g || ' gelesen, ' || l_n || ' nicht lesbar, ' || l_o ||
                         ' bleiben dem Studio (' || l_ms || ' ms)');
  END LOOP;
END;
/

PROMPT
PROMPT === Abgleich: jeder Mediatabelle die Quellen zuordnen, die ihre Medien benutzen ===
DECLARE
  n NUMBER;
BEGIN
  FOR t IN (SELECT name FROM mdb_mediatabelle WHERE zustand = 'ANGELEGT' ORDER BY name) LOOP
    n := mdb_abgleich.aus_bestand(t.name);
    COMMIT;
    DBMS_OUTPUT.PUT_LINE('  ' || t.name || ': ' || n || ' Quellen neu zugeordnet');
  END LOOP;
END;
/

COLUMN tabelle FORMAT A24
COLUMN quelle  FORMAT A20
COLUMN art     FORMAT A10
COLUMN pfad    FORMAT A90
SELECT tabelle, quelle, art, pfad
  FROM mdb_v_tabelle_quelle
 ORDER BY tabelle, quelle;

PROMPT
PROMPT === Dashboard: jede Abfrage einmal zur Probe ===
DECLARE
  l_fehler  PLS_INTEGER := 0;
  l_quellen NUMBER;
  l_start   TIMESTAMP;

  -- Liest alle Zeilen eines Zeigers und zaehlt sie. Schliesst ihn.
  FUNCTION zeilen(p_ref IN OUT SYS_REFCURSOR) RETURN NUMBER IS
    l_c       INTEGER;
    l_spalten INTEGER;
    l_d       DBMS_SQL.DESC_TAB2;
    l_wert    VARCHAR2(4000);
    n         NUMBER := 0;
  BEGIN
    l_c := DBMS_SQL.TO_CURSOR_NUMBER(p_ref);
    DBMS_SQL.DESCRIBE_COLUMNS2(l_c, l_spalten, l_d);
    FOR i IN 1 .. l_spalten LOOP
      DBMS_SQL.DEFINE_COLUMN(l_c, i, l_wert, 4000);
    END LOOP;
    WHILE DBMS_SQL.FETCH_ROWS(l_c) > 0 LOOP
      n := n + 1;
    END LOOP;
    DBMS_SQL.CLOSE_CURSOR(l_c);
    RETURN n;
  END zeilen;

  -- Die Funktion des Pakets zu einem Namen.
  FUNCTION oeffne(p_name VARCHAR2) RETURN SYS_REFCURSOR IS
    l_ref SYS_REFCURSOR;
  BEGIN
    CASE p_name
      WHEN 'tabellen'            THEN l_ref := mdb_dashboard.tabellen;
      WHEN 'arten'               THEN l_ref := mdb_dashboard.arten;
      WHEN 'speicherarten'       THEN l_ref := mdb_dashboard.speicherarten;
      WHEN 'formate'             THEN l_ref := mdb_dashboard.formate;
      WHEN 'zuwachs'             THEN l_ref := mdb_dashboard.zuwachs;
      WHEN 'platz'               THEN l_ref := mdb_dashboard.platz;
      WHEN 'tablespaces'         THEN l_ref := mdb_dashboard.tablespaces;
      WHEN 'quellen'             THEN l_ref := mdb_dashboard.quellen;
      WHEN 'abgleiche'           THEN l_ref := mdb_dashboard.abgleiche;
      WHEN 'groesste'            THEN l_ref := mdb_dashboard.groesste;
      WHEN 'doppelte'            THEN l_ref := mdb_dashboard.doppelte;
      WHEN 'laeufe'              THEN l_ref := mdb_dashboard.laeufe;
      WHEN 'laufzeilen LADEN'    THEN l_ref := mdb_dashboard.laufzeilen('LADEN', 1);
      WHEN 'laufzeilen ABGLEICH' THEN l_ref := mdb_dashboard.laufzeilen('ABGLEICH', 1);
      WHEN 'laufzeilen UMLAGERN' THEN l_ref := mdb_dashboard.laufzeilen('UMLAGERN', 1);
      WHEN 'laufzeilen EINZELN'  THEN l_ref := mdb_dashboard.laufzeilen('EINZELN', 1);
      WHEN 'zustand'             THEN l_ref := mdb_dashboard.zustand;
      WHEN 'offen'               THEN l_ref := mdb_dashboard.offen;
    END CASE;
    RETURN l_ref;
  END oeffne;

  PROCEDURE probe(p_name VARCHAR2) IS
    l_ref SYS_REFCURSOR;
    l_t0  TIMESTAMP := SYSTIMESTAMP;
    n     NUMBER;
  BEGIN
    l_ref := oeffne(p_name);
    n := zeilen(l_ref);
    DBMS_OUTPUT.PUT_LINE('  ' || RPAD(p_name, 28) || LPAD(n, 6) || ' Zeilen ' ||
      LPAD(ROUND((EXTRACT(MINUTE FROM (SYSTIMESTAMP - l_t0)) * 60
                + EXTRACT(SECOND FROM (SYSTIMESTAMP - l_t0))) * 1000), 6) || ' ms');
  EXCEPTION
    WHEN OTHERS THEN
      l_fehler := l_fehler + 1;
      DBMS_OUTPUT.PUT_LINE('  FEHLER ' || p_name || ': ' || SUBSTR(REPLACE(SQLERRM, CHR(10), ' '), 1, 1500));
  END probe;
BEGIN
  -- wie das Studio: die Quellen einmal pruefen, dann fragen
  SELECT COUNT(*) INTO l_quellen FROM mdb_quelle;
  l_start := SYSTIMESTAMP;
  mdb_dashboard.quellen_pruefen;
  DBMS_OUTPUT.PUT_LINE('  ' || RPAD('Quellen einmal pruefen', 28) || LPAD(l_quellen, 6) || ' Quellen' ||
    LPAD(ROUND((EXTRACT(MINUTE FROM (SYSTIMESTAMP - l_start)) * 60
              + EXTRACT(SECOND FROM (SYSTIMESTAMP - l_start))) * 1000), 6) || ' ms');
  probe('tabellen');
  probe('arten');
  probe('speicherarten');
  probe('formate');
  probe('zuwachs');
  probe('platz');
  probe('tablespaces');
  probe('quellen');
  probe('abgleiche');
  probe('groesste');
  probe('doppelte');
  probe('laeufe');
  probe('laufzeilen LADEN');
  probe('laufzeilen ABGLEICH');
  probe('laufzeilen UMLAGERN');
  probe('laufzeilen EINZELN');
  probe('zustand');
  probe('offen');
  mdb_dashboard.quellen_vergessen;
  IF l_fehler > 0 THEN
    RAISE_APPLICATION_ERROR(-20105, l_fehler || ' Abfragen des Dashboards scheitern, siehe oben. Mediatabellen und ' ||
      'Medien sind unveraendert; alles ausser dem Dashboard arbeitet.');
  END IF;
END;
/

PROMPT
PROMPT === Ergebnis ===
DECLARE
  n        NUMBER;
  l_fehler NUMBER;
  l_soll   NUMBER;
  l_ist    NUMBER;
  l_spalten NUMBER;
  l_abgleich NUMBER;
  l_umlagern NUMBER;
  l_dashboard NUMBER;
BEGIN
  DBMS_OUTPUT.PUT_LINE('  nachher: MEDIADB ' || mdb_info.version || ', Stand ' || mdb_info.stand);
  FOR o IN (SELECT object_type, object_name FROM user_objects WHERE status <> 'VALID' ORDER BY 1, 2) LOOP
    DBMS_OUTPUT.PUT_LINE('  UNGUELTIG: ' || o.object_type || ' ' || o.object_name);
  END LOOP;
  SELECT COUNT(*) INTO n FROM user_objects WHERE status <> 'VALID';
  SELECT COUNT(*) * 2 INTO l_soll FROM mdb_mediatabelle WHERE zustand = 'ANGELEGT';
  SELECT COUNT(*), NVL(SUM(fehler), 0) INTO l_ist, l_fehler FROM mdb_suche_v WHERE zustand = 'INDEXED';
  DBMS_OUTPUT.PUT_LINE('  Text-Indizes: ' || l_ist || ' von ' || l_soll || ', Fehler beim Indizieren: ' || l_fehler);
  SELECT COUNT(*)
    INTO l_spalten
    FROM mdb_mediatabelle t
   WHERE t.zustand = 'ANGELEGT'
     AND 3 = (SELECT COUNT(*)
                FROM user_tab_columns c
               WHERE c.table_name = t.name || '_FASSUNG'
                 AND c.column_name IN ('EIGENSCHAFTEN', 'EIG_GELESEN_AM', 'EIG_GELESEN_VON'));
  DBMS_OUTPUT.PUT_LINE('  Mediatabellen mit den Spalten der Eigenschaften: ' || l_spalten || ' von ' || l_soll / 2);
  SELECT COUNT(*)
    INTO l_abgleich
    FROM user_objects
   WHERE (object_type = 'TABLE' AND object_name IN ('MDB_TABELLE_QUELLE', 'MDB_ABGLEICHLAUF', 'MDB_ABGLEICH_ZEILE'))
      OR (object_type = 'VIEW' AND object_name IN ('MDB_V_TABELLE_QUELLE', 'MDB_V_ABGLEICH', 'MDB_V_ABGLEICH_ZEILE'))
      OR (object_type = 'SEQUENCE' AND object_name IN ('MDB_ABGLEICHLAUF_SEQ', 'MDB_ABGLEICH_ZEILE_SEQ'))
      OR (object_type = 'TRIGGER' AND object_name IN ('MDB_ABGLEICHLAUF_BI', 'MDB_ABGLEICH_ZEILE_BI'))
      OR (object_type IN ('PACKAGE', 'PACKAGE BODY') AND object_name = 'MDB_ABGLEICH');
  DBMS_OUTPUT.PUT_LINE('  Objekte des Abgleichs: ' || l_abgleich || ' von 12');
  SELECT COUNT(*)
    INTO l_umlagern
    FROM user_objects
   WHERE (object_type = 'TABLE' AND object_name = 'MDB_UMLAGERUNG')
      OR (object_type = 'SEQUENCE' AND object_name IN ('MDB_UMLAGERUNG_SEQ', 'MDB_UMLAGERLAUF_SEQ'))
      OR (object_type = 'TRIGGER' AND object_name = 'MDB_UMLAGERUNG_BI')
      OR (object_type IN ('PACKAGE', 'PACKAGE BODY') AND object_name = 'MDB_UMLAGERN');
  DBMS_OUTPUT.PUT_LINE('  Objekte des Umlagerns: ' || l_umlagern || ' von 6');
  SELECT COUNT(*)
    INTO l_dashboard
    FROM user_objects
   WHERE (object_type = 'VIEW' AND object_name = 'MDB_V_ABGLEICHSTAND')
      OR (object_type IN ('PACKAGE', 'PACKAGE BODY') AND object_name = 'MDB_DASHBOARD');
  DBMS_OUTPUT.PUT_LINE('  Objekte des Dashboards: ' || l_dashboard || ' von 3');
  IF n > 0 OR mdb_info.version <> '0.6.2' OR l_ist <> l_soll OR l_fehler > 0 OR l_spalten <> l_soll / 2
     OR l_abgleich <> 12 OR l_umlagern <> 6 OR l_dashboard <> 3 THEN
    RAISE_APPLICATION_ERROR(-20103, 'Der Nachtrag ist nicht sauber durchgelaufen, siehe oben.');
  END IF;
  SELECT COUNT(*) INTO n FROM mdb_mediatabelle;
  DBMS_OUTPUT.PUT_LINE('  Mediatabellen im Katalog: ' || n || ' - unveraendert');
END;
/

PROMPT
PROMPT Nachtrag 0.6.2 abgeschlossen.
PROMPT Naechster Schritt: in NetBeans F3Check als MEDIADB.

SPOOL OFF
WHENEVER SQLERROR CONTINUE
WHENEVER OSERROR CONTINUE
