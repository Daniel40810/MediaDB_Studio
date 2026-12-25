package com.dan.mediadbstudio;

import com.dan.mediadbstudio.suche.Suchausdruck;
import com.dan.mediadbstudio.suche.SucheDienst;
import com.dan.mediadbstudio.suche.SucheDienst.Index;
import com.dan.mediadbstudio.suche.SucheDienst.Markentreffer;
import com.dan.mediadbstudio.suche.SucheDienst.Treffer;
import com.dan.mediadbstudio.tabellen.TabellenDienst;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Spalte;
import com.dan.mediadbstudio.verbindung.Sitzung;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * Stufe E1 – die Volltextsuche gegen PDBORCL, mit der Datenschicht des Studios, als MEDIADB.
 *
 * <ol>
 *   <li>Schema-Nachtrag 0.5.0: Version, Stand, das Recht auf CTX_DDL, das Paket MDB_SUCHE, die vier gemeinsamen
 *       Einstellungen.</li>
 *   <li>Die Probedaten: ERKLAERVIDEO hat seine beiden Indizes; die Suche findet Medien mit Textausschnitt und
 *       Marken mit ihrer Stelle.</li>
 *   <li>Eine eigene Mediatabelle: Der Generator legt Indizes und Trigger mit an.</li>
 *   <li>Finden: Schreibweisen, Wortteile, Bereiche (Spalten, Abschnitte, Kopfzeilen), Wortfolge, Ausschluss,
 *       Sonderzeichen, der rohe Ausdruck, Marken.</li>
 *   <li>Nachführen beim Commit: Titel, eigene Spalte, Text, neue Spalte, Löschen.</li>
 *   <li>Pflege: Abgleichen, Optimieren, Neu aufbauen.</li>
 *   <li>Entfernen der Mediatabelle; nichts geblieben, ERKLAERVIDEO unverändert.</li>
 * </ol>
 *
 * <p>Voraussetzung: {@code db/nachtrag_0.5.0_system.sql} ist als SYSTEM und {@code db/nachtrag_0.5.0.sql} als
 * MEDIADB gelaufen. Der Lauf legt die Mediatabelle {@code E1CHECK} an und entfernt sie wieder. Er schreibt keine
 * Dateien außer seinem Protokoll; an ERKLAERVIDEO ändert er nichts.</p>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6), im Passwort-Dialog des Studios als MEDIADB anmelden.
 * Protokoll: {@code docs/pruefung/e1_check.txt}.</p>
 */
public final class E1Check {

    private static final String PROTOKOLL = "e1_check.txt";
    private static final String T = "E1CHECK";

    private static final String HAFEN_TEXT = """
            KENNUNG: HAFEN
            TITEL: Hafenrundfahrt in Lübeck
            REIHE: Küstenfilme
            SCHLAGWORTE: Hafen, Schiff, Trave

            == KURZBESCHREIBUNG ==
            Das Schiff fährt durch den Hafen von Lübeck. Der Kapitän erklärt die alten Speicher und die Brücken.

            == KAPITEL ==
            0:00  Ablegen
            0:42  Durch den Hafen

            == GESPROCHENER TEXT ==
            0:05  Wir legen ab und fahren hinaus auf die Trave.
            0:50  Links sehen Sie die Speicher & Kräne <aus Backstein>.

            == 2 WEGE ==
            Zu Fuß oder mit dem Boot.
            """;

    private static final String STRASSE_TEXT = """
            == KURZBESCHREIBUNG ==
            Der Weg führt am Ufer entlang zur Schiffahrt.
            """;

    private interface Lauf {
        void laufen() throws Exception;
    }

    private final Pruefer p = new Pruefer("MediaDB_Studio · E1 Check – Volltextsuche gegen PDBORCL");
    private Studioverbindung v;
    private Sitzung s;
    private boolean probedaten;

    public static void main(String[] args) {
        System.exit(new E1Check().laufen());
    }

    int laufen() {
        try {
            v = Studioverbindung.oeffnen(p, "E1 Check");
        } catch (Throwable t) {
            p.ausnahme("Verbindung", t);
            return p.ende(PROTOKOLL);
        }
        if (v == null) {
            p.info("abgebrochen – keine Verbindung");
            return p.ende(PROTOKOLL);
        }
        s = v.s;
        try {
            p.abschnitt("1 Schema-Nachtrag 0.5.0");
            p.gleich("mdb_info.version", Version.SCHEMA_ERWARTET, eins("SELECT mdb_info.version FROM dual"));
            if (!p.gleich("Stand der Datenbank = Stand der Skripte (mdb_info.stand)", Version.SCHEMA_STAND,
                    eins("SELECT mdb_info.stand FROM dual"))) {
                p.info("Die Datenbank ist älter als die Skripte unter db/. Bitte als SYSTEM"
                        + " @db/nachtrag_0.5.0_system.sql und danach als MEDIADB @db/nachtrag_0.5.0.sql ausführen und"
                        + " den Check wiederholen.");
                return p.ende(PROTOKOLL);
            }
            p.gleich("EXECUTE auf CTXSYS.CTX_DDL direkt an MEDIADB", "1", eins("SELECT COUNT(*) FROM user_tab_privs"
                    + " WHERE owner = 'CTXSYS' AND table_name = 'CTX_DDL' AND privilege = 'EXECUTE' AND grantee ="
                    + " USER"));
            p.gleich("Paket MDB_SUCHE, Prozedur MDB_SUCHDOK und Sicht MDB_SUCHE_V sind da und gültig",
                    "MDB_SUCHDOK PROCEDURE VALID, MDB_SUCHE PACKAGE VALID, MDB_SUCHE PACKAGE BODY VALID, MDB_SUCHE_V"
                    + " VIEW VALID", eins("SELECT LISTAGG(object_name || ' ' || object_type || ' ' || status, ', ')"
                    + " WITHIN GROUP (ORDER BY object_name, object_type) FROM user_objects WHERE object_name IN"
                    + " ('MDB_SUCHE', 'MDB_SUCHDOK', 'MDB_SUCHE_V')"));
            p.gleich("die vier gemeinsamen Einstellungen der Suche", "4", eins("SELECT mdb_suche.eingerichtet FROM"
                    + " dual"));
            p.gleich("Zerlegung: Umlaut gleich ae, Grundbuchstabe, neue Rechtschreibung",
                    "ALTERNATE_SPELLING, BASE_LETTER, NEW_GERMAN_SPELLING, OVERRIDE_BASE_LETTER", eins("SELECT"
                    + " LISTAGG(UPPER(prv_attribute), ', ') WITHIN GROUP (ORDER BY UPPER(prv_attribute)) FROM"
                    + " ctx_user_preference_values WHERE prv_preference = 'MDB_LEXER'"));
            p.info("Einstellungen im Einzelnen: " + verbinde(zeilen("SELECT prv_preference || '.' || prv_attribute ||"
                    + " '=' || prv_value FROM ctx_user_preference_values WHERE prv_preference LIKE 'MDB\\_%' ESCAPE"
                    + " '\\' ORDER BY 1"), " · "));
            p.gleich("alle Objekte im Schema sind gültig", "0", eins("SELECT COUNT(*) FROM user_objects WHERE status"
                    + " <> 'VALID'"));
            p.gleich("Bereichsnamen: das Studio bildet sie wie die Datenbank", "gleich", bereicheVergleichen());

            aufraeumen(true);
            String vorher = schnappschuss();
            probedaten = "1".equals(eins("SELECT COUNT(*) FROM mdb_mediatabelle WHERE name = 'ERKLAERVIDEO'"
                    + " AND zustand = 'ANGELEGT'"));
            String erklaervideoVorher = probedaten ? erklaervideo() : null;

            if (probedaten) {
                schritt("2 Die Probedaten: ERKLAERVIDEO", this::probedaten);
            } else {
                p.abschnitt("2 Die Probedaten: ERKLAERVIDEO");
                p.info("ERKLAERVIDEO ist nicht angelegt – Abschnitt übersprungen.");
            }
            schritt("3 Eine eigene Mediatabelle", this::anlegen);
            schritt("4 Finden", this::finden);
            schritt("5 Nachführen beim Commit", this::nachfuehren);
            schritt("6 Pflege", this::pflege);

            p.abschnitt("7 Entfernen, nichts geblieben");
            v.ref.rollback();
            s.jetzt("entfernen", a -> {
                TabellenDienst.entfernen(a, T, true);
                return null;
            });
            p.gleich("von E1CHECK ist nichts übrig – auch kein Index, kein Trigger, keine Tabelle von Oracle Text", "0",
                    eins("SELECT COUNT(*) FROM user_objects WHERE object_name LIKE 'E1CHECK%' OR object_name LIKE"
                    + " 'DR$E1CHECK%'"));
            p.gleich("kein Text-Index zu E1CHECK", "0", eins("SELECT COUNT(*) FROM ctx_user_indexes WHERE idx_name"
                    + " LIKE 'E1CHECK%'"));
            p.gleich("die gemeinsamen Einstellungen bleiben", "4", eins("SELECT mdb_suche.eingerichtet FROM dual"));
            p.gleich("Mediatabellen, Spalten und Objekte vorher = nachher", vorher, schnappschuss());
            if (probedaten) {
                p.gleich("ERKLAERVIDEO unverändert (Medien/Fassungen/Marken/letzte Änderung)", erklaervideoVorher,
                        erklaervideo());
            }
            p.gleich("alle Objekte im Schema sind gültig", "0", eins("SELECT COUNT(*) FROM user_objects WHERE status"
                    + " <> 'VALID'"));
            String tx = s.jetzt("Transaktion", a -> a.text("SELECT dbms_transaction.local_transaction_id FROM dual"));
            p.pruefe("keine offene Transaktion in der Studio-Sitzung", tx == null, tx);
        } catch (Throwable t) {
            p.ausnahme("Ablauf", t);
        } finally {
            try {
                aufraeumen(false);
            } catch (Exception ignoriert) {
                // steht dann schon im Protokoll
            }
            v.close();
        }
        return p.ende(PROTOKOLL);
    }

    // ================================================================ 2 Probedaten

    private void probedaten() throws Exception {
        List<Index> stand = new ArrayList<>();
        for (Index i : s.jetzt("Stand", SucheDienst::stand)) {
            if ("ERKLAERVIDEO".equals(i.tabelle())) {
                stand.add(i);
            }
        }
        p.gleich("ERKLAERVIDEO hat seine beiden Indizes, bereit, nichts ausstehend, kein Fehler",
                "MEDIEN ERKLAERVIDEO_SX INDEXED 0 0 · MARKEN ERKLAERVIDEO_MARKE_SX INDEXED 0 0", standText(stand));
        p.gleich("der Trigger der Suche ist da und gültig", "VALID", eins("SELECT status FROM user_objects WHERE"
                + " object_name = 'ERKLAERVIDEO_SX_BU' AND object_type = 'TRIGGER'"));
        p.info("über ihre Kennung gefunden (VIDEOS% im Bereich KENNUNG): " + eins("SELECT COUNT(*) FROM erklaervideo"
                + " WHERE CONTAINS(kennung, 'VIDEOS% WITHIN KENNUNG') > 0") + " von " + eins("SELECT COUNT(*) FROM"
                + " erklaervideo") + " Medien");

        long t0 = System.nanoTime();
        List<Treffer> thesaurus = s.jetzt("Medien", a -> SucheDienst.medien(a, "ERKLAERVIDEO",
                Suchausdruck.aus("Thesaurus"), null, 50));
        long ms = ms(t0);
        p.pruefe("„Thesaurus“ findet Medien, jedes mit Textausschnitt und hervorgehobenem Wort", !thesaurus.isEmpty()
                && thesaurus.stream().allMatch(t -> t.ausschnitt() != null && t.ausschnitt().contains(SucheDienst.AN)),
                thesaurus.size() + " Treffer in " + ms + " ms");
        if (!thesaurus.isEmpty()) {
            Treffer t = thesaurus.get(0);
            p.info("bester Treffer: " + t.kennung() + " „" + t.titel() + "“ · Bewertung " + t.bewertung() + " · "
                    + kurz(t.ausschnitt(), 220));
        }
        List<Treffer> imTitel = s.jetzt("Medien", a -> SucheDienst.medien(a, "ERKLAERVIDEO",
                Suchausdruck.aus("Thesaurus"), "Titel", 50));
        p.pruefe("nur im Titel sind es nicht mehr, und jeder Titel nennt das Wort", !imTitel.isEmpty()
                && imTitel.size() <= thesaurus.size() && imTitel.stream().allMatch(t -> t.titel().toLowerCase()
                .contains("thesaurus")), imTitel.size() + " von " + thesaurus.size() + " · " + kennungen(imTitel));
        t0 = System.nanoTime();
        List<Markentreffer> marken = s.jetzt("Marken", a -> SucheDienst.marken(a, "ERKLAERVIDEO",
                Suchausdruck.aus("Thesaurus"), 500));
        ms = ms(t0);
        p.pruefe("„Thesaurus“ findet Marken mit ihrer Stelle, und jede gehört zu einem gefundenen Medium",
                !marken.isEmpty() && marken.stream().allMatch(m -> m.abMs() >= 0 && thesaurus.stream().anyMatch(
                        t -> t.mediumId() == m.mediumId())), marken.size() + " Marken in " + ms + " ms");
        if (!marken.isEmpty()) {
            Markentreffer m = marken.get(0);
            p.info("erste Marke: Medium " + m.mediumId() + " · " + m.art() + " bei " + m.abMs() + " ms · „"
                    + kurz(m.text(), 120) + "“");
        }
        List<Treffer> teil = s.jetzt("Medien", a -> SucheDienst.medien(a, "ERKLAERVIDEO",
                Suchausdruck.aus("analyse"), null, 50));
        p.info("Wortteil „analyse“ (steckt in „Textanalyse“): " + teil.size() + " Treffer · " + kurz(kennungen(teil),
                160) + (teil.isEmpty() ? "" : " · beste Bewertung " + teil.get(0).bewertung()));
        String id = eins("SELECT MIN(medium_id) FROM erklaervideo WHERE text IS NOT NULL");
        long erstes = id == null ? -1 : Long.parseLong(id);
        String dok = id == null ? null : s.jetzt("Dokument", a -> SucheDienst.dokument(a, "ERKLAERVIDEO", erstes));
        p.pruefe("das Suchdokument eines Mediums: Kennung, Titel, Kopfzeilen und Abschnitte als Bereiche", dok != null
                && dok.startsWith("<MEDIUM>") && dok.contains("<KENNUNG>") && dok.contains("<TITEL>")
                && dok.contains("<KOPF>") && dok.contains("<KURZBESCHREIBUNG>") && dok.contains("<GESPROCHENER_TEXT>")
                && dok.trim().endsWith("</MEDIUM>"), dok == null ? "leer" : dok.length() + " Zeichen · Bereiche: "
                + bereicheIn(dok));
    }

    // ================================================================ 3 Anlegen

    private void anlegen() throws Exception {
        s.jetzt("entwerfen", a -> {
            TabellenDienst.entwerfen(a, T, "E1 Check", "Wird vom E1Check angelegt und wieder entfernt.");
            TabellenDienst.spalte(a, T, new Spalte("ORT", "Ort", "TEXT", 100, false, null, 0, false));
            TabellenDienst.spalte(a, T, new Spalte("THEMA", "Thema", "AUSWAHL", null, false, "Hafen|Küste|Straße", 0,
                    false));
            TabellenDienst.spalte(a, T, new Spalte("BETRAG", "Betrag", "ZAHL", null, false, null, 0, false));
            return null;
        });
        String ddl = s.jetzt("DDL", a -> TabellenDienst.ddl(a, T));
        p.pruefe("die DDL-Vorschau nennt die beiden Text-Indizes und den Trigger der Suche", ddl != null
                && ddl.contains("CREATE INDEX e1check_sx ON e1check (kennung) INDEXTYPE IS CTXSYS.CONTEXT")
                && ddl.contains("CREATE INDEX e1check_marke_sx ON e1check_marke (text) INDEXTYPE IS CTXSYS.CONTEXT")
                && ddl.contains("CREATE OR REPLACE TRIGGER e1check_sx_bu") && ddl.contains("SYNC (ON COMMIT)"),
                ddl == null ? "leer" : ddl.length() + " Zeichen");
        // das Protokoll behält die Zeilen früherer Läufe, auch wenn die Mediatabelle entfernt ist: nur die neuen zählen
        long protokollVorher = Long.parseLong(eins("SELECT NVL(MAX(protokoll_id), 0) FROM mdb_protokoll"));
        long t0 = System.nanoTime();
        s.jetzt("anlegen", a -> {
            TabellenDienst.anlegen(a, T);
            return null;
        });
        p.info("Mediatabelle angelegt in " + ms(t0) + " ms");
        p.gleich("zwei Text-Indizes vom Typ CONTEXT", "E1CHECK_MARKE_SX CTXSYS.CONTEXT VALID, E1CHECK_SX"
                + " CTXSYS.CONTEXT VALID", eins("SELECT LISTAGG(index_name || ' ' || ityp_owner || '.' || ityp_name ||"
                + " ' ' || domidx_opstatus, ', ') WITHIN GROUP (ORDER BY index_name) FROM user_indexes WHERE"
                + " index_type = 'DOMAIN' AND table_name LIKE 'E1CHECK%'"));
        p.gleich("Trigger der Suche und alle anderen Objekte der Mediatabelle gültig", "0", eins("SELECT COUNT(*) FROM"
                + " user_objects WHERE object_name LIKE 'E1CHECK%' AND status <> 'VALID'"));
        p.gleich("der Stand zeigt beide Indizes als bereit", "MEDIEN E1CHECK_SX INDEXED 0 0 · MARKEN E1CHECK_MARKE_SX"
                + " INDEXED 0 0", standText(stand()));
        p.gleich("das DDL-Protokoll führt die drei Anweisungen der Suche", "3", eins("SELECT COUNT(*) FROM"
                + " mdb_protokoll WHERE protokoll_id > ? AND tabelle = ? AND vorgang = 'ANLEGEN' AND ergebnis = 'OK' AND"
                + " (DBMS_LOB.INSTR(anweisung, 'CTXSYS.CONTEXT') > 0 OR DBMS_LOB.INSTR(anweisung, '_sx_bu') > 0)",
                protokollVorher, T));

        medium("HAFEN", "Hafenrundfahrt in Lübeck", "FILM", "Hafen, Schiff, Trave", "Lübeck", "Hafen", HAFEN_TEXT);
        medium("MOEWE", "Möwen über der Förde", "BILD", "Moewe, Ostsee", "Kiel", "Küste", null);
        medium("STRASSE", "Die Straße am Fluß", "BILD", null, null, "Straße", STRASSE_TEXT);
        marke("HAFEN", "KAPITEL", 0, "Ablegen");
        marke("HAFEN", "KAPITEL", 42_000, "Durch den Hafen");
        marke("HAFEN", "TEXT", 5_000, "Wir legen ab und fahren hinaus auf die Trave.");
        marke("HAFEN", "TEXT", 50_000, "Links sehen Sie die Speicher & Kräne <aus Backstein>.");
        long c0 = System.nanoTime();
        v.ref.commit();
        p.info("drei Medien und vier Marken angelegt; der Commit führt den Index nach: " + ms(c0) + " ms");
        p.gleich("kein Fehler beim Indizieren, nichts ausstehend", "MEDIEN E1CHECK_SX INDEXED 0 0 · MARKEN"
                + " E1CHECK_MARKE_SX INDEXED 0 0", standText(stand()));

        long hafen = Long.parseLong(eins("SELECT medium_id FROM e1check WHERE kennung = 'HAFEN'"));
        long moewe = Long.parseLong(eins("SELECT medium_id FROM e1check WHERE kennung = 'MOEWE'"));
        String dok = s.jetzt("Dokument", a -> SucheDienst.dokument(a, T, hafen));
        p.pruefe("das Suchdokument zu HAFEN: Spalten, eigene Spalten, Kopfzeile, Abschnitte, Sonderzeichen", dok != null
                && dok.contains("<TITEL>Hafenrundfahrt in Lübeck</TITEL>") && dok.contains("<ORT>Lübeck</ORT>")
                && dok.contains("<THEMA>Hafen</THEMA>") && dok.contains("<KOPF>\nKüstenfilme\n</KOPF>")
                && dok.contains("<X_2_WEGE>") && dok.contains("&amp; Kräne &lt;aus Backstein&gt;")
                && !dok.contains("BETRAG"), dok == null ? "leer" : dok.length() + " Zeichen");
        if (dok != null) {
            for (String z : dok.split("\n")) {
                p.zeile("            | " + z);
            }
        }
        String ohne = s.jetzt("Dokument", a -> SucheDienst.dokument(a, T, moewe));
        p.gleich("das Suchdokument eines Mediums ohne Textdatei", "<MEDIUM>|<KENNUNG>MOEWE</KENNUNG>|<TITEL>Möwen über"
                + " der Förde</TITEL>|<SCHLAGWORTE>Moewe, Ostsee</SCHLAGWORTE>|<ORT>Kiel</ORT>|<THEMA>Küste</THEMA>|"
                + "</MEDIUM>", ohne == null ? null : ohne.trim().replace("\n", "|"));
    }

    // ================================================================ 4 Finden

    private void finden() throws Exception {
        p.gleich("Titel, wie er dasteht", "HAFEN", finde("Lübeck", null));
        p.gleich("Großbuchstaben", "HAFEN", finde("LÜBECK", null));
        p.gleich("ae statt Umlaut", "HAFEN", finde("luebeck", null));
        p.gleich("Umlaut statt ae (Schlagwort „Moewe“)", "MOEWE", finde("Möwe", null));
        p.gleich("ss statt ß", "STRASSE", finde("Strasse", null));
        p.gleich("ß statt ss, und umgekehrt („Fluß“ steht da)", "STRASSE", finde("Fluss", null));
        p.gleich("neue Rechtschreibung findet die alte („Schiffahrt“ steht da): bester Treffer", "STRASSE",
                erster(finde("Schifffahrt", null)));
        p.gleich("Medium ohne Textdatei über Titel", "MOEWE", finde("Förde", null));
        p.gleich("Wortteil: „Rundfahrt“ findet die „Hafenrundfahrt“", "HAFEN", finde("Rundfahrt", null));
        p.info("Wortteil mit Umlaut: „Brück“ (für „Brücken“) → " + finde("Brück", null) + " · „rücke“ → "
                + finde("rücke", null));
        p.info("Wortstamm: „Speichern“ → " + finde("Speichern", null) + " · „gefahren“ → " + finde("gefahren", null)
                + " · „Möwe“ im Titel → " + finde("Möwe", "Titel") + " (was der deutsche Wortstamm von Oracle Text"
                + " daraus macht)");
        p.info("ähnlich: „Kapitan“ → " + finde("Kapitan", null) + " · „Hafenrundfart“ → " + finde("Hafenrundfart",
                null));

        p.gleich("Bereich eigene Spalte: Kiel im Ort", "MOEWE", finde("Kiel", "Ort"));
        p.gleich("… aber nicht im Titel", "–", finde("Kiel", "Titel"));
        p.gleich("Bereich eigene Spalte der Art AUSWAHL: Küste im Thema", "MOEWE", finde("Küste", "Thema"));
        p.gleich("Bereich Abschnitt: Trave im gesprochenen Text", "HAFEN", finde("Trave", "Gesprochener Text"));
        p.gleich("… aber nicht in den Kapiteln", "–", finde("Trave", "Kapitel"));
        p.gleich("Bereich Abschnitt, dessen Name mit einer Ziffer beginnt („2 WEGE“)", "HAFEN", finde("Boot", "2 Wege"));
        p.gleich("Bereich Kopfzeilen: die Reihe aus der Textdatei", "HAFEN", finde("Küstenfilme", "Kopf"));
        p.gleich("eine Zahlenspalte steht nicht im Dokument, ein unbekannter Bereich findet nichts", "–",
                finde("Lübeck", "Betrag"));

        p.gleich("Wortfolge in Anführungszeichen", "HAFEN", finde("\"durch den Hafen\"", null));
        p.gleich("… in anderer Reihenfolge nicht", "–", finde("\"Hafen den durch\"", null));
        p.gleich("zwei Worte, beide müssen vorkommen", "HAFEN", finde("Hafen Kapitän", null));
        p.gleich("… kommt eines nicht vor, findet die Suche nichts", "–", finde("Hafen Förde", null));
        p.gleich("Ausschluss", "–", finde("Hafen -Lübeck", null));
        p.gleich("Sonderzeichen in der Eingabe stören nicht", "HAFEN", finde("Speicher & Kräne <aus", null));
        String operatoren = finde("near within (and", null);
        p.pruefe("Operatorwörter und Klammern in der Eingabe: kein Fehler", !operatoren.startsWith("FEHLER"),
                operatoren);
        p.gleich("roher Ausdruck von Oracle Text", "HAFEN", findeRoh("Hafen NEAR Lübeck"));
        String kaputt = findeRoh("Hafen AND");
        p.pruefe("ein kaputter roher Ausdruck: die Meldung von Oracle Text, in einem Satz", kaputt.startsWith("FEHLER"
                + " DRG-"), kaputt);

        List<Treffer> t = s.jetzt("Medien", a -> SucheDienst.medien(a, T, Suchausdruck.aus("Kräne Speicher"), null,
                10));
        p.pruefe("Textausschnitt: die Worte hervorgehoben, Sonderzeichen lesbar, eine Zeile", t.size() == 1
                && t.get(0).ausschnitt() != null && t.get(0).ausschnitt().contains("[[Kräne]]")
                && t.get(0).ausschnitt().contains("[[Speicher]]") && t.get(0).ausschnitt().contains("& ")
                && !t.get(0).ausschnitt().contains("&amp;") && !t.get(0).ausschnitt().contains("\n"),
                t.isEmpty() ? "kein Treffer" : t.get(0).ausschnitt());
        List<Treffer> genau = s.jetzt("Medien", a -> SucheDienst.medien(a, T, Suchausdruck.aus("Hafen"), null, 10));
        List<Treffer> teil = s.jetzt("Medien", a -> SucheDienst.medien(a, T, Suchausdruck.aus("Rundfahrt"), null, 10));
        p.pruefe("die Bewertung zeigt die Stufe: das Wort selbst zählt mehr als der Wortteil", genau.size() == 1
                && teil.size() == 1 && genau.get(0).bewertung() > teil.get(0).bewertung(), (genau.isEmpty() ? "–"
                : "Hafen " + genau.get(0).bewertung()) + " · " + (teil.isEmpty() ? "–" : "Rundfahrt "
                + teil.get(0).bewertung()));

        p.gleich("Marken: „hinaus“ trifft den gesprochenen Text bei 0:05", "TEXT 5000", marken("hinaus"));
        p.gleich("Marken: die Wortfolge „durch den Hafen“ trifft das Kapitel bei 0:42", "KAPITEL 42000",
                marken("\"durch den Hafen\""));
        p.info("Marken zu „fahren“ (auch ähnliche Worte zählen): " + marken("fahren"));
        p.gleich("Marken: Sonderzeichen im Text der Marke", "TEXT 50000", marken("Kräne Backstein"));
        p.gleich("Marken: was nur im Titel steht, trifft keine Marke", "–", marken("Lübeck"));
    }

    // ================================================================ 5 Nachführen

    private void nachfuehren() throws Exception {
        aendere("UPDATE e1check SET titel = 'Seeschwalben am Deich' WHERE kennung = 'MOEWE'");
        long t0 = System.nanoTime();
        v.ref.commit();
        long ms = ms(t0);
        p.gleich("nur den Titel geändert, Commit (" + ms + " ms): der neue Titel wird gefunden", "MOEWE",
                finde("Seeschwalben", null));
        p.gleich("… der alte nicht mehr", "–", finde("Förde", null));
        aendere("UPDATE e1check SET ort = 'Husum' WHERE kennung = 'MOEWE'");
        v.ref.commit();
        p.gleich("nur die eigene Spalte geändert", "MOEWE · –", finde("Husum", "Ort") + " · " + finde("Kiel", "Ort"));
        try (PreparedStatement ps = v.ref.prepareStatement("UPDATE e1check SET text = ? WHERE kennung = 'MOEWE'")) {
            ps.setString(1, "== KURZBESCHREIBUNG ==\nEin Seenotkreuzer läuft aus.\n");
            ps.executeUpdate();
        }
        v.ref.commit();
        p.gleich("nur den Text geändert", "MOEWE", finde("Seenotkreuzer", "Kurzbeschreibung"));
        p.gleich("die letzte Änderung des Mediums ist gesetzt wie immer (der Trigger der Suche ändert daran nichts)",
                "1", eins("SELECT COUNT(*) FROM e1check WHERE kennung = 'MOEWE' AND geaendert_am IS NOT NULL"));

        aendere("UPDATE e1check SET schlagworte = 'Rettungsring' WHERE kennung = 'MOEWE'");
        v.ref.rollback();
        p.gleich("Rollback: das verworfene Schlagwort ist nicht im Index", "–", finde("Rettungsring", null));

        s.jetzt("Spalte", a -> {
            TabellenDienst.spalte(a, T, new Spalte("NOTIZ", "Notiz", "TEXT", 200, false, null, 0, false));
            return null;
        });
        p.gleich("eine neue Spalte an der angelegten Tabelle: alles gültig, Indizes bereit", "0 · MEDIEN E1CHECK_SX"
                + " INDEXED 0 0 · MARKEN E1CHECK_MARKE_SX INDEXED 0 0", eins("SELECT COUNT(*) FROM user_objects WHERE"
                + " object_name LIKE 'E1CHECK%' AND status <> 'VALID'") + " · " + standText(stand()));
        aendere("UPDATE e1check SET notiz = 'Leihgabe vom Schifffahrtsmuseum' WHERE kennung = 'STRASSE'");
        v.ref.commit();
        p.gleich("… ihr Wert wird gefunden, im eigenen Bereich", "STRASSE", finde("Leihgabe", "Notiz"));

        marke("STRASSE", "TEXT", 7_000, "Bojen und Baken weisen den Weg.");
        v.ref.commit();
        p.gleich("eine neue Marke, Commit: gefunden", "TEXT 7000", marken("Baken"));
        aendere("DELETE FROM e1check WHERE kennung = 'STRASSE'");
        v.ref.commit();
        p.gleich("Medium gelöscht, Commit: weder das Medium noch seine Marke wird gefunden", "– · –",
                finde("Fluß", "Titel") + " · " + marken("Baken"));
        p.gleich("kein Fehler beim Indizieren, nichts ausstehend", "MEDIEN E1CHECK_SX INDEXED 0 0 · MARKEN"
                + " E1CHECK_MARKE_SX INDEXED 0 0", standText(stand()));
    }

    // ================================================================ 6 Pflege

    private void pflege() throws Exception {
        long t0 = System.nanoTime();
        s.jetzt("abgleichen", a -> {
            SucheDienst.abgleichen(a, T);
            return null;
        });
        long abgleich = ms(t0);
        t0 = System.nanoTime();
        s.jetzt("optimieren", a -> {
            SucheDienst.optimieren(a, T);
            return null;
        });
        long optimiert = ms(t0);
        p.gleich("Abgleichen (" + abgleich + " ms) und Optimieren (" + optimiert + " ms) über das Paket: weiter"
                + " gefunden", "HAFEN", finde("Lübeck", null));
        t0 = System.nanoTime();
        s.jetzt("neu aufbauen", a -> {
            SucheDienst.neuAufbauen(a, T);
            return null;
        });
        p.gleich("Neu aufbauen (" + ms(t0) + " ms): beide Indizes wieder bereit", "MEDIEN E1CHECK_SX INDEXED 0 0 ·"
                + " MARKEN E1CHECK_MARKE_SX INDEXED 0 0", standText(stand()));
        p.gleich("… und alles wird wieder gefunden: Medium, Bereich, Marke", "HAFEN · MOEWE · TEXT 5000",
                finde("Rundfahrt", null) + " · " + finde("Husum", "Ort") + " · " + marken("hinaus"));
        p.gleich("… der Trigger ist wieder da: eine Änderung kommt an", "HAFEN", nachAenderung());
        p.pruefe("Pflege einer Tabelle, die es nicht gibt: ORA-20910", scheitert(20910, () -> s.jetzt("abgleichen",
                a -> {
                    SucheDienst.abgleichen(a, "E1GIBTESNICHT");
                    return null;
                })), null);
    }

    private String nachAenderung() throws Exception {
        aendere("UPDATE e1check SET schlagworte = 'Hafen, Schiff, Trave, Barkasse' WHERE kennung = 'HAFEN'");
        v.ref.commit();
        return finde("Barkasse", "Schlagworte");
    }

    // ================================================================ Helfer

    private String finde(String eingabe, String bereich) {
        return suche(Suchausdruck.aus(eingabe), bereich);
    }

    private static String erster(String kennungen) {
        int i = kennungen.indexOf(',');
        return i < 0 || kennungen.startsWith("FEHLER") ? kennungen : kennungen.substring(0, i);
    }

    private String findeRoh(String ausdruck) {
        return suche(Suchausdruck.roh(ausdruck), null);
    }

    private String suche(Suchausdruck q, String bereich) {
        try {
            List<Treffer> t = s.jetzt("Medien", a -> SucheDienst.medien(a, T, q, bereich, 20));
            return t.isEmpty() ? "–" : kennungen(t);
        } catch (SQLException x) {
            return "FEHLER " + SucheDienst.meldung(x);
        } catch (Exception x) {
            return "FEHLER " + x;
        }
    }

    private String marken(String eingabe) {
        try {
            List<Markentreffer> m = s.jetzt("Marken", a -> SucheDienst.marken(a, T, Suchausdruck.aus(eingabe), 50));
            StringBuilder b = new StringBuilder();
            for (Markentreffer t : m) {
                b.append(b.length() == 0 ? "" : ", ").append(t.art()).append(' ').append(t.abMs());
            }
            return b.length() == 0 ? "–" : b.toString();
        } catch (SQLException x) {
            return "FEHLER " + SucheDienst.meldung(x);
        } catch (Exception x) {
            return "FEHLER " + x;
        }
    }

    private static String kennungen(List<Treffer> t) {
        StringBuilder b = new StringBuilder();
        for (Treffer x : t) {
            b.append(b.length() == 0 ? "" : ", ").append(x.kennung());
        }
        return b.toString();
    }

    private List<Index> stand() throws Exception {
        List<Index> l = new ArrayList<>();
        for (Index i : s.jetzt("Stand", SucheDienst::stand)) {
            if (T.equals(i.tabelle())) {
                l.add(i);
            }
        }
        return l;
    }

    private static String standText(List<Index> l) {
        StringBuilder b = new StringBuilder();
        for (Index i : l) {
            b.append(b.length() == 0 ? "" : " · ").append(i.teil()).append(' ').append(i.name()).append(' ')
                    .append(i.zustand()).append(' ').append(i.ausstehend()).append(' ').append(i.fehler());
        }
        return b.length() == 0 ? "kein Index" : b.toString();
    }

    private String bereicheVergleichen() throws SQLException {
        StringBuilder b = new StringBuilder();
        for (String n : new String[] {"Gesprochener Text", "SIEHE AUCH", "kurzbeschreibung", "2 Wege", "_intern",
            "Maße", "Größe (cm)", "  Ort ", "Über-Sicht", "a#b", "x".repeat(150)}) {
            String db = eins("SELECT mdb_suche.bereich(?) FROM dual", n);
            String studio = Suchausdruck.bereich(n);
            if (studio == null ? db != null : !studio.equals(db)) {
                b.append(b.length() == 0 ? "" : "; ").append(n.length() > 30 ? n.substring(0, 30) + "…" : n)
                        .append(": Studio ").append(studio).append(", Datenbank ").append(db);
            }
        }
        return b.length() == 0 ? "gleich" : b.toString();
    }

    private static String bereicheIn(String dok) {
        List<String> l = new ArrayList<>();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("<([A-Z0-9_]+)>").matcher(dok);
        while (m.find()) {
            if (!l.contains(m.group(1))) {
                l.add(m.group(1));
            }
        }
        return String.join(", ", l);
    }

    private void medium(String kennung, String titel, String art, String schlagworte, String ort, String thema,
            String text) throws SQLException {
        try (PreparedStatement ps = v.ref.prepareStatement("INSERT INTO e1check (kennung, titel, art, schlagworte,"
                + " sprache, ort, thema, text) VALUES (?, ?, ?, ?, 'de', ?, ?, ?)")) {
            ps.setString(1, kennung);
            ps.setString(2, titel);
            ps.setString(3, art);
            ps.setString(4, schlagworte);
            ps.setString(5, ort);
            ps.setString(6, thema);
            ps.setString(7, text);
            ps.executeUpdate();
        }
    }

    private void marke(String kennung, String art, long abMs, String text) throws SQLException {
        try (PreparedStatement ps = v.ref.prepareStatement("INSERT INTO e1check_marke (medium_id, art, ab_ms, text)"
                + " SELECT medium_id, ?, ?, ? FROM e1check WHERE kennung = ?")) {
            ps.setString(1, art);
            ps.setLong(2, abMs);
            ps.setString(3, text);
            ps.setString(4, kennung);
            ps.executeUpdate();
        }
    }

    private void aendere(String sql) throws SQLException {
        try (PreparedStatement ps = v.ref.prepareStatement(sql)) {
            ps.executeUpdate();
        }
    }

    private boolean scheitert(int code, Lauf lauf) {
        try {
            lauf.laufen();
            return false;
        } catch (SQLException x) {
            return x.getErrorCode() == code;
        } catch (Exception x) {
            return x.getCause() instanceof SQLException q && q.getErrorCode() == code;
        }
    }

    private void schritt(String titel, Lauf lauf) {
        p.abschnitt(titel);
        try {
            lauf.laufen();
        } catch (Throwable t) {
            p.ausnahme(titel, t);
            try {
                v.ref.rollback();
            } catch (SQLException ignoriert) {
                // die nächste Anweisung zeigt es
            }
        }
    }

    /** Entfernt die Mediatabelle des Laufs. */
    private void aufraeumen(boolean melden) throws Exception {
        v.ref.rollback();
        s.jetzt("zurück", a -> a.ausfuehren("ROLLBACK"));
        if (!"0".equals(eins("SELECT COUNT(*) FROM mdb_mediatabelle WHERE name = '" + T + "'"))) {
            s.jetzt("aufräumen", a -> {
                TabellenDienst.entfernen(a, T, true);
                return null;
            });
            if (melden) {
                p.info("Rest eines früheren Laufs entfernt: " + T);
            }
        }
    }

    private String schnappschuss() throws SQLException {
        return eins("SELECT (SELECT COUNT(*) FROM mdb_mediatabelle) || ' Mediatabellen, ' || (SELECT COUNT(*)"
                + " FROM mdb_spalte) || ' Spalten, ' || (SELECT COUNT(*) FROM user_objects) || ' Objekte, ' ||"
                + " (SELECT COUNT(*) FROM ctx_user_indexes) || ' Text-Indizes, ' || (SELECT COUNT(*) FROM"
                + " user_recyclebin) || ' im Papierkorb' FROM dual");
    }

    private String erklaervideo() throws SQLException {
        return eins("SELECT (SELECT COUNT(*) FROM erklaervideo) || '/' || (SELECT COUNT(*) FROM erklaervideo_fassung)"
                + " || '/' || (SELECT COUNT(*) FROM erklaervideo_marke) || '/' || (SELECT TO_CHAR(MAX(NVL(geaendert_am,"
                + " angelegt_am)), 'YYYYMMDDHH24MISS') FROM erklaervideo) FROM dual");
    }

    private String eins(String sql, Object... binde) throws SQLException {
        try (PreparedStatement ps = v.ref.prepareStatement(sql)) {
            for (int i = 0; i < binde.length; i++) {
                ps.setObject(i + 1, binde[i]);
            }
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }

    private List<String[]> zeilen(String sql) throws SQLException {
        List<String[]> l = new ArrayList<>();
        try (PreparedStatement ps = v.ref.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                l.add(new String[] {rs.getString(1)});
            }
        }
        return l;
    }

    private static String verbinde(List<String[]> zeilen, String trenner) {
        StringBuilder b = new StringBuilder();
        for (String[] z : zeilen) {
            b.append(b.length() == 0 ? "" : trenner).append(z[0]);
        }
        return b.toString();
    }

    private static String kurz(String s, int n) {
        return s == null ? "–" : s.length() > n ? s.substring(0, n) + " …" : s;
    }

    private static long ms(long t0) {
        return (System.nanoTime() - t0) / 1_000_000L;
    }
}
