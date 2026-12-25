-- ===========================================================================
-- MediaDB_Studio - Schema MEDIADB - Nachtrag 0.5.1 (Stufe E3)
--
-- Bringt das Schema von 0.3.0 bis 0.5.0 auf 0.5.1, ohne es neu anzulegen -
-- Mediatabellen, Medien und Ladeprotokoll bleiben:
--   MDB_INFO            Version 0.5.1, Teilstufe E3, Stand E3-1
--   MDB_FEHLER          neu: ORA-20934
--   MDB_EIGENSCHAFTEN   neu: liest ueber ORDX, was eine Datei ist (Format, Masse,
--                       Dauer, Ton), und legt es als JSON an der Fassung ab
--   MDB_TABELLEN        jede Tabelle der Fassungen hat drei Spalten mehr
--                       (EIGENSCHAFTEN, EIG_GELESEN_AM, EIG_GELESEN_VON), die
--                       Sicht X_FASSUNG_V zeigt die wichtigen Werte als Spalten;
--                       neu: nachruesten
--   MDB_LADEN, MDB_MEDIEN   lesen die Eigenschaften, sobald eine Fassung
--                       entsteht oder ihr Inhalt wechselt
--   MDB_SUCHE, MDB_QUELLEN  wie seit 0.5.0
-- Jede Mediatabelle, die es schon gibt, bekommt die drei Spalten, den Trigger
-- und die Sicht der Fassungen nachtraeglich; danach liest der Nachtrag die
-- Eigenschaften aller eingelagerten und verwiesenen Fassungen. An den Medien
-- selbst und an ihrem Aenderungsdatum aendert sich nichts. Adressen (URL) liest
-- spaeter das Studio: Bibliothek, "Alle nachlesen".
-- Die Nachtraege 0.3.1 bis 0.5.0 sind hierin enthalten.
--
-- Kommt das Schema von vor 0.5.0, vorher einmal als SYSTEM:
--   @db/nachtrag_0.5.0_system.sql   (ein Recht fuer die Volltextsuche)
--
-- Aufruf als MEDIADB, aus dem Projektordner MediaDB_Studio:
--   sqlplus mediadb@pdborcl
--   @db/nachtrag_0.5.1.sql
--
-- Wiederholbar. db/install.sql legt denselben Stand von Grund auf an.
-- Protokoll: docs/pruefung/nachtrag_0.5.1.txt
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
SPOOL docs/pruefung/nachtrag_0.5.1.txt

PROMPT
PROMPT MediaDB_Studio - Schema MEDIADB - Nachtrag 0.5.1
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
  IF l_version NOT IN ('0.3.0', '0.3.1', '0.4.0', '0.4.1', '0.5.0', '0.5.1') THEN
    RAISE_APPLICATION_ERROR(-20102, 'Der Nachtrag setzt 0.3.0 bis 0.5.0 voraus, gefunden ' || l_version ||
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
                            'MDB_LADEN', 'MDB_MEDIEN', 'MDB_FEHLER')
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
    DBMS_OUTPUT.PUT_LINE('  Das Studio liest die Eigenschaften dann selbst: Bibliothek, "Alle nachlesen".');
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
PROMPT === Ergebnis ===
DECLARE
  n        NUMBER;
  l_fehler NUMBER;
  l_soll   NUMBER;
  l_ist    NUMBER;
  l_spalten NUMBER;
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
  IF n > 0 OR mdb_info.version <> '0.5.1' OR l_ist <> l_soll OR l_fehler > 0 OR l_spalten <> l_soll / 2 THEN
    RAISE_APPLICATION_ERROR(-20103, 'Der Nachtrag ist nicht sauber durchgelaufen, siehe oben.');
  END IF;
  SELECT COUNT(*) INTO n FROM mdb_mediatabelle;
  DBMS_OUTPUT.PUT_LINE('  Mediatabellen im Katalog: ' || n || ' - unveraendert');
END;
/

PROMPT
PROMPT Nachtrag 0.5.1 abgeschlossen.
PROMPT Naechster Schritt: in NetBeans E3Check als MEDIADB.

SPOOL OFF
WHENEVER SQLERROR CONTINUE
WHENEVER OSERROR CONTINUE
