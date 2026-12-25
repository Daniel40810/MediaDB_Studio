package com.dan.mediadbstudio;

import com.dan.ordx.Ergebnis;
import com.dan.ordx.Optionen;
import com.dan.ordx.Ordx;
import com.dan.ordx.quelle.ByteQuelle;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.CallableStatement;
import java.sql.Clob;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * Stufe E0 – die Bausteine für Volltextsuche und Eigenschaften an PDBORCL, als MEDIADB.
 *
 * <p>Der Lauf baut nichts, was bleibt. Er probiert an zwei Wegwerf-Tabellen aus, was Stufe E braucht, und
 * schreibt auf, was die Datenbank daraus macht:</p>
 *
 * <ol>
 *   <li>Umgebung: Oracle Text, Rechte, Vorgaben.</li>
 *   <li>Wegwerf-Tabellen und das Suchdokument aus einer Prozedur ({@code USER_DATASTORE}); Medium ohne
 *       Textdatei.</li>
 *   <li>Bereiche: Abschnitte der Textdatei und Spalten als Bereiche ({@code WITHIN}).</li>
 *   <li>Zerlegung für deutsche Texte: zehn Einstellungen gegen dieselbe Liste von Wünschen.</li>
 *   <li>Nachführen beim Commit, auch wenn sich nur Titel oder Schlagworte ändern.</li>
 *   <li>Der zweite Index auf den Marken: Treffer mit Sekunde.</li>
 *   <li>Abfragen: Stufenfolge, Sonderzeichen, Textausschnitt.</li>
 *   <li>Rechte in gespeicherten Prozeduren ({@code CTX_DDL}).</li>
 *   <li>ORDX: Schnittstelle, Aufruf mit BLOB und BFILE, Zeiten, Vergleich mit der Engine im Studio.</li>
 *   <li>JSON für die Eigenschaften.</li>
 *   <li>Nichts geblieben.</li>
 * </ol>
 *
 * <p>Fast alles ist ein Befund ({@code info}), keine Prüfung: „passt“ heißt, die Datenbank tut, was ich mir für
 * Stufe E wünsche, „anders“, dass E1 anders gebaut werden muss. Fehlschlagen kann nur, was Stufe E überhaupt
 * trägt – dass sich ein Index anlegen lässt und dass am Ende nichts zurückbleibt.</p>
 *
 * <p>Der Lauf legt in MEDIADB Objekte an, deren Name mit {@code E0C_} beginnt, und entfernt sie wieder. Aus
 * ERKLAERVIDEO liest er nur (Texte, Marken, drei Standbilder, zwei Filme). Er schreibt keine Dateien außer den
 * beiden Protokollen.</p>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6), im Passwort-Dialog des Studios als MEDIADB anmelden.
 * Protokoll: {@code docs/pruefung/e0_check.txt}, die Schnittstelle von ORDX: {@code docs/pruefung/e0_ordx.txt}.</p>
 */
public final class E0Check {

    private static final String PROTOKOLL = "e0_check.txt";
    private static final String ORDX_LISTE = "e0_ordx.txt";
    private static final String IDX = "E0C_MEDIUM_TX";
    private static final String IDX_TEXT = "E0C_MEDIUM_TT";
    private static final String IDX_MARKE = "E0C_MARKE_TX";
    private static final String GRUND = "DATASTORE E0C_DS FILTER CTXSYS.NULL_FILTER";
    private static final String WORTE = " WORDLIST E0C_WL STOPLIST CTXSYS.EMPTY_STOPLIST";
    private static final String BEIM_COMMIT = " SYNC (ON COMMIT)";
    private static final String STRUKTUR = "tiefe=struktur";
    private static final String ENGINE_IM_STUDIO = com.dan.ordx.Version.ENGINE;

    private interface Lauf {
        void laufen() throws Exception;
    }

    /** Eine Abfrage und die Kennungen, die sie finden soll (durch Komma getrennt; leer = nichts). */
    private record Wunsch(String abfrage, String kennungen) {
    }

    /** Eine Einstellung der Zerlegung: Name der Preference oder {@code null} für die Vorgabe der Datenbank. */
    private record Variante(String kurz, String text, String typ, String lexer, String wortliste,
            String... attribute) {
    }

    private final Pruefer p = new Pruefer("MediaDB_Studio · E0 Check – Bausteine für Suche und Eigenschaften an PDBORCL");
    private Studioverbindung v;
    private Connection c;
    private boolean probedaten;
    private boolean grundlage;
    private boolean ordxDa;
    private String besterLexer = "E0C_LEX_AE";
    private String besteWortliste = WORTE;
    private int passt;
    private int anders;

    public static void main(String[] args) {
        System.exit(new E0Check().laufen());
    }

    int laufen() {
        try {
            v = Studioverbindung.oeffnen(p, "E0 Check");
        } catch (Throwable t) {
            p.ausnahme("Verbindung", t);
            return p.ende(PROTOKOLL);
        }
        if (v == null) {
            p.info("abgebrochen – keine Verbindung");
            return p.ende(PROTOKOLL);
        }
        c = v.ref;
        try {
            aufraeumen(true);
            String vorher = schnappschuss();
            probedaten = "1".equals(eins("SELECT COUNT(*) FROM mdb_mediatabelle WHERE name = 'ERKLAERVIDEO'"
                    + " AND zustand = 'ANGELEGT'"));
            String erklaervideoVorher = probedaten ? erklaervideo() : null;
            schritt("1 Umgebung", this::umgebung);
            schritt("2 Wegwerf-Tabellen und Suchdokument", this::tabellen);
            if (grundlage) {
                schritt("3 Bereiche", this::bereiche);
                schritt("4 Zerlegung für deutsche Texte", this::zerlegung);
                schritt("5 Nachführen", this::nachfuehren);
                schritt("6 Marken", this::marken);
                schritt("7 Abfragen und Textausschnitt", this::abfragen);
                schritt("8 Rechte in gespeicherten Prozeduren", this::rechte);
            } else {
                p.info("Ohne Index aus Abschnitt 2 entfallen die Abschnitte 3 bis 8.");
            }
            schritt("9 ORDX", this::ordx);
            schritt("10 JSON für die Eigenschaften", this::json);
            p.abschnitt("11 Nichts geblieben");
            c.rollback();
            aufraeumen(false);
            p.gleich("Objekte, Einstellungen und Indizes vorher = nachher", vorher, schnappschuss());
            p.gleich("kein Objekt des Laufs ist übrig", "0", eins("SELECT COUNT(*) FROM user_objects WHERE object_name"
                    + " LIKE 'E0C\\_%' ESCAPE '\\' OR object_name LIKE 'DR$E0C\\_%' ESCAPE '\\'"));
            if (probedaten) {
                p.gleich("ERKLAERVIDEO unverändert (Medien/Fassungen/Marken/letzte Änderung)", erklaervideoVorher,
                        erklaervideo());
            }
            p.gleich("alle Objekte im Schema sind gültig", "0", eins("SELECT COUNT(*) FROM user_objects WHERE status"
                    + " <> 'VALID'"));
            String tx = v.s.jetzt("Transaktion", a -> a.text("SELECT dbms_transaction.local_transaction_id FROM dual"));
            p.pruefe("keine offene Transaktion in der Studio-Sitzung", tx == null, tx);
            p.zeile("");
            p.zeile("Befunde: " + passt + " wie gewünscht, " + anders + " anders");
        } catch (Throwable t) {
            p.ausnahme("Ablauf", t);
        } finally {
            try {
                c.rollback();
                aufraeumen(true);
            } catch (Exception ignoriert) {
                // steht dann schon im Protokoll
            }
            v.close();
        }
        return p.ende(PROTOKOLL);
    }

    // ================================================================ 1 Umgebung

    private void umgebung() {
        versuch("Datenbank", () -> p.info("Datenbank: " + eins("SELECT product || ' ' || version_full FROM"
                + " product_component_version WHERE ROWNUM = 1") + " · Zeichensatz " + eins("SELECT value FROM"
                + " nls_database_parameters WHERE parameter = 'NLS_CHARACTERSET'")));
        versuch("Sitzung", () -> p.info("Sitzung: " + eins("SELECT LISTAGG(parameter || '=' || value, ' · ') WITHIN"
                + " GROUP (ORDER BY parameter) FROM nls_session_parameters WHERE parameter IN ('NLS_LANGUAGE',"
                + " 'NLS_TERRITORY', 'NLS_SORT', 'NLS_COMP')")));
        versuch("Schema", () -> p.info("Schema MEDIADB: Version " + eins("SELECT mdb_info.version FROM dual")
                + " · Stand " + eins("SELECT mdb_info.stand FROM dual") + " · Probedaten ERKLAERVIDEO: "
                + (probedaten ? erklaervideo() : "nicht angelegt")));
        versuch("Rollen", () -> {
            p.info("Rolle CTXAPP in der Sitzung: " + janein(!"0".equals(eins("SELECT COUNT(*) FROM session_roles WHERE"
                    + " role = 'CTXAPP'"))));
            p.info("Rechte auf CTXSYS direkt an MEDIADB: " + leer(eins("SELECT LISTAGG(table_name || ' (' ||"
                    + " privilege || ')', ', ') WITHIN GROUP (ORDER BY table_name) FROM user_tab_privs WHERE owner ="
                    + " 'CTXSYS' AND grantee = USER")));
        });
        versuch("Vorgaben", () -> p.info("Vorgaben von Oracle Text: " + leer(verbinde(zeilen("SELECT par_name || '='"
                + " || par_value FROM ctx_parameters WHERE par_name LIKE 'DEFAULT\\_%' ESCAPE '\\' ORDER BY"
                + " par_name"), " · "))));
        for (String name : List.of("DEFAULT_LEXER", "DEFAULT_WORDLIST")) {
            versuch(name, () -> p.info("CTXSYS." + name + ": " + leer(eins("SELECT pre_object FROM ctx_preferences"
                    + " WHERE pre_owner = 'CTXSYS' AND pre_name = ?", name)) + " · " + leer(verbinde(zeilen("SELECT"
                    + " prv_attribute || '=' || prv_value FROM ctx_preference_values WHERE prv_owner = 'CTXSYS' AND"
                    + " prv_preference = ? ORDER BY prv_attribute", name), ", "))));
        }
        versuch("DEFAULT_STOPLIST", () -> p.info("CTXSYS.DEFAULT_STOPLIST: " + eins("SELECT COUNT(*) FROM"
                + " ctx_stopwords WHERE spw_owner = 'CTXSYS' AND spw_stoplist = 'DEFAULT_STOPLIST'") + " Stoppwörter,"
                + " darunter „der“: " + janein(!"0".equals(eins("SELECT COUNT(*) FROM ctx_stopwords WHERE spw_owner ="
                + " 'CTXSYS' AND spw_stoplist = 'DEFAULT_STOPLIST' AND LOWER(spw_word) = 'der'"))) + ", „the“: "
                + janein(!"0".equals(eins("SELECT COUNT(*) FROM ctx_stopwords WHERE spw_owner = 'CTXSYS' AND"
                + " spw_stoplist = 'DEFAULT_STOPLIST' AND LOWER(spw_word) = 'the'"))) + " · die ersten: "
                + leer(verbinde(zeilen("SELECT spw_word FROM (SELECT spw_word FROM ctx_stopwords WHERE spw_owner ="
                + " 'CTXSYS' AND spw_stoplist = 'DEFAULT_STOPLIST' ORDER BY spw_word) WHERE ROWNUM <= 12"), " "))));
        versuch("Bestand", () -> p.info("Bestand vor dem Lauf: " + schnappschuss()));
    }

    // ================================================================ 2 Tabellen und Suchdokument

    private static final String HAFEN_TEXT = """
            KENNUNG: HAFEN
            TITEL: Hafenrundfahrt in Lübeck

            == KURZBESCHREIBUNG ==
            Das Schiff fährt durch den Hafen von Lübeck. Der Kapitän erklärt die alten Speicher und die Brücken.

            == KAPITEL ==
            0:00  Ablegen
            0:42  Durch den Hafen
            1:30  Anlegen

            == GESPROCHENER TEXT ==
            0:05  Wir legen ab und fahren hinaus auf die Trave.
            0:50  Links sehen Sie die Speicher & Kräne <aus Backstein>.
            1:35  Die Schiffe fuhren früher bis in die Altstadt.

            == SIEHE AUCH ==
            Leuchtturm Travemünde
            """;

    private static final String SUCHE_TEXT = """
            KENNUNG: SUCHE
            TITEL: Volltextsuche mit Oracle Text

            == KURZBESCHREIBUNG ==
            Der Index wird angelegt und gepflegt. Indizes brauchen Pflege. Die Abfrage fand drei Treffer.

            == SCHRITTE ==
            1. Den Index anlegen.
            2. Eine Abfrage stellen.

            == GESPROCHENER TEXT ==
            0:10  Zuerst legen wir den Index an.
            0:30  Dann suchen wir nach einem Wort.
            """;

    private static final String ENGLISH_TEXT = """
            == SUMMARY ==
            The indexes were rebuilt after loading. Searching finds every document.
            """;

    private static final String STRASSE_TEXT = """
            == KURZBESCHREIBUNG ==
            Der Weg führt am Ufer entlang zur Schiffahrt.
            """;

    private static final String DOKUMENT = """
            CREATE OR REPLACE PROCEDURE e0c_dokument(rid IN ROWID, tlob IN OUT NOCOPY CLOB) AUTHID DEFINER IS
              c_erlaubt CONSTANT VARCHAR2(40) := 'ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789_';
              l_text  CLOB;
              l_zeile VARCHAR2(32767);
              l_pos   PLS_INTEGER := 1;
              l_ende  PLS_INTEGER;
              l_len   PLS_INTEGER;
              l_offen VARCHAR2(200);
              l_name  VARCHAR2(200);
              l_rest  VARCHAR2(200);
              PROCEDURE dazu(p IN VARCHAR2) IS
              BEGIN
                IF p IS NOT NULL THEN
                  DBMS_LOB.WRITEAPPEND(tlob, LENGTH(p), p);
                END IF;
              END;
              FUNCTION x(p IN VARCHAR2) RETURN VARCHAR2 IS
              BEGIN
                RETURN REPLACE(REPLACE(REPLACE(p, '&', '&' || 'amp;'), '<', '&' || 'lt;'), '>', '&' || 'gt;');
              END;
              PROCEDURE feld(p_tag IN VARCHAR2, p_wert IN VARCHAR2) IS
              BEGIN
                IF p_wert IS NOT NULL THEN
                  dazu('<' || p_tag || '>' || x(p_wert) || '</' || p_tag || '>' || CHR(10));
                END IF;
              END;
            BEGIN
              FOR r IN (SELECT kennung, titel, schlagworte, ort, text FROM e0c_medium WHERE ROWID = rid) LOOP
                dazu('<MEDIUM>' || CHR(10));
                feld('KENNUNG', r.kennung);
                feld('TITEL', r.titel);
                feld('SCHLAGWORTE', r.schlagworte);
                feld('ORT', r.ort);
                l_text := r.text;
                IF l_text IS NOT NULL THEN
                  l_len := DBMS_LOB.GETLENGTH(l_text);
                  WHILE l_pos <= l_len LOOP
                    l_ende := DBMS_LOB.INSTR(l_text, CHR(10), l_pos);
                    IF l_ende IS NULL OR l_ende = 0 THEN
                      l_ende := l_len + 1;
                    END IF;
                    IF l_ende > l_pos THEN
                      l_zeile := RTRIM(DBMS_LOB.SUBSTR(l_text, LEAST(l_ende - l_pos, 8000), l_pos), CHR(13) || ' ');
                    ELSE
                      l_zeile := NULL;
                    END IF;
                    l_pos := l_ende + 1;
                    IF l_zeile LIKE '== % ==' THEN
                      IF l_offen IS NOT NULL THEN
                        dazu('</' || l_offen || '>' || CHR(10));
                      END IF;
                      l_name := UPPER(TRIM(SUBSTR(l_zeile, 4, LENGTH(l_zeile) - 6)));
                      l_rest := TRANSLATE(l_name, '#' || c_erlaubt, '#');
                      IF l_rest IS NOT NULL THEN
                        l_name := TRANSLATE(l_name, l_rest, RPAD('_', LENGTH(l_rest), '_'));
                      END IF;
                      l_offen := l_name;
                      dazu('<' || l_offen || '>' || CHR(10));
                    ELSIF l_offen IS NOT NULL AND l_zeile IS NOT NULL THEN
                      dazu(x(l_zeile) || CHR(10));
                    END IF;
                  END LOOP;
                  IF l_offen IS NOT NULL THEN
                    dazu('</' || l_offen || '>' || CHR(10));
                  END IF;
                END IF;
                dazu('</MEDIUM>' || CHR(10));
              END LOOP;
            END;
            """;

    private void tabellen() throws Exception {
        tu("""
                CREATE TABLE e0c_medium (
                  medium_id   NUMBER(10)         NOT NULL,
                  kennung     VARCHAR2(60 CHAR)  NOT NULL,
                  titel       VARCHAR2(400 CHAR) NOT NULL,
                  schlagworte VARCHAR2(4000 CHAR),
                  sprache     VARCHAR2(10),
                  ort         VARCHAR2(200 CHAR),
                  text        CLOB,
                  such        CHAR(1) DEFAULT 'X' NOT NULL,
                  CONSTRAINT e0c_medium_pk PRIMARY KEY (medium_id))""");
        tu("""
                CREATE TABLE e0c_marke (
                  marke_id  NUMBER(12)          NOT NULL,
                  medium_id NUMBER(10)          NOT NULL,
                  art       VARCHAR2(10)        NOT NULL,
                  ab_ms     NUMBER(12)          NOT NULL,
                  text      VARCHAR2(4000 CHAR) NOT NULL,
                  CONSTRAINT e0c_marke_pk PRIMARY KEY (marke_id),
                  CONSTRAINT e0c_marke_m_fk FOREIGN KEY (medium_id) REFERENCES e0c_medium (medium_id)
                    ON DELETE CASCADE)""");
        medium(1, "HAFEN", "Hafenrundfahrt in Lübeck", "Hafen, Schiff, Trave", "de", "Lübeck", HAFEN_TEXT);
        medium(2, "SUCHE", "Volltextsuche mit Oracle Text", "Index, Suchen", "de", null, SUCHE_TEXT);
        medium(3, "MOEWE", "Möwen über der Förde", "Moewe, Ostsee", "de", "Kiel", null);
        medium(4, "ENGLISH", "Searching documents", "search", "en", null, ENGLISH_TEXT);
        medium(5, "STRASSE", "Die Straße am Fluß", null, "de", null, STRASSE_TEXT);
        marke(1, 1, "KAPITEL", 0, "Ablegen");
        marke(2, 1, "KAPITEL", 42_000, "Durch den Hafen");
        marke(3, 1, "KAPITEL", 90_000, "Anlegen");
        marke(4, 1, "TEXT", 5_000, "Wir legen ab und fahren hinaus auf die Trave.");
        marke(5, 1, "TEXT", 50_000, "Links sehen Sie die Speicher & Kräne <aus Backstein>.");
        marke(6, 1, "TEXT", 95_000, "Die Schiffe fuhren früher bis in die Altstadt.");
        marke(7, 2, "TEXT", 10_000, "Zuerst legen wir den Index an.");
        marke(8, 2, "TEXT", 30_000, "Dann suchen wir nach einem Wort.");
        if (probedaten) {
            int m = aendere("INSERT INTO e0c_medium (medium_id, kennung, titel, schlagworte, sprache, text) SELECT"
                    + " 1000 + medium_id, kennung, titel, schlagworte, sprache, text FROM erklaervideo");
            int k = aendere("INSERT INTO e0c_marke (marke_id, medium_id, art, ab_ms, text) SELECT 100000 + ROWNUM,"
                    + " 1000 + medium_id, art, ab_ms, text FROM erklaervideo_marke");
            p.info("dazu aus ERKLAERVIDEO kopiert (nur gelesen): " + m + " Medien mit Text, " + k + " Marken – "
                    + eins("SELECT ROUND(SUM(DBMS_LOB.GETLENGTH(text)) / 1024) FROM e0c_medium WHERE medium_id >= 1000")
                    + " KB Text");
        } else {
            p.info("ERKLAERVIDEO ist nicht angelegt – der Lauf arbeitet nur mit seinen fünf eigenen Medien.");
        }
        c.commit();
        p.pruefe("zwei Wegwerf-Tabellen angelegt und gefüllt", true, eins("SELECT (SELECT COUNT(*) FROM e0c_medium)"
                + " || ' Medien, ' || (SELECT COUNT(*) FROM e0c_marke) || ' Marken' FROM dual"));

        tu(DOKUMENT);
        if (!p.gleich("die Prozedur für das Suchdokument ist gültig", "VALID", status("E0C_DOKUMENT"))) {
            p.info(fehlertext("E0C_DOKUMENT"));
            return;
        }
        String dok = aufrufClob("DECLARE l CLOB; r ROWID; BEGIN SELECT ROWID INTO r FROM e0c_medium WHERE medium_id"
                + " = 1; DBMS_LOB.CREATETEMPORARY(l, TRUE); e0c_dokument(r, l); ? := l; END;");
        p.pruefe("das Suchdokument zu HAFEN: Spalten und Abschnitte als Bereiche", dok != null
                && dok.contains("<TITEL>Hafenrundfahrt in Lübeck</TITEL>") && dok.contains("<GESPROCHENER_TEXT>")
                && dok.contains("&amp; Kräne &lt;aus Backstein&gt;") && dok.contains("</SIEHE_AUCH>")
                && dok.trim().endsWith("</MEDIUM>"),
                dok == null ? "leer" : dok.length() + " Zeichen");
        if (dok != null) {
            for (String z : dok.split("\n")) {
                p.zeile("            | " + z);
            }
        }

        boolean ds = muss("Einstellung USER_DATASTORE mit der Prozedur aus dem eigenen Schema", () -> {
            try {
                einstellung("E0C_DS", "USER_DATASTORE", "PROCEDURE", "E0C_DOKUMENT", "OUTPUT_TYPE", "CLOB");
            } catch (SQLException x) {
                p.info("ohne Schemaname geht es nicht (" + kurz(x) + ") – zweiter Versuch mit MEDIADB.E0C_DOKUMENT");
                block("BEGIN ctx_ddl.drop_preference('E0C_DS'); END;");
                einstellung("E0C_DS", "USER_DATASTORE", "PROCEDURE", eins("SELECT USER FROM dual") + ".E0C_DOKUMENT",
                        "OUTPUT_TYPE", "CLOB");
            }
        });
        if (!ds) {
            return;
        }
        muss("Bereichsgruppe AUTO_SECTION_GROUP", () -> block("BEGIN ctx_ddl.create_section_group('E0C_SG_AUTO',"
                + " 'AUTO_SECTION_GROUP'); END;"));
        muss("Wortliste: Wortstamm und Ähnlichkeit auf Deutsch", () -> einstellung("E0C_WL", "BASIC_WORDLIST",
                "STEMMER", "GERMAN", "FUZZY_MATCH", "GERMAN"));
        muss("Zerlegung „ae“: Groß/klein egal, Umlaut gleich ae", () -> einstellung("E0C_LEX_AE", "BASIC_LEXER",
                "ALTERNATE_SPELLING", "GERMAN"));

        // a) Index auf der Spalte TEXT, die leer sein kann
        boolean aufText = versuch("Index auf der Spalte TEXT", () -> {
            long ms = index(IDX_TEXT, "e0c_medium", "text", GRUND + " SECTION GROUP E0C_SG_AUTO LEXER E0C_LEX_AE"
                    + WORTE);
            p.info("Index auf der Spalte TEXT (kann leer sein): " + ms + " ms · " + indexstand(IDX_TEXT));
        });
        if (aufText) {
            befund("Index auf TEXT: Medium mit Textdatei gefunden", "HAFEN", finde("text", "Lübeck"));
            String ohne = finde("text", "Förde");
            p.info("Index auf TEXT: Medium ohne Textdatei (TEXT ist NULL) gefunden: " + janein("MOEWE".equals(ohne))
                    + " – „Förde“ → " + ohne);
            weg("DROP INDEX " + IDX_TEXT + " FORCE", 1418, false);
        }

        // b) Index auf der Ankerspalte SUCH, die nie leer ist
        grundlage = muss("Index auf der Ankerspalte SUCH (nie leer) mit Suchdokument, Bereichen und deutscher"
                + " Zerlegung", () -> {
            long ms = index(IDX, "e0c_medium", "such", GRUND + " SECTION GROUP E0C_SG_AUTO LEXER E0C_LEX_AE" + WORTE);
            p.info("Index auf der Ankerspalte: " + ms + " ms · " + indexstand(IDX));
        });
        if (!grundlage) {
            return;
        }
        p.gleich("Medium mit Textdatei wird gefunden („Lübeck“)", "HAFEN", finde("such", "Lübeck"));
        p.gleich("Medium ohne Textdatei wird über Titel und Schlagworte gefunden („Förde“)", "MOEWE",
                finde("such", "Förde"));
        p.gleich("kein Fehler beim Indizieren", "0", eins("SELECT COUNT(*) FROM ctx_user_index_errors WHERE"
                + " err_index_name = ?", IDX));
    }

    // ================================================================ 3 Bereiche

    private static final List<Wunsch> BEREICHE = List.of(
            new Wunsch("Lübeck WITHIN TITEL", "HAFEN"),
            new Wunsch("Lübeck WITHIN titel", "HAFEN"),
            new Wunsch("Lübeck WITHIN ORT", "HAFEN"),
            new Wunsch("Kiel WITHIN ORT", "MOEWE"),
            new Wunsch("Kiel WITHIN TITEL", ""),
            new Wunsch("Hafen WITHIN KAPITEL", "HAFEN"),
            new Wunsch("Trave WITHIN GESPROCHENER_TEXT", "HAFEN"),
            new Wunsch("Trave WITHIN KAPITEL", ""),
            new Wunsch("Travemünde WITHIN SIEHE_AUCH", "HAFEN"),
            new Wunsch("Abfrage WITHIN SCHRITTE", "SUCHE"),
            new Wunsch("(Index AND Pflege) WITHIN KURZBESCHREIBUNG", "SUCHE"),
            new Wunsch("Kräne", "HAFEN"),
            new Wunsch("aus Backstein", "HAFEN"),
            new Wunsch("amp", ""),
            new Wunsch("KURZBESCHREIBUNG", ""),
            new Wunsch("Hafen WITHIN UNBEKANNT", ""));

    private void bereiche() throws Exception {
        p.info("AUTO_SECTION_GROUP – jeder Bereich des Suchdokuments ist von selbst da:");
        wuensche(BEREICHE, true);

        boolean basic = versuch("BASIC_SECTION_GROUP", () -> {
            StringBuilder b = new StringBuilder("BEGIN ctx_ddl.create_section_group('E0C_SG_BASIC',"
                    + " 'BASIC_SECTION_GROUP');");
            for (String z : List.of("KENNUNG", "TITEL", "SCHLAGWORTE", "ORT", "KURZBESCHREIBUNG", "KAPITEL",
                    "SCHRITTE", "GESPROCHENER_TEXT", "SIEHE_AUCH", "SUMMARY")) {
                b.append(" ctx_ddl.add_zone_section('E0C_SG_BASIC', '").append(z).append("', '").append(z)
                        .append("');");
            }
            block(b.append(" END;").toString());
            weg("DROP INDEX " + IDX + " FORCE", 1418, false);
            long ms = index(IDX, "e0c_medium", "such", GRUND + " SECTION GROUP E0C_SG_BASIC LEXER E0C_LEX_AE" + WORTE);
            p.info("BASIC_SECTION_GROUP – zehn Bereiche vorab gemeldet: " + ms + " ms · " + indexstand(IDX));
        });
        if (basic) {
            wuensche(BEREICHE, true);
        }
        weg("DROP INDEX " + IDX + " FORCE", 1418, false);
    }

    // ================================================================ 4 Zerlegung

    private static final List<Variante> VARIANTEN = List.of(
            new Variante("vorgabe", "Vorgaben der Datenbank (Zerlegung, Wortliste, Stoppwörter)", null, null, null),
            new Variante("schlicht", "BASIC_LEXER ohne Zutaten", "BASIC_LEXER", "E0C_LEX_1", "E0C_WL"),
            new Variante("ae", "Umlaut gleich ae", "BASIC_LEXER", "E0C_LEX_2", "E0C_WL", "ALTERNATE_SPELLING",
                    "GERMAN"),
            new Variante("ae+grund", "Umlaut gleich ae, dazu Grundbuchstabe (u für ü) und neue Rechtschreibung",
                    "BASIC_LEXER", "E0C_LEX_3", "E0C_WL", "ALTERNATE_SPELLING", "GERMAN", "BASE_LETTER", "YES",
                    "OVERRIDE_BASE_LETTER", "TRUE", "NEW_GERMAN_SPELLING", "YES"),
            new Variante("ae+teile", "Umlaut gleich ae, dazu zusammengesetzte Wörter zerlegt", "BASIC_LEXER",
                    "E0C_LEX_4", "E0C_WL", "ALTERNATE_SPELLING", "GERMAN", "COMPOSITE", "GERMAN"),
            new Variante("ae+teile+stamm", "wie davor, dazu der Wortstamm schon im Index", "BASIC_LEXER", "E0C_LEX_5",
                    "E0C_WL", "ALTERNATE_SPELLING", "GERMAN", "COMPOSITE", "GERMAN", "INDEX_STEMS", "GERMAN"),
            new Variante("ae+stamm", "Umlaut gleich ae, dazu der Wortstamm schon im Index", "BASIC_LEXER",
                    "E0C_LEX_6", "E0C_WL", "ALTERNATE_SPELLING", "GERMAN", "INDEX_STEMS", "GERMAN"),
            new Variante("auto", "AUTO_LEXER auf Deutsch: Umlaut gleich ae, Wortstamm im Index, zusammengesetzte"
                    + " Wörter zerlegt; Wortliste mit Wortstamm AUTO", "AUTO_LEXER", "E0C_LEX_7", "E0C_WL_AUTO",
                    "LANGUAGE", "GERMAN", "ALTERNATE_SPELLING", "GERMAN", "INDEX_STEMS", "YES",
                    "GERMAN_DECOMPOUND", "YES"),
            new Variante("auto+grund", "wie davor, dazu Grundbuchstabe (u für ü)", "AUTO_LEXER", "E0C_LEX_8",
                    "E0C_WL_AUTO", "LANGUAGE", "GERMAN", "ALTERNATE_SPELLING", "GERMAN", "INDEX_STEMS", "YES",
                    "GERMAN_DECOMPOUND", "YES", "BASE_LETTER", "YES", "OVERRIDE_BASE_LETTER", "TRUE"),
            new Variante("auto, Wortliste deutsch", "AUTO_LEXER wie „auto“, aber mit der Wortliste der anderen"
                    + " (Wortstamm GERMAN)", "AUTO_LEXER", "E0C_LEX_9", "E0C_WL", "LANGUAGE", "GERMAN",
                    "ALTERNATE_SPELLING", "GERMAN", "INDEX_STEMS", "YES", "GERMAN_DECOMPOUND", "YES"));

    private static final List<Wunsch> DEUTSCH = List.of(
            new Wunsch("Lübeck", "HAFEN"),
            new Wunsch("lübeck", "HAFEN"),
            new Wunsch("LÜBECK", "HAFEN"),
            new Wunsch("Luebeck", "HAFEN"),
            new Wunsch("Lubeck", "HAFEN"),
            new Wunsch("hafen", "HAFEN"),
            new Wunsch("Möwen", "MOEWE"),
            new Wunsch("Moewen", "MOEWE"),
            new Wunsch("Möwe", "MOEWE"),
            new Wunsch("$Möwe", "MOEWE"),
            new Wunsch("Straße", "STRASSE"),
            new Wunsch("Strasse", "STRASSE"),
            new Wunsch("Fluss", "STRASSE"),
            new Wunsch("Schifffahrt", "STRASSE"),
            new Wunsch("$fahren", "HAFEN"),
            new Wunsch("$fährt", "HAFEN"),
            new Wunsch("$Schiff", "HAFEN"),
            new Wunsch("$Index", "SUCHE"),
            new Wunsch("$Indizes", "SUCHE"),
            new Wunsch("$pflegen", "SUCHE"),
            new Wunsch("$suchen", "SUCHE"),
            new Wunsch("Rundfahrt", "HAFEN"),
            new Wunsch("$Rundfahrt", "HAFEN"),
            new Wunsch("Volltext", "SUCHE"),
            new Wunsch("$Suche", "SUCHE"),
            new Wunsch("Leuchtturm", "HAFEN"),
            new Wunsch("?Kapitan", "HAFEN"),
            new Wunsch("?Hafenrundfart", "HAFEN"),
            new Wunsch("Speich%", "HAFEN"),
            new Wunsch("%rundfahrt", "HAFEN"),
            new Wunsch("%rundfahrt%", "HAFEN"),
            new Wunsch("%volltext%", "SUCHE"),
            new Wunsch("durch den Hafen", "HAFEN"),
            new Wunsch("Der Kapitän erklärt die alten Speicher", "HAFEN"),
            new Wunsch("$searching", "ENGLISH"),
            new Wunsch("$indexes", "ENGLISH"));

    private void zerlegung() throws Exception {
        p.info(DEUTSCH.size() + " Wünsche je Einstellung; „mehr“ heißt gefunden und noch etwas dazu, „fehlt“ nicht"
                + " gefunden. Wortliste und leere Stoppwortliste sind außer bei „vorgabe“ immer dieselben.");
        versuch("Wortliste mit Wortstamm AUTO (für den AUTO_LEXER)", () -> einstellung("E0C_WL_AUTO",
                "BASIC_WORDLIST", "STEMMER", "AUTO", "FUZZY_MATCH", "GERMAN"));
        String beste = null;
        String besteWorte = WORTE;
        int besteZahl = -1;
        for (Variante var : VARIANTEN) {
            weg("DROP INDEX " + IDX + " FORCE", 1418, false);
            List<String> nicht = new ArrayList<>();
            try {
                if (var.lexer() != null) {
                    nicht = einstellung(var.lexer(), var.typ(), var.attribute());
                }
                long ms = index(IDX, "e0c_medium", "such", GRUND + " SECTION GROUP E0C_SG_AUTO" + (var.lexer() == null
                        ? "" : " LEXER " + var.lexer() + worte(var.wortliste())));
                p.info("„" + var.kurz() + "“ – " + var.text() + ": " + ms + " ms · " + indexstand(IDX)
                        + (nicht.isEmpty() ? "" : " · NICHT gesetzt: " + nicht));
            } catch (SQLException x) {
                p.info("„" + var.kurz() + "“ – " + var.text() + ": geht nicht – " + kurz(x));
                continue;
            }
            int[] z = wuensche(DEUTSCH, false);
            if (var.lexer() != null && nicht.isEmpty() && z[0] + z[1] > besteZahl) {
                besteZahl = z[0] + z[1];
                beste = var.kurz();
                besterLexer = var.lexer();
                besteWorte = worte(var.wortliste());
            }
        }
        p.info("Die meisten Wünsche erfüllt „" + beste + "“ (" + besteZahl + " von " + DEUTSCH.size()
                + "; bei Gleichstand die einfachere). Mit ihr laufen die Abschnitte 5 bis 8.");
        weg("DROP INDEX " + IDX + " FORCE", 1418, false);
        besteWortliste = besteWorte;
        long ms = index(IDX, "e0c_medium", "such", GRUND + " SECTION GROUP E0C_SG_AUTO LEXER " + besterLexer
                + besteWortliste + BEIM_COMMIT);
        p.pruefe("Index mit der gewählten Zerlegung und SYNC (ON COMMIT)", true, ms + " ms · " + indexstand(IDX));
        versuch("Token", () -> p.info("Token im Index: " + eins("SELECT COUNT(*) FROM dr$e0c_medium_tx$i")
                + " · darunter mit „FAHR“: " + leer(verbinde(zeilen("SELECT token_text FROM (SELECT DISTINCT"
                + " token_text FROM dr$e0c_medium_tx$i WHERE UPPER(token_text) LIKE '%FAHR%' ORDER BY 1) WHERE ROWNUM"
                + " <= 40"), " "))));
    }

    // ================================================================ 5 Nachführen

    private void nachfuehren() throws Exception {
        aendere("INSERT INTO e0c_medium (medium_id, kennung, titel) VALUES (50, 'NEU', 'Zeesboot unter Segeln')");
        String wartend = wartend(IDX);
        long t0 = System.nanoTime();
        c.commit();
        long ms = ms(t0);
        befund("neu angelegt, Commit: sofort gefunden (vor dem Commit wartend: " + wartend + ", Commit " + ms + " ms)",
                "NEU", finde("such", "Zeesboot"));

        aendere("UPDATE e0c_medium SET titel = 'Krabbenkutter vor Büsum' WHERE medium_id = 50");
        wartend = wartend(IDX);
        c.commit();
        String neu = finde("such", "Krabbenkutter");
        p.info("ohne Trigger nur den Titel geändert: neuer Titel gefunden: " + janein("NEU".equals(neu))
                + " · alter Titel noch gefunden: " + janein("NEU".equals(finde("such", "Zeesboot")))
                + " · vor dem Commit wartend: " + wartend + " (erwartet: der Index merkt davon nichts)");

        aendere("UPDATE e0c_medium SET titel = 'Tonnenleger auf der Elbe', such = such WHERE medium_id = 50");
        wartend = wartend(IDX);
        c.commit();
        befund("ohne Trigger, aber die Anweisung setzt SUCH = SUCH mit (vor dem Commit wartend: " + wartend + ")",
                "NEU", finde("such", "Tonnenleger"));

        try {
            tu("""
                    CREATE OR REPLACE TRIGGER e0c_medium_tr
                      BEFORE UPDATE OF kennung, titel, text ON e0c_medium FOR EACH ROW
                    BEGIN
                      NULL;
                    END;""");
            p.info("Trigger mit dem CLOB in der Liste (UPDATE OF … text): geht");
        } catch (SQLException x) {
            p.info("Trigger mit dem CLOB in der Liste (UPDATE OF … text): geht nicht – " + kurz(x) + " · die Trigger"
                    + " unten feuern deshalb bei jeder Änderung der Zeile");
        }
        tu("""
                CREATE OR REPLACE TRIGGER e0c_medium_tr
                  BEFORE UPDATE ON e0c_medium FOR EACH ROW
                BEGIN
                  :NEW.such := :NEW.such;
                END;""");
        aendere("UPDATE e0c_medium SET titel = 'Feuerschiff Elbe 1' WHERE medium_id = 50");
        wartend = wartend(IDX);
        c.commit();
        befund("Trigger weist SUCH sich selbst zu (vor dem Commit wartend: " + wartend + ")", "NEU",
                finde("such", "Feuerschiff"));

        tu("""
                CREATE OR REPLACE TRIGGER e0c_medium_tr
                  BEFORE UPDATE ON e0c_medium FOR EACH ROW
                BEGIN
                  :NEW.such := CASE :OLD.such WHEN 'X' THEN 'Y' ELSE 'X' END;
                END;""");
        aendere("UPDATE e0c_medium SET titel = 'Lotsenboot vor Cuxhaven' WHERE medium_id = 50");
        wartend = wartend(IDX);
        c.commit();
        befund("Trigger wechselt SUCH zwischen X und Y (vor dem Commit wartend: " + wartend + ")", "NEU",
                finde("such", "Lotsenboot"));
        befund("der Titel davor ist aus dem Index verschwunden", "", finde("such", "Feuerschiff"));

        try (PreparedStatement ps = c.prepareStatement("UPDATE e0c_medium SET text = ? WHERE medium_id = 50")) {
            ps.setString(1, "== KURZBESCHREIBUNG ==\nEin Seenotkreuzer läuft aus.\n");
            ps.executeUpdate();
        }
        c.commit();
        befund("mit Trigger nur den Text (CLOB) geändert", "NEU", finde("such", "Seenotkreuzer WITHIN"
                + " KURZBESCHREIBUNG"));

        aendere("UPDATE e0c_medium SET schlagworte = 'Rettungsring' WHERE medium_id = 50");
        String vor = wartend(IDX);
        c.rollback();
        befund("Rollback: nichts wartet mehr (davor wartend: " + vor + ")", "0", wartend(IDX));
        befund("Rollback: das verworfene Schlagwort ist nicht im Index", "", finde("such", "Rettungsring"));

        aendere("DELETE FROM e0c_medium WHERE medium_id = 50");
        c.commit();
        befund("gelöscht, Commit: nicht mehr gefunden", "", finde("such", "Lotsenboot"));

        versuch("von Hand abgleichen (CTX_DDL.SYNC_INDEX über die Rolle, im anonymen Block)", () -> {
            long a = System.nanoTime();
            block("BEGIN ctx_ddl.sync_index('" + IDX + "'); END;");
            p.info("von Hand abgleichen (CTX_DDL.SYNC_INDEX über die Rolle, im anonymen Block): geht · " + ms(a)
                    + " ms");
        });
        versuch("optimieren (CTX_DDL.OPTIMIZE_INDEX, FULL)", () -> {
            long a = System.nanoTime();
            block("BEGIN ctx_ddl.optimize_index('" + IDX + "', 'FULL'); END;");
            p.info("optimieren (CTX_DDL.OPTIMIZE_INDEX, FULL): geht · " + ms(a) + " ms · " + indexstand(IDX));
        });
        versuch("neu aufbauen (ALTER INDEX … REBUILD)", () -> {
            long a = System.nanoTime();
            tu("ALTER INDEX " + IDX + " REBUILD");
            p.info("neu aufbauen (ALTER INDEX … REBUILD): geht · " + ms(a) + " ms · " + indexstand(IDX));
        });
        befund("nach dem Neuaufbau wird weiter gefunden", "HAFEN", finde("such", "Lübeck"));
        p.info("Fehler beim Indizieren bis hierher: " + eins("SELECT COUNT(*) FROM ctx_user_index_errors WHERE"
                + " err_index_name = ?", IDX) + leer2(eins("SELECT MIN(SUBSTR(err_text, 1, 200)) FROM"
                + " ctx_user_index_errors WHERE err_index_name = ?", IDX)));
    }

    // ================================================================ 6 Marken

    private void marken() throws Exception {
        boolean da = muss("zweiter Index auf dem Text der Marken, gleiche Zerlegung, SYNC (ON COMMIT)", () -> {
            long ms = index(IDX_MARKE, "e0c_marke", "text", "LEXER " + besterLexer + besteWortliste + BEIM_COMMIT);
            p.info("Index auf den Marken: " + ms + " ms · " + indexstand(IDX_MARKE));
        });
        if (!da) {
            return;
        }
        befund("Marken zu „$fahren“ mit Sekunde", "HAFEN 5000, HAFEN 95000", findeMarken("$fahren"));
        befund("Marken zu „Index“", "SUCHE 10000", findeMarken("Index"));
        befund("Marken zu „$suchen“", "SUCHE 30000", findeMarken("$suchen"));
        befund("Marken zu „Kräne“ (Sonderzeichen im Text der Marke)", "HAFEN 50000", findeMarken("Kräne"));
        if (probedaten) {
            long t0 = System.nanoTime();
            String n = eins("SELECT COUNT(*) || ' Marken in ' || COUNT(DISTINCT medium_id) || ' Medien' FROM e0c_marke"
                    + " WHERE CONTAINS(text, ?) > 0 AND medium_id >= 1000", "$Index");
            p.info("Probedaten: „$Index“ trifft " + n + " · " + ms(t0) + " ms");
        }

        aendere("INSERT INTO e0c_medium (medium_id, kennung, titel) VALUES (60, 'WEG', 'Seezeichen')");
        aendere("INSERT INTO e0c_marke (marke_id, medium_id, art, ab_ms, text) VALUES (9000, 60, 'TEXT', 7000,"
                + " 'Bojen und Baken weisen den Weg.')");
        c.commit();
        befund("neue Marke, Commit: sofort gefunden", "WEG 7000", findeMarken("Baken"));
        aendere("DELETE FROM e0c_medium WHERE medium_id = 60");
        c.commit();
        befund("Medium gelöscht (Marken fallen über den Fremdschlüssel mit): Marke nicht mehr gefunden", "",
                findeMarken("Baken"));

        // Wie E2 fragen könnte: Medien und ihre Marken in einer Anweisung oder in zweien
        String eineAnweisung = "SELECT m.kennung || ' ' || (SELECT COUNT(*) FROM e0c_marke k WHERE k.medium_id ="
                + " m.medium_id AND CONTAINS(k.text, ?, 2) > 0) FROM e0c_medium m WHERE CONTAINS(m.such, ?, 1) > 0"
                + " AND m.medium_id < 100 ORDER BY SCORE(1) DESC, m.kennung";
        try {
            p.info("Medien und Zahl ihrer Marken in einer Anweisung (CONTAINS in der Unterabfrage): geht – "
                    + leer(verbinde(zeilen(eineAnweisung, "$fahren", "$fahren"), ", ")));
        } catch (SQLException x) {
            p.info("Medien und Zahl ihrer Marken in einer Anweisung (CONTAINS in der Unterabfrage): geht nicht – "
                    + kurz(x));
        }
        String verbund = "SELECT m.kennung || ' ' || k.ab_ms || ' (' || SCORE(1) || '/' || SCORE(2) || ')' FROM"
                + " e0c_medium m JOIN e0c_marke k ON k.medium_id = m.medium_id WHERE CONTAINS(m.such, ?, 1) > 0 AND"
                + " CONTAINS(k.text, ?, 2) > 0 AND m.medium_id < 100 ORDER BY m.kennung, k.ab_ms";
        try {
            p.info("Verbund aus beiden Indizes mit zwei Bewertungen: geht – " + leer(verbinde(zeilen(verbund,
                    "$fahren", "$fahren"), ", ")));
        } catch (SQLException x) {
            p.info("Verbund aus beiden Indizes mit zwei Bewertungen: geht nicht – " + kurz(x));
        }
    }

    // ================================================================ 7 Abfragen und Textausschnitt

    private static final String UMSCHREIBEN = "<progression>"
            + "<seq><rewrite>transform((TOKENS, \"{\", \"}\", \" \"))</rewrite></seq>"
            + "<seq><rewrite>transform((TOKENS, \"{\", \"}\", \" AND \"))</rewrite></seq>"
            + "<seq><rewrite>transform((TOKENS, \"${\", \"}\", \" AND \"))</rewrite></seq>"
            + "<seq><rewrite>transform((TOKENS, \"?{\", \"}\", \" AND \"))</rewrite></seq>"
            + "<seq><rewrite>transform((TOKENS, \"${\", \"}\", \" OR \"))</rewrite></seq>"
            + "</progression>";

    private void abfragen() throws Exception {
        p.info("Stufenfolge, von Oracle Text umgeschrieben (Wortfolge → alle Worte → Wortstamm → ähnlich → eines"
                + " der Worte); hinter der Kennung die Bewertung:");
        for (String worte : List.of("durch den Hafen", "Hafen Lübeck", "Schiffe fahren Hafen", "Index pflegen",
                "Hafen Index", "Kapitan Speicher")) {
            p.zeile("            " + worte + " → " + findeBewertet("<query><textquery grammar=\"CONTEXT\">" + worte
                    + UMSCHREIBEN + "</textquery><score datatype=\"INTEGER\"/></query>"));
        }
        p.info("Stufenfolge, vom Studio ausgeschrieben (so lassen sich Bereich, Ausschluss und Wortfolge in"
                + " Anführungszeichen einbauen):");
        Map<String, String> eigene = new LinkedHashMap<>();
        eigene.put("Hafen Lübeck", "<seq>{Hafen} {Lübeck}</seq><seq>{Hafen} AND {Lübeck}</seq><seq>${Hafen} AND"
                + " ${Lübeck}</seq><seq>?{Hafen} AND ?{Lübeck}</seq><seq>${Hafen} OR ${Lübeck}</seq>");
        eigene.put("Index pflegen", "<seq>{Index} {pflegen}</seq><seq>{Index} AND {pflegen}</seq><seq>${Index} AND"
                + " ${pflegen}</seq><seq>?{Index} AND ?{pflegen}</seq><seq>${Index} OR ${pflegen}</seq>");
        eigene.put("Hafenrundfahrt Lübeck, nur im Titel", "<seq>({Hafenrundfahrt} {Lübeck}) WITHIN TITEL</seq><seq>"
                + "({Hafenrundfahrt} AND {Lübeck}) WITHIN TITEL</seq><seq>(${Hafenrundfahrt} AND ${Lübeck}) WITHIN"
                + " TITEL</seq>");
        eigene.put("Hafen Lübeck, nur im Titel (Hafen steht dort nur in „Hafenrundfahrt“)", "<seq>({Hafen} AND"
                + " {Lübeck}) WITHIN TITEL</seq><seq>(%Hafen% AND {Lübeck}) WITHIN TITEL</seq>");
        eigene.put("Rundfahrt Lübeck, letzte Stufe mit Wortteil", "<seq>{Rundfahrt} AND {Lübeck}</seq><seq>"
                + "${Rundfahrt} AND ${Lübeck}</seq><seq>%Rundfahrt% AND ${Lübeck}</seq>");
        eigene.put("Index Hafen, ohne Lübeck", "<seq>({Index} AND {Hafen}) NOT {Lübeck}</seq><seq>(${Index} OR"
                + " ${Hafen}) NOT {Lübeck}</seq>");
        eigene.put("Speicher & Kräne, Sonderzeichen als &amp; geschrieben", "<seq>{Speicher &amp; Kräne}</seq>");
        eigene.put("Speicher & Kräne, Sonderzeichen roh", "<seq>{Speicher & Kräne}</seq>");
        eigene.put("Speicher Kräne, Sonderzeichen vom Studio entfernt", "<seq>{Speicher Kräne}</seq>");
        eigene.put("Kräne <aus, als &lt; geschrieben", "<seq>{Kräne} AND {&lt;aus}</seq>");
        eigene.put("Kräne aus, Sonderzeichen vom Studio entfernt", "<seq>{Kräne} AND {aus}</seq>");
        for (Map.Entry<String, String> e : eigene.entrySet()) {
            p.zeile("            " + e.getKey() + " → " + findeBewertet("<query><textquery grammar=\"CONTEXT\">"
                    + "<progression>" + e.getValue() + "</progression></textquery><score datatype=\"INTEGER\"/>"
                    + "</query>"));
        }

        p.info("Eingaben, wie sie jemand tippt – roh an CONTAINS und in geschweiften Klammern:");
        for (String roh : List.of("C++", "a-b", "50%", "Müller & Söhne", "Hafen AND", "Hafen-Lübeck",
                "Hafen,Lübeck", "\"Hafen\"", "near", "within", "(Hafen", "Hafen?", "$", "{Hafen}")) {
            String geklammert = "{" + roh.replace("{", " ").replace("}", " ").trim() + "}";
            p.zeile("            " + roh + " → roh: " + knapp(finde("such", roh)) + " · " + geklammert + ": "
                    + knapp(finde("such", geklammert)));
        }

        p.info("Textausschnitt (CTX_DOC.SNIPPET) am Medium HAFEN, Schlüssel ist der Primärschlüssel; Zeilenenden"
                + " stehen hier als ⏎:");
        ausschnitt("SQL, ohne Zutaten, „Kapitän“", () -> eins("SELECT ctx_doc.snippet(?, '1', ?) FROM dual", IDX,
                "Kapitän"));
        ausschnitt("SQL, eigene Marken [[ ]], „$fahren“", () -> eins("SELECT ctx_doc.snippet(?, '1', ?, '[[', ']]')"
                + " FROM dual", IDX, "$fahren"));
        ausschnitt("SQL, „Trave WITHIN GESPROCHENER_TEXT“", () -> eins("SELECT ctx_doc.snippet(?, '1', ?, '[[',"
                + " ']]') FROM dual", IDX, "Trave WITHIN GESPROCHENER_TEXT"));
        ausschnitt("SQL, „Kräne“ (Sonderzeichen im Text)", () -> eins("SELECT ctx_doc.snippet(?, '1', ?, '[[',"
                + " ']]') FROM dual", IDX, "Kräne"));
        ausschnitt("SQL, mit der Stufenfolge als Abfrage", () -> eins("SELECT ctx_doc.snippet(?, '1', ?, '[[',"
                + " ']]') FROM dual", IDX, "<query><textquery grammar=\"CONTEXT\">Schiffe fahren Hafen" + UMSCHREIBEN
                + "</textquery></query>"));
        ausschnitt("SQL, benannte Angaben: eigene Marken, eigener Trenner", () -> eins("SELECT"
                + " ctx_doc.snippet(index_name => ?, textkey => '1', text_query => ?, starttag => '[[', endtag =>"
                + " ']]', separator => ' … ') FROM dual", IDX, "Kräne OR Kapitän"));
        ausschnitt("SQL, benannte Angaben, dazu radius und max_length", () -> eins("SELECT"
                + " ctx_doc.snippet(index_name => ?, textkey => '1', text_query => ?, starttag => '[[', endtag =>"
                + " ']]', separator => ' … ', radius => 30, max_length => 120) FROM dual", IDX, "Kräne OR Kapitän"));
        ausschnitt("SQL, Abfrage aus Wortstämmen, wie das Studio sie für den Ausschnitt bauen würde", () -> eins(
                "SELECT ctx_doc.snippet(?, '1', ?, '[[', ']]') FROM dual", IDX, "${Schiffe} OR ${fahren} OR"
                + " ${Hafen}"));
        ausschnitt("PL/SQL, ohne Übersetzung der Sonderzeichen, eigener Trenner", () -> aufrufClob("BEGIN ? :="
                + " ctx_doc.snippet(index_name => '" + IDX + "', textkey => '1', text_query => 'Kräne OR Kapitän',"
                + " starttag => '[[', endtag => ']]', entity_translation => FALSE, separator => ' … '); END;"));
        ausschnitt("PL/SQL, mit radius und max_length", () -> aufrufClob("BEGIN ? := ctx_doc.snippet(index_name =>"
                + " '" + IDX + "', textkey => '1', text_query => 'Kräne OR Kapitän', starttag => '[[', endtag =>"
                + " ']]', entity_translation => FALSE, separator => ' … ', radius => 30, max_length => 120); END;"));
        ausschnitt("Medium ohne Textdatei (MOEWE), „Förde“", () -> eins("SELECT ctx_doc.snippet(?, '3', ?, '[[',"
                + " ']]') FROM dual", IDX, "Förde"));
        ausschnitt("Schlüssel ROWID statt Primärschlüssel", () -> aufrufClob("DECLARE r VARCHAR2(30); BEGIN SELECT"
                + " ROWIDTOCHAR(ROWID) INTO r FROM e0c_medium WHERE medium_id = 1; ctx_doc.set_key_type('ROWID'); ?"
                + " := ctx_doc.snippet('" + IDX + "', r, 'Kapitän', '[[', ']]'); ctx_doc.set_key_type("
                + "'PRIMARY_KEY'); END;"));
        try {
            block("BEGIN ctx_doc.set_key_type('PRIMARY_KEY'); END;");
        } catch (SQLException ignoriert) {
            // nur zur Sicherheit zurückgestellt
        }
        if (probedaten) {
            for (String q : List.of("Index", "$Thesaurus", "Query-Labor")) {
                String abfrage = q.contains("-") ? "{" + q + "}" : q;
                long t0 = System.nanoTime();
                try {
                    String n = eins("SELECT COUNT(*) || ' Treffer, Ausschnitte zusammen ' || NVL(SUM(LENGTH(a)), 0)"
                            + " || ' Zeichen' FROM (SELECT ctx_doc.snippet('" + IDX + "', TO_CHAR(medium_id), ?,"
                            + " '[[', ']]') a FROM e0c_medium WHERE CONTAINS(such, ?, 1) > 0 AND medium_id >= 1000)",
                            abfrage, abfrage);
                    p.info("Probedaten: Trefferliste mit Ausschnitt in einer Anweisung, „" + abfrage + "“: " + n
                            + " · " + ms(t0) + " ms");
                } catch (SQLException x) {
                    p.info("Probedaten: Trefferliste mit Ausschnitt in einer Anweisung, „" + abfrage + "“: geht"
                            + " nicht – " + kurz(x));
                }
            }
            ausschnitt("Probedaten: der beste Treffer zu „Index“", () -> eins("SELECT kennung || ': ' || a FROM"
                    + " (SELECT kennung, ctx_doc.snippet('" + IDX + "', TO_CHAR(medium_id), 'Index', '[[', ']]') a"
                    + " FROM e0c_medium WHERE CONTAINS(such, 'Index', 1) > 0 AND medium_id >= 1000 ORDER BY SCORE(1)"
                    + " DESC, kennung) WHERE ROWNUM = 1"));
        }
    }

    // ================================================================ 8 Rechte

    private void rechte() throws Exception {
        tu("CREATE OR REPLACE PROCEDURE e0c_recht_s AUTHID DEFINER IS BEGIN ctx_ddl.sync_index('" + IDX + "');"
                + " END;");
        String st = status("E0C_RECHT_S");
        p.info("Prozedur mit festem Aufruf von CTX_DDL (Rechte des Besitzers): " + st + ("VALID".equals(st)
                ? " – das direkte Recht ist schon da" : " – " + fehlertext("E0C_RECHT_S")
                + " · erwartet, solange CTXAPP nur als Rolle da ist"));
        tu("CREATE OR REPLACE PROCEDURE e0c_recht_d AUTHID DEFINER IS BEGIN EXECUTE IMMEDIATE 'BEGIN"
                + " ctx_ddl.sync_index(''" + IDX + "''); END;'; END;");
        ruf("Rechte des Besitzers, Aufruf zur Laufzeit zusammengesetzt", "BEGIN e0c_recht_d; END;");
        tu("CREATE OR REPLACE PROCEDURE e0c_recht_a AUTHID CURRENT_USER IS BEGIN EXECUTE IMMEDIATE 'BEGIN"
                + " ctx_ddl.sync_index(''" + IDX + "''); END;'; END;");
        ruf("Rechte des Aufrufers, Aufruf zur Laufzeit zusammengesetzt (Ausweg B aus Entscheidung 7)",
                "BEGIN e0c_recht_a; END;");
        tu("CREATE OR REPLACE PROCEDURE e0c_recht_i AUTHID DEFINER IS BEGIN EXECUTE IMMEDIATE 'CREATE INDEX"
                + " e0c_medium_t2 ON e0c_medium (titel) INDEXTYPE IS CTXSYS.CONTEXT'; END;");
        ruf("Rechte des Besitzers: CREATE INDEX … INDEXTYPE IS CTXSYS.CONTEXT mit den Vorgaben, ohne CTX_DDL",
                "BEGIN e0c_recht_i; END;");
        weg("DROP INDEX e0c_medium_t2 FORCE", 1418, true);
        tu("CREATE OR REPLACE PROCEDURE e0c_recht_p AUTHID DEFINER IS BEGIN EXECUTE IMMEDIATE 'CREATE INDEX"
                + " e0c_medium_t2 ON e0c_medium (titel) INDEXTYPE IS CTXSYS.CONTEXT PARAMETERS (''LEXER "
                + besterLexer + besteWortliste + BEIM_COMMIT + "'')'; END;");
        ruf("Rechte des Besitzers: CREATE INDEX mit fertigen eigenen Einstellungen und SYNC (ON COMMIT)",
                "BEGIN e0c_recht_p; END;");
        weg("DROP INDEX e0c_medium_t2 FORCE", 1418, true);
        tu("CREATE OR REPLACE PROCEDURE e0c_recht_x AUTHID DEFINER IS l VARCHAR2(4000); BEGIN l :="
                + " ctx_doc.snippet('" + IDX + "', '1', 'Hafen'); END;");
        String sx = status("E0C_RECHT_X");
        p.info("Prozedur mit festem Aufruf von CTX_DOC.SNIPPET (Rechte des Besitzers): " + sx + ("VALID".equals(sx)
                ? "" : " – " + fehlertext("E0C_RECHT_X")));
        try {
            befund("zu einer ROWID die Tabelle finden (eine Prozedur für alle Mediatabellen wäre damit möglich)",
                    "E0C_MEDIUM", eins("SELECT o.object_name FROM user_objects o WHERE o.object_type = 'TABLE' AND"
                    + " o.data_object_id = (SELECT DBMS_ROWID.ROWID_OBJECT(ROWID) FROM e0c_medium WHERE medium_id ="
                    + " 1)"));
        } catch (SQLException x) {
            p.info("zu einer ROWID die Tabelle finden: geht nicht – " + kurz(x));
        }
        p.info("Für Entscheidung 7 A fehlt als Nachweis nur noch, dass SYSTEM das Recht geben kann: GRANT EXECUTE ON"
                + " ctxsys.ctx_ddl TO mediadb – das probiert der Nachtrag zu E1, nicht dieser Lauf.");
    }

    // ================================================================ 9 ORDX

    private void ordx() throws Exception {
        try {
            p.info("ORDX " + eins("SELECT ordx.ordx_info.version FROM dual") + " · Engine in der Datenbank "
                    + eins("SELECT ordx.ordx_info.engine_version FROM dual") + " · Engine im Studio"
                    + " (lib/ORDX_Engine.jar) " + ENGINE_IM_STUDIO);
            ordxDa = true;
        } catch (SQLException x) {
            p.info("ORDX ist für MEDIADB nicht erreichbar – Abschnitt übersprungen: " + kurz(x));
            return;
        }
        versuch("Rechte", () -> p.info("Rechte von MEDIADB auf ORDX: " + leer(verbinde(zeilen("SELECT privilege ||"
                + " ' auf ' || LISTAGG(table_name, ', ') WITHIN GROUP (ORDER BY table_name) FROM user_tab_privs WHERE"
                + " owner = 'ORDX' AND grantee = USER GROUP BY privilege ORDER BY privilege"), " · "))));
        versuch("Schnittstelle", this::schnittstelle);

        tu("CREATE OR REPLACE PROCEDURE e0c_ordx(p_b IN BLOB, p_name IN VARCHAR2, p_j OUT CLOB) AUTHID DEFINER IS"
                + " BEGIN p_j := ordx.ordx_format.analysieren(p_b, p_name, '" + STRUKTUR + "'); END;");
        String st = status("E0C_ORDX");
        p.info("Prozedur in MEDIADB mit festem Aufruf von ORDX_FORMAT.ANALYSIEREN(BLOB, Name, Optionen): " + st
                + ("VALID".equals(st) ? " – ein Paket von MEDIADB darf ORDX also selbst aufrufen" : " – "
                + fehlertext("E0C_ORDX")));

        if (!probedaten) {
            p.info("Ohne ERKLAERVIDEO gibt es keine Fassungen zum Ausprobieren – Aufrufe übersprungen.");
            return;
        }
        List<String[]> bilder = zeilen("SELECT fassung_id, kennung, bezeichnung, dateiname, bytes FROM (SELECT"
                + " f.fassung_id, m.kennung, f.bezeichnung, f.dateiname, f.bytes FROM erklaervideo_fassung f JOIN"
                + " erklaervideo m ON m.medium_id = f.medium_id WHERE f.speicherart = 'BLOB' ORDER BY m.kennung,"
                + " f.fassung_id) WHERE ROWNUM <= 3");
        p.info("Eingelagerte Fassungen (BLOB), ORDX in der Datenbank mit „" + STRUKTUR + "“:");
        for (String[] b : bilder) {
            String wer = b[1] + " „" + b[2] + "“ " + b[3] + " (" + b[4] + " Byte)";
            long id = Long.parseLong(b[0]);
            String db = ordxAufruf(wer + " – BLOB, Name, Optionen", "DECLARE l_b BLOB; l_j CLOB; BEGIN SELECT inhalt"
                    + " INTO l_b FROM erklaervideo_fassung WHERE fassung_id = ?; l_j :="
                    + " ordx.ordx_format.analysieren(l_b, ?, ?); ? := l_j; END;", id, b[3], STRUKTUR);
            if (db != null) {
                vergleich(wer, db, hole(false, id), b[3]);
            }
        }
        String voll = bilder.isEmpty() ? null : bilder.get(0)[0];
        if (voll != null) {
            ordxAufruf("dieselbe erste Fassung mit „tiefe=voll; pruefsumme=ja“", "DECLARE l_b BLOB; l_j CLOB; BEGIN"
                    + " SELECT inhalt INTO l_b FROM erklaervideo_fassung WHERE fassung_id = ?; l_j :="
                    + " ordx.ordx_format.analysieren(l_b, ?, ?); ? := l_j; END;", Long.parseLong(voll),
                    bilder.get(0)[3], "tiefe=voll; pruefsumme=ja");
            if ("VALID".equals(st)) {
                ordxAufruf("dieselbe erste Fassung über die Prozedur in MEDIADB", "DECLARE l_b BLOB; l_j CLOB; BEGIN"
                        + " SELECT inhalt INTO l_b FROM erklaervideo_fassung WHERE fassung_id = ?; e0c_ordx(l_b, ?,"
                        + " l_j); IF ? IS NULL THEN NULL; END IF; ? := l_j; END;", Long.parseLong(voll),
                        bilder.get(0)[3], STRUKTUR);
            }
        }

        List<String[]> filme = zeilen("SELECT fassung_id, kennung, bezeichnung, datei, bytes FROM (SELECT"
                + " f.fassung_id, m.kennung, f.bezeichnung, f.datei, f.bytes, ROW_NUMBER() OVER (ORDER BY f.bytes,"
                + " f.fassung_id) k, COUNT(*) OVER () n FROM erklaervideo_fassung f JOIN erklaervideo m ON"
                + " m.medium_id = f.medium_id WHERE f.speicherart = 'BFILE') WHERE k = 1 OR k = n ORDER BY bytes");
        p.info("Verweise (BFILE): die kleinste und die größte Datei – drei Wege in der Datenbank, die kleinste dazu"
                + " im Studio:");
        boolean verglichen = false;
        for (String[] f : filme) {
            String wer = f[1] + " „" + f[2] + "“ " + f[3] + " (" + mb(f[4]) + ")";
            long id = Long.parseLong(f[0]);
            String erste = null;
            String a1 = ordxAufruf(wer + " – a) BFILE, Name, Optionen", "DECLARE l_f BFILE; l_j CLOB; BEGIN SELECT"
                    + " zeiger INTO l_f FROM erklaervideo_fassung_v WHERE fassung_id = ?; l_j :="
                    + " ordx.ordx_format.analysieren(l_f, ?, ?); ? := l_j; END;", id, f[3], STRUKTUR);
            erste = a1;
            String a2 = ordxAufruf(wer + " – b) ORDSource auf die Datei, Optionen", "DECLARE o ORDSYS.ORDSource; l_j"
                    + " CLOB; l_v VARCHAR2(128); l_d VARCHAR2(255); BEGIN SELECT verzeichnis, datei INTO l_v, l_d"
                    + " FROM erklaervideo_fassung_v WHERE fassung_id = ?; o := ORDSYS.ORDSource(EMPTY_BLOB(),"
                    + " 'FILE', l_v, l_d, SYSDATE, 0); IF ? IS NULL THEN NULL; END IF; l_j :="
                    + " ordx.ordx_format.analysieren(o, ?); ? := l_j; END;", id, f[3], STRUKTUR);
            erste = erste == null ? a2 : erste;
            String a3 = ordxAufruf(wer + " – c) Datei in einen flüchtigen BLOB geladen, dann BLOB, Name, Optionen",
                    "DECLARE l_f BFILE; l_b BLOB; l_j CLOB; l_z INTEGER := 1; l_q INTEGER := 1; BEGIN SELECT zeiger"
                    + " INTO l_f FROM erklaervideo_fassung_v WHERE fassung_id = ?; DBMS_LOB.CREATETEMPORARY(l_b,"
                    + " TRUE, DBMS_LOB.CALL); DBMS_LOB.FILEOPEN(l_f, DBMS_LOB.FILE_READONLY);"
                    + " DBMS_LOB.LOADBLOBFROMFILE(l_b, l_f, DBMS_LOB.LOBMAXSIZE, l_z, l_q); DBMS_LOB.FILECLOSE(l_f);"
                    + " l_j := ordx.ordx_format.analysieren(l_b, ?, ?); DBMS_LOB.FREETEMPORARY(l_b); ? := l_j; END;",
                    id, f[3], STRUKTUR);
            erste = erste == null ? a3 : erste;
            if (erste != null && !verglichen) {
                verglichen = true;
                long t0 = System.nanoTime();
                byte[] d = hole(true, id);
                p.zeile("            d) im Studio: Datei über die Verbindung geholt in " + ms(t0) + " ms");
                vergleich(wer, erste, d, f[3]);
            }
        }
        try {
            c.rollback();
        } catch (SQLException ignoriert) {
            // nichts offen
        }
    }

    /** Holt eine Fassung über die Sitzung des Studios; {@code null} mit einer Zeile im Protokoll, wenn es nicht geht. */
    private byte[] hole(boolean verweis, long id) {
        try {
            return verweis
                    ? v.s.jetzt("Datei lesen", a -> a.bfile("SELECT zeiger FROM erklaervideo_fassung_v WHERE fassung_id"
                            + " = ?", (in, n) -> in.readAllBytes(), id))
                    : v.s.jetzt("Fassung lesen", a -> a.blob("SELECT inhalt FROM erklaervideo_fassung WHERE fassung_id"
                            + " = ?", (in, n) -> in.readAllBytes(), id));
        } catch (Throwable t) {
            p.zeile("            im Studio: Lesen geht nicht – " + kurz(t));
            return null;
        }
    }

    /** Liest die Unterprogramme aller ORDX-Pakete und schreibt sie auf. */
    private void schnittstelle() throws Exception {
        Map<String, StringBuilder> alle = new LinkedHashMap<>();
        Map<String, String> rueck = new LinkedHashMap<>();
        try (PreparedStatement ps = c.prepareStatement("SELECT p.object_name, p.procedure_name, NVL(p.overload, '0'),"
                + " a.position, a.argument_name, a.data_type, a.in_out, a.type_owner, a.type_name FROM all_procedures"
                + " p LEFT JOIN all_arguments a ON a.owner = p.owner AND a.package_name = p.object_name AND"
                + " a.object_name = p.procedure_name AND NVL(a.overload, '0') = NVL(p.overload, '0') AND"
                + " a.data_level = 0 WHERE p.owner = 'ORDX' AND p.procedure_name IS NOT NULL ORDER BY p.object_name,"
                + " p.subprogram_id, a.position"); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                String schluessel = rs.getString(1) + "." + rs.getString(2) + "#" + rs.getString(3);
                StringBuilder b = alle.computeIfAbsent(schluessel, k -> new StringBuilder());
                String typ = rs.getString(6);
                if (typ == null) {
                    continue;
                }
                if (rs.getString(9) != null) {
                    typ = (rs.getString(8) == null ? "" : rs.getString(8) + ".") + rs.getString(9);
                }
                if (rs.getInt(4) == 0) {
                    rueck.put(schluessel, typ);
                } else {
                    String richtung = rs.getString(7);
                    b.append(b.length() == 0 ? "" : ", ").append(rs.getString(5)).append(' ')
                            .append("IN".equals(richtung) ? "" : richtung + " ").append(typ);
                }
            }
        }
        Map<String, List<String>> jePaket = new LinkedHashMap<>();
        for (Map.Entry<String, StringBuilder> e : alle.entrySet()) {
            String name = e.getKey().substring(0, e.getKey().indexOf('#'));
            String paket = name.substring(0, name.indexOf('.'));
            String r = rueck.get(e.getKey());
            jePaket.computeIfAbsent(paket, k -> new ArrayList<>()).add(name + "(" + e.getValue() + ")"
                    + (r == null ? "" : " RETURN " + r));
        }
        if (jePaket.isEmpty()) {
            p.info("Schnittstelle von ORDX: ALL_PROCEDURES zeigt MEDIADB keine Unterprogramme.");
            return;
        }
        StringBuilder datei = new StringBuilder("ORDX – Unterprogramme, wie MEDIADB sie sieht (E0Check)\n");
        Set<String> ausfuehrlich = Set.of("ORDX_FORMAT", "ORDX_MODERN", "ORDX_INFO", "ORDX_SOURCE", "ORDX_FEHLER");
        for (Map.Entry<String, List<String>> e : jePaket.entrySet()) {
            datei.append('\n').append(e.getKey()).append('\n');
            for (String z : e.getValue()) {
                datei.append("  ").append(z).append('\n');
            }
            if (ausfuehrlich.contains(e.getKey())) {
                p.info(e.getKey() + ": " + e.getValue().size() + " Unterprogramme");
                for (String z : e.getValue()) {
                    p.zeile("            " + z);
                }
            } else {
                p.info(e.getKey() + ": " + e.getValue().size() + " Unterprogramme (in " + ORDX_LISTE + ")");
            }
        }
        File ordner = new File("docs/pruefung");
        if (ordner.isDirectory()) {
            Files.write(new File(ordner, ORDX_LISTE).toPath(), datei.toString().getBytes(StandardCharsets.UTF_8));
            p.info("alle Unterprogramme: docs/pruefung/" + ORDX_LISTE);
        }
    }

    /**
     * Ruft einen Block mit drei Eingaben (Schlüssel, Name, Optionen) und einem CLOB als Ausgabe auf.
     *
     * @return die Antwort oder {@code null}, wenn der Weg nicht geht
     */
    private String ordxAufruf(String was, String sql, long id, String name, String optionen) {
        long t0 = System.nanoTime();
        try (CallableStatement cs = c.prepareCall(sql)) {
            cs.setLong(1, id);
            cs.setString(2, name);
            cs.setString(3, optionen);
            cs.registerOutParameter(4, Types.CLOB);
            cs.execute();
            String j = clob(cs.getClob(4));
            long ms = ms(t0);
            p.zeile("            " + was + ": " + ms + " ms · " + (j == null ? "leer" : j.length() + " Zeichen · "
                    + kern(j)));
            return j;
        } catch (SQLException x) {
            p.zeile("            " + was + ": geht nicht – " + kurz(x));
            return null;
        }
    }

    /** Die wichtigsten Werte einer Antwort, damit das Protokoll lesbar bleibt. */
    private static String kern(String json) {
        try {
            Map<String, Object> m = MiniJson.objekt(MiniJson.lies(json));
            StringBuilder b = new StringBuilder();
            for (String k : List.of("status", "art", "format", "mime", "kompression", "breite", "hoehe", "bildrate",
                    "dauer_ms", "ton_kompression", "ton_abtastrate", "ton_kanaele", "ordx")) {
                if (m.containsKey(k)) {
                    b.append(b.length() == 0 ? "" : ", ").append(k).append('=').append(m.get(k));
                }
            }
            return b + " (" + m.size() + " Schlüssel)";
        } catch (RuntimeException x) {
            return "kein JSON, das MiniJson liest: " + (json.length() > 160 ? json.substring(0, 160) + " …" : json);
        }
    }

    /** Dieselbe Datei mit der Engine im Studio; Schlüssel für Schlüssel gegen die Antwort der Datenbank. */
    private void vergleich(String wer, String db, byte[] daten, String name) {
        if (daten == null) {
            p.zeile("            im Studio: keine Daten gelesen");
            return;
        }
        try {
            long t0 = System.nanoTime();
            Ergebnis e = Ordx.analysieren(new ByteQuelle(daten), name, Optionen.aus(STRUKTUR));
            long ms = ms(t0);
            Map<String, Object> lokal = MiniJson.objekt(MiniJson.lies(e.alsJson()));
            Map<String, Object> fern = MiniJson.objekt(MiniJson.lies(db));
            Set<String> schluessel = new TreeSet<>(lokal.keySet());
            schluessel.addAll(fern.keySet());
            List<String> ungleich = new ArrayList<>();
            for (String k : schluessel) {
                if (!Objects.equals(String.valueOf(lokal.get(k)), String.valueOf(fern.get(k)))) {
                    String l = String.valueOf(lokal.get(k));
                    String f = String.valueOf(fern.get(k));
                    ungleich.add(k + " (Studio " + (l.length() > 40 ? l.substring(0, 40) + "…" : l) + " · Datenbank "
                            + (f.length() > 40 ? f.substring(0, 40) + "…" : f) + ")");
                }
            }
            befund(wer + ": Engine im Studio = ORDX in der Datenbank (" + schluessel.size() + " Schlüssel, im Studio "
                    + ms + " ms)", "gleich", ungleich.isEmpty() ? "gleich" : "ungleich: " + ungleich);
        } catch (Throwable t) {
            p.zeile("            im Studio: " + String.valueOf(t).trim());
        }
    }

    // ================================================================ 10 JSON

    private void json() throws Exception {
        String muster = "{\"status\":\"OK\",\"art\":\"VIDEO\",\"format\":\"MP4\",\"breite\":1920,\"hoehe\":1080,"
                + "\"dauer_ms\":72267,\"bildrate_genau\":\"30\",\"ton\":true,\"befunde\":[],\"ordx\":\"1.0.0\"}";
        boolean tabelle = versuch("Spalte CLOB mit CHECK (… IS JSON)", () -> {
            tu("CREATE TABLE e0c_eig (fassung_id NUMBER(10) NOT NULL, eigenschaften CLOB, CONSTRAINT e0c_eig_pk"
                    + " PRIMARY KEY (fassung_id), CONSTRAINT e0c_eig_json_ck CHECK (eigenschaften IS JSON))");
            try (PreparedStatement ps = c.prepareStatement("INSERT INTO e0c_eig (fassung_id, eigenschaften) VALUES"
                    + " (1, ?)")) {
                ps.setString(1, muster);
                ps.executeUpdate();
            }
            aendere("INSERT INTO e0c_eig (fassung_id) VALUES (2)");
            c.commit();
            p.info("Spalte CLOB mit CHECK (… IS JSON): geht; eine Fassung ohne Eigenschaften (NULL) ist erlaubt");
        });
        if (!tabelle) {
            return;
        }
        try {
            aendere("INSERT INTO e0c_eig (fassung_id, eigenschaften) VALUES (3, 'kein JSON')");
            c.rollback();
            befund("was kein JSON ist, lehnt die Datenbank ab", "abgelehnt", "angenommen");
        } catch (SQLException x) {
            c.rollback();
            befund("was kein JSON ist, lehnt die Datenbank ab", "abgelehnt", x.getErrorCode() == 2290 ? "abgelehnt"
                    : kurz(x));
        }
        versuch("Sicht mit JSON_VALUE", () -> {
            tu("CREATE OR REPLACE VIEW e0c_eig_v AS SELECT fassung_id, JSON_VALUE(eigenschaften, '$.format') AS"
                    + " format, JSON_VALUE(eigenschaften, '$.breite' RETURNING NUMBER) AS breite,"
                    + " JSON_VALUE(eigenschaften, '$.hoehe' RETURNING NUMBER) AS hoehe, JSON_VALUE(eigenschaften,"
                    + " '$.dauer_ms' RETURNING NUMBER) AS dauer_ms, JSON_VALUE(eigenschaften, '$.ton') AS ton FROM"
                    + " e0c_eig");
            befund("Sicht mit JSON_VALUE: Werte als Spalten, Zahlen als Zahlen", "MP4 1920 1080 72267 true",
                    eins("SELECT format || ' ' || breite || ' ' || hoehe || ' ' || dauer_ms || ' ' || ton FROM"
                    + " e0c_eig_v WHERE fassung_id = 1"));
            befund("Sicht mit JSON_VALUE: ohne Eigenschaften sind die Spalten leer", "leer", eins("SELECT CASE WHEN"
                    + " format IS NULL AND breite IS NULL AND dauer_ms IS NULL THEN 'leer' ELSE 'gefüllt' END FROM"
                    + " e0c_eig_v WHERE fassung_id = 2"));
            befund("Filtern über die Sicht (Breite ab 1280, Dauer über eine Minute)", "1", eins("SELECT"
                    + " LISTAGG(fassung_id, ',') WITHIN GROUP (ORDER BY fassung_id) FROM e0c_eig_v WHERE breite >="
                    + " 1280 AND dauer_ms > 60000"));
        });
        versuch("Datentyp JSON (neu in 21c)", () -> {
            tu("ALTER TABLE e0c_eig ADD (eig2 JSON)");
            try (PreparedStatement ps = c.prepareStatement("UPDATE e0c_eig SET eig2 = JSON(?) WHERE fassung_id ="
                    + " 1")) {
                ps.setString(1, muster);
                ps.executeUpdate();
            }
            c.commit();
            p.info("Datentyp JSON (neu in 21c): geht – Breite daraus " + eins("SELECT JSON_VALUE(eig2, '$.breite'"
                    + " RETURNING NUMBER) FROM e0c_eig WHERE fassung_id = 1"));
        });
        c.rollback();
    }

    // ================================================================ Helfer: Datenbank

    private void medium(int id, String kennung, String titel, String schlagworte, String sprache, String ort,
            String text) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("INSERT INTO e0c_medium (medium_id, kennung, titel,"
                + " schlagworte, sprache, ort, text) VALUES (?, ?, ?, ?, ?, ?, ?)")) {
            ps.setInt(1, id);
            ps.setString(2, kennung);
            ps.setString(3, titel);
            ps.setString(4, schlagworte);
            ps.setString(5, sprache);
            ps.setString(6, ort);
            ps.setString(7, text);
            ps.executeUpdate();
        }
    }

    private void marke(int id, int medium, String art, long abMs, String text) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("INSERT INTO e0c_marke (marke_id, medium_id, art, ab_ms, text)"
                + " VALUES (?, ?, ?, ?, ?)")) {
            ps.setInt(1, id);
            ps.setInt(2, medium);
            ps.setString(3, art);
            ps.setLong(4, abMs);
            ps.setString(5, text);
            ps.executeUpdate();
        }
    }

    /** Legt eine Einstellung an und setzt ihre Eigenschaften einzeln; zurück kommt, was sich nicht setzen ließ. */
    private List<String> einstellung(String name, String typ, String... paare) throws SQLException {
        block("BEGIN ctx_ddl.create_preference('" + name + "', '" + typ + "'); END;");
        List<String> nicht = new ArrayList<>();
        for (int i = 0; i + 1 < paare.length; i += 2) {
            try {
                block("BEGIN ctx_ddl.set_attribute('" + name + "', '" + paare[i] + "', '" + paare[i + 1] + "'); END;");
            } catch (SQLException x) {
                if ("USER_DATASTORE".equals(typ)) {
                    throw x;
                }
                nicht.add(paare[i] + "=" + paare[i + 1] + " (" + kurz(x) + ")");
            }
        }
        if (!nicht.isEmpty() && !name.matches("E0C_LEX_\\d")) {
            p.info("Einstellung " + name + ": nicht gesetzt " + nicht);
        }
        return nicht;
    }

    private static String worte(String wortliste) {
        return " WORDLIST " + wortliste + " STOPLIST CTXSYS.EMPTY_STOPLIST";
    }

    /** Legt einen Text-Index an. @return Dauer in Millisekunden */
    private long index(String name, String tabelle, String spalte, String parameter) throws SQLException {
        long t0 = System.nanoTime();
        tu("CREATE INDEX " + name + " ON " + tabelle + " (" + spalte + ") INDEXTYPE IS CTXSYS.CONTEXT"
                + (parameter == null || parameter.isBlank() ? "" : " PARAMETERS ('" + parameter.trim() + "')"));
        return ms(t0);
    }

    private String indexstand(String name) {
        try {
            String s = eins("SELECT idx_docid_count || ' Dokumente, Zustand ' || idx_status FROM ctx_user_indexes"
                    + " WHERE idx_name = ?", name);
            String f = eins("SELECT COUNT(*) FROM ctx_user_index_errors WHERE err_index_name = ?", name);
            return s + ", " + f + " Fehler" + ("0".equals(f) ? "" : " (" + eins("SELECT MIN(SUBSTR(err_text, 1, 160))"
                    + " FROM ctx_user_index_errors WHERE err_index_name = ?", name) + ")");
        } catch (SQLException x) {
            return "Stand nicht lesbar: " + kurz(x);
        }
    }

    private String wartend(String name) {
        try {
            return eins("SELECT COUNT(*) FROM ctx_user_pending WHERE pnd_index_name = ?", name);
        } catch (SQLException x) {
            return "? (" + kurz(x) + ")";
        }
    }

    /** Die Kennungen der eigenen Medien (unter 100), die eine Abfrage findet; „–“ für keine, sonst der Fehler. */
    private String finde(String spalte, String abfrage) {
        try {
            String s = verbinde(zeilen("SELECT kennung FROM e0c_medium WHERE CONTAINS(" + spalte + ", ?) > 0 AND"
                    + " medium_id < 100 ORDER BY kennung", abfrage), ", ");
            return s.isEmpty() ? "–" : s;
        } catch (SQLException x) {
            return "FEHLER " + kurz(x);
        }
    }

    private String findeBewertet(String abfrage) {
        try {
            String s = verbinde(zeilen("SELECT kennung || ' ' || SCORE(1) FROM e0c_medium WHERE CONTAINS(such, ?, 1) >"
                    + " 0 AND medium_id < 100 ORDER BY SCORE(1) DESC, kennung", abfrage), ", ");
            return s.isEmpty() ? "–" : s;
        } catch (SQLException x) {
            return "FEHLER " + kurz(x);
        }
    }

    private String findeMarken(String abfrage) {
        try {
            String s = verbinde(zeilen("SELECT m.kennung || ' ' || k.ab_ms FROM e0c_marke k JOIN e0c_medium m ON"
                    + " m.medium_id = k.medium_id WHERE CONTAINS(k.text, ?) > 0 AND k.medium_id < 100 ORDER BY"
                    + " m.kennung, k.ab_ms", abfrage), ", ");
            return s.isEmpty() ? "–" : s;
        } catch (SQLException x) {
            return "FEHLER " + kurz(x);
        }
    }

    /**
     * Prüft eine Liste von Wünschen am Index auf der Ankerspalte.
     *
     * @param alle jede Zeile zeigen, sonst nur die Abweichungen
     * @return passt, mehr, fehlt
     */
    private int[] wuensche(List<Wunsch> liste, boolean alle) {
        int[] z = new int[3];
        List<String> zeilen = new ArrayList<>();
        for (Wunsch w : liste) {
            String ist = finde("such", w.abfrage());
            Set<String> soll = menge(w.kennungen());
            Set<String> hat = ist.startsWith("FEHLER") ? null : menge("–".equals(ist) ? "" : ist);
            String urteil;
            if (hat != null && hat.equals(soll)) {
                z[0]++;
                urteil = "passt";
            } else if (hat != null && !soll.isEmpty() && hat.containsAll(soll)) {
                z[1]++;
                urteil = "mehr ";
            } else {
                z[2]++;
                urteil = "fehlt";
            }
            if (alle || !"passt".equals(urteil)) {
                zeilen.add("            " + urteil + "  " + w.abfrage() + " → " + ist + ("passt".equals(urteil) ? ""
                        : "  (Wunsch: " + (w.kennungen().isEmpty() ? "–" : w.kennungen()) + ")"));
            }
        }
        passt += z[0];
        anders += z[1] + z[2];
        p.zeile("          " + z[0] + " passt, " + z[1] + " mehr, " + z[2] + " fehlt");
        zeilen.forEach(p::zeile);
        return z;
    }

    private static Set<String> menge(String kennungen) {
        Set<String> s = new TreeSet<>();
        for (String k : kennungen.split(",")) {
            if (!k.isBlank()) {
                s.add(k.trim());
            }
        }
        return s;
    }

    private void ausschnitt(String was, java.util.concurrent.Callable<String> holen) {
        try {
            String s = holen.call();
            p.zeile("            " + was + ": " + (s == null ? "leer" : s.replace("\r", "").replace("\n", "⏎")));
        } catch (Exception x) {
            p.zeile("            " + was + ": geht nicht – " + kurz(x));
        }
    }

    /** Ruft eine Prozedur des Laufs und schreibt auf, ob es geht. */
    private void ruf(String was, String sql) {
        long t0 = System.nanoTime();
        try {
            block(sql);
            p.info(was + ": geht · " + ms(t0) + " ms");
        } catch (SQLException x) {
            p.info(was + ": geht nicht – " + kurz(x));
        }
    }

    private String status(String objekt) throws SQLException {
        return eins("SELECT status FROM user_objects WHERE object_name = ? AND object_type IN ('PROCEDURE',"
                + " 'TRIGGER', 'VIEW')", objekt);
    }

    private String fehlertext(String objekt) {
        try {
            return leer(verbinde(zeilen("SELECT 'Zeile ' || line || ': ' || REPLACE(text, CHR(10), ' ') FROM"
                    + " user_errors WHERE name = ? ORDER BY sequence", objekt), " | "));
        } catch (SQLException x) {
            return kurz(x);
        }
    }

    /**
     * Eine Anweisung ohne Platzhalter. Nur hier ist die Escape-Verarbeitung des Treibers abgeschaltet (wegen
     * {@code :NEW} und geschweifter Klammern); bei Anweisungen mit Platzhaltern schaltet der Oracle-Treiber damit
     * auch die Fragezeichen ab (ORA-00911, erster Lauf von E0).
     */
    private void tu(String sql) throws SQLException {
        try (Statement st = c.createStatement()) {
            st.setEscapeProcessing(false);
            st.execute(sql);
        }
    }

    private int aendere(String sql) throws SQLException {
        try (Statement st = c.createStatement()) {
            st.setEscapeProcessing(false);
            return st.executeUpdate(sql);
        }
    }

    private void block(String sql) throws SQLException {
        try (CallableStatement cs = c.prepareCall(sql)) {
            cs.execute();
        }
    }

    /** Ein Block mit genau einer Ausgabe, die als CLOB oder Text gelesen wird. */
    private String aufrufClob(String sql) throws SQLException {
        try (CallableStatement cs = c.prepareCall(sql)) {
            cs.registerOutParameter(1, Types.CLOB);
            cs.execute();
            return clob(cs.getClob(1));
        }
    }

    private static String clob(Clob cl) throws SQLException {
        if (cl == null) {
            return null;
        }
        long n = cl.length();
        return n == 0 ? "" : cl.getSubString(1, (int) Math.min(n, 1_000_000));
    }

    private String eins(String sql, Object... binde) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < binde.length; i++) {
                ps.setObject(i + 1, binde[i]);
            }
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }

    private List<String[]> zeilen(String sql, Object... binde) throws SQLException {
        List<String[]> l = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < binde.length; i++) {
                ps.setObject(i + 1, binde[i]);
            }
            try (ResultSet rs = ps.executeQuery()) {
                int n = rs.getMetaData().getColumnCount();
                while (rs.next()) {
                    String[] z = new String[n];
                    for (int i = 0; i < n; i++) {
                        z[i] = rs.getString(i + 1);
                    }
                    l.add(z);
                }
            }
        }
        return l;
    }

    private static String verbinde(List<String[]> zeilen, String trenner) {
        StringBuilder b = new StringBuilder();
        for (String[] z : zeilen) {
            b.append(b.length() == 0 ? "" : trenner).append(z[0] == null ? "" : z[0]);
        }
        return b.toString();
    }

    // ================================================================ Helfer: Ablauf

    private void schritt(String titel, Lauf lauf) {
        p.abschnitt(titel);
        try {
            lauf.laufen();
        } catch (Throwable t) {
            p.ausnahme(titel, t);
            try {
                c.rollback();
            } catch (SQLException ignoriert) {
                // die nächste Anweisung zeigt es
            }
        }
    }

    /** Etwas, das gehen muss; die Ausnahme steht als Fehler im Protokoll. */
    private boolean muss(String name, Lauf lauf) {
        try {
            lauf.laufen();
            return p.pruefe(name, true, null);
        } catch (Throwable t) {
            return p.pruefe(name, false, kurz(t));
        }
    }

    /** Etwas, das nicht gehen muss; die Ausnahme steht als Hinweis im Protokoll. */
    private boolean versuch(String name, Lauf lauf) {
        try {
            lauf.laufen();
            return true;
        } catch (Throwable t) {
            p.info(name + ": geht nicht – " + kurz(t));
            try {
                c.rollback();
            } catch (SQLException ignoriert) {
                // die nächste Anweisung zeigt es
            }
            return false;
        }
    }

    /** Ein Befund: gewünscht und gefunden. */
    private void befund(String name, String wunsch, String ist) {
        String w = wunsch.isEmpty() ? "–" : wunsch;
        if (w.equals(ist)) {
            passt++;
            p.info("[passt]  " + name + " – " + ist);
        } else {
            anders++;
            p.info("[anders] " + name + " – " + ist + " (Wunsch: " + w + ")");
        }
    }

    /** Entfernt alles, was mit E0C_ beginnt. */
    private void aufraeumen(boolean leise) throws SQLException {
        for (String i : List.of(IDX, IDX_TEXT, IDX_MARKE, "E0C_MEDIUM_T2")) {
            weg("DROP INDEX " + i + " FORCE", 1418, leise);
        }
        weg("DROP VIEW e0c_eig_v", 942, leise);
        weg("DROP TABLE e0c_eig CASCADE CONSTRAINTS PURGE", 942, leise);
        weg("DROP TABLE e0c_marke CASCADE CONSTRAINTS PURGE", 942, leise);
        weg("DROP TABLE e0c_medium CASCADE CONSTRAINTS PURGE", 942, leise);
        for (String n : List.of("E0C_DOKUMENT", "E0C_RECHT_S", "E0C_RECHT_D", "E0C_RECHT_A", "E0C_RECHT_I",
                "E0C_RECHT_P", "E0C_RECHT_X", "E0C_ORDX")) {
            weg("DROP PROCEDURE " + n, 4043, leise);
        }
        try {
            for (String[] z : zeilen("SELECT pre_name FROM ctx_user_preferences WHERE pre_name LIKE 'E0C\\_%' ESCAPE"
                    + " '\\'")) {
                weg("BEGIN ctx_ddl.drop_preference('" + z[0] + "'); END;", 0, leise);
            }
            for (String[] z : zeilen("SELECT sgp_name FROM ctx_user_section_groups WHERE sgp_name LIKE 'E0C\\_%'"
                    + " ESCAPE '\\'")) {
                weg("BEGIN ctx_ddl.drop_section_group('" + z[0] + "'); END;", 0, leise);
            }
        } catch (SQLException x) {
            if (!leise) {
                p.info("Einstellungen von Oracle Text nicht lesbar: " + kurz(x));
            }
        }
        // Nur was dieser Lauf selbst in den Papierkorb gebracht haben kann – der Rest gehört nicht ihm.
        try {
            for (String[] z : zeilen("SELECT object_name FROM user_recyclebin WHERE type = 'TABLE' AND (original_name"
                    + " LIKE 'E0C\\_%' ESCAPE '\\' OR original_name LIKE 'DR$E0C\\_%' ESCAPE '\\')")) {
                weg("PURGE TABLE \"" + z[0] + "\"", 0, leise);
            }
        } catch (SQLException x) {
            if (!leise) {
                p.info("Papierkorb nicht lesbar: " + kurz(x));
            }
        }
    }

    private void weg(String sql, int erlaubt, boolean leise) {
        try {
            tu(sql);
        } catch (SQLException x) {
            if (x.getErrorCode() != erlaubt && !leise) {
                p.info("Aufräumen: " + sql + " – " + kurz(x));
            }
        }
    }

    private String schnappschuss() {
        return zahl("SELECT COUNT(*) FROM user_objects") + " Objekte, " + zahl("SELECT COUNT(*) FROM"
                + " ctx_user_preferences") + " Einstellungen, " + zahl("SELECT COUNT(*) FROM ctx_user_section_groups")
                + " Bereichsgruppen, " + zahl("SELECT COUNT(*) FROM ctx_user_indexes") + " Text-Indizes, "
                + zahl("SELECT COUNT(*) FROM user_recyclebin") + " im Papierkorb, " + zahl("SELECT COUNT(*) FROM"
                + " mdb_mediatabelle") + " Mediatabellen";
    }

    private String zahl(String sql) {
        try {
            return eins(sql);
        } catch (SQLException x) {
            return "?";
        }
    }

    private String erklaervideo() throws SQLException {
        return eins("SELECT (SELECT COUNT(*) FROM erklaervideo) || '/' || (SELECT COUNT(*) FROM erklaervideo_fassung)"
                + " || '/' || (SELECT COUNT(*) FROM erklaervideo_marke) || '/' || (SELECT TO_CHAR(MAX(NVL(geaendert_am,"
                + " angelegt_am)), 'YYYYMMDDHH24MISS') FROM erklaervideo) FROM dual");
    }

    // ================================================================ Helfer: Text

    private static long ms(long t0) {
        return (System.nanoTime() - t0) / 1_000_000L;
    }

    private static String janein(boolean b) {
        return b ? "ja" : "nein";
    }

    private static String leer(String s) {
        return s == null || s.isEmpty() ? "–" : s;
    }

    private static String leer2(String s) {
        return s == null || s.isEmpty() ? "" : " – " + s;
    }

    private static String mb(String bytes) {
        try {
            return String.format(Locale.GERMANY, "%.1f MB", Long.parseLong(bytes) / 1_048_576.0);
        } catch (RuntimeException x) {
            return bytes + " Byte";
        }
    }

    /** Die Meldung in einer Zeile, ohne die Zeilen von ODCI und ohne Wiederholungen. */
    private static String kurz(Throwable t) {
        String m = t.getMessage() == null ? String.valueOf(t) : t.getMessage();
        List<String> teile = new ArrayList<>();
        for (String z : m.split("\\R")) {
            String s = z.trim();
            if (s.isEmpty() || s.startsWith("ORA-06512") || s.startsWith("https://") || teile.contains(s)) {
                continue;
            }
            teile.add(s);
        }
        String s = String.join(" | ", teile);
        return s.length() > 420 ? s.substring(0, 420) + " …" : s;
    }

    private static String knapp(String s) {
        return s.length() > 150 ? s.substring(0, 150) + " …" : s;
    }
}
