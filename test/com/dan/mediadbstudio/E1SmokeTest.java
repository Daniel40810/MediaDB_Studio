package com.dan.mediadbstudio;

import com.dan.mediadbstudio.ablage.Ablage;
import com.dan.mediadbstudio.suche.Suchausdruck;
import com.dan.mediadbstudio.suche.SucheDienst;
import com.dan.mediadbstudio.suche.SucheDienst.Index;
import com.dan.mediadbstudio.suche.SucheDienst.Markentreffer;
import com.dan.mediadbstudio.suche.SucheDienst.Treffer;
import com.dan.mediadbstudio.verbindung.Profil;
import com.dan.mediadbstudio.verbindung.Sitzung;
import com.dan.mediadbstudio.verbindung.Verbindungen;
import java.io.File;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Stufe E1 – die Volltextsuche ohne Datenbank: der Suchausdruck, der Dienst gegen den Stellvertreter
 * {@link FakeJdbc} und die Skripte unter {@code db/}.
 *
 * <ol>
 *   <li>Suchausdruck: Stufenfolge, Wortfolge, Ausschluss, Bereich, Sonderzeichen, der rohe Ausdruck.</li>
 *   <li>Bereichsnamen nach derselben Regel wie {@code mdb_suche.bereich}.</li>
 *   <li>SucheDienst: welche Anweisungen er stellt, was er aus den Zeilen macht, was er tut, wenn der
 *       Textausschnitt scheitert.</li>
 *   <li>Versionen und Skripte: Jede Datei, die Installation und Nachtrag aufrufen, ist da.</li>
 * </ol>
 *
 * <p>Ob Oracle Text mit den Abfragen findet, was es soll, prüft {@code E1Check} an der Datenbank.</p>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6). Braucht keine Datenbank und keinen Bildschirm; die
 * eigene Ablage in {@code ~/.mediadbstudio} bleibt unberührt. Protokoll: {@code docs/pruefung/e1_smoketest.txt}.</p>
 */
public final class E1SmokeTest {

    private static final String KOPF = "<query><textquery grammar=\"CONTEXT\"><progression>";
    private static final String FUSS = "</progression></textquery><score datatype=\"INTEGER\"/></query>";

    private E1SmokeTest() {
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("mediadbstudio-e1-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        Pruefer p = new Pruefer("MediaDB_Studio · E1 SmokeTest – Volltextsuche, ohne Datenbank");
        try {
            ausdruck(p);
            bereiche(p);
            dienst(p);
            skripte(p);
        } catch (Throwable t) {
            p.ausnahme("Ablauf", t);
        }
        System.exit(p.ende("e1_smoketest.txt"));
    }

    // ================================================================ 1 Suchausdruck

    private static void ausdruck(Pruefer p) {
        p.abschnitt("1 Suchausdruck");
        Suchausdruck zwei = Suchausdruck.aus("Hafen Lübeck");
        p.gleich("zwei Worte: fünf Stufen – Wortfolge, alle, Wortstamm, ähnlich, Wortteil", List.of(
                "({Hafen} {Lübeck})", "({Hafen} AND {Lübeck})", "(${Hafen} AND ${Lübeck})",
                "(?{Hafen} AND ?{Lübeck})", "(%Hafen% AND %Lübeck%)"), zwei.stufen(null));
        p.gleich("als Abfrage: eine Stufenfolge für Oracle Text", KOPF + "<seq>({Hafen} {Lübeck})</seq>"
                + "<seq>({Hafen} AND {Lübeck})</seq><seq>(${Hafen} AND ${Lübeck})</seq>"
                + "<seq>(?{Hafen} AND ?{Lübeck})</seq><seq>(%Hafen% AND %Lübeck%)</seq>" + FUSS, zwei.fuerMedien(null));
        p.gleich("ein Wort: vier Stufen, keine Wortfolge, keine Klammern", List.of("{Rundfahrt}", "${Rundfahrt}",
                "?{Rundfahrt}", "%Rundfahrt%"), Suchausdruck.aus("  Rundfahrt ").stufen(null));
        p.gleich("ein kurzes Wort: kein Wortteil, die Stufe fällt weg", List.of("{ab}", "${ab}", "?{ab}"),
                Suchausdruck.aus("ab").stufen(null));
        p.gleich("ein Wort mit Punkt oder Bindestrich: kein Wortteil", List.of("({H.264} {Query-Labor})",
                "({H.264} AND {Query-Labor})", "(${H.264} AND ${Query-Labor})", "(?{H.264} AND ?{Query-Labor})"),
                Suchausdruck.aus("H.264 Query-Labor").stufen(null));

        Suchausdruck folge = Suchausdruck.aus("„durch den Hafen“ Lübeck -Kiel -\"alte Speicher\"");
        p.gleich("Wortfolge in Anführungszeichen, zwei Ausschlüsse", "[Teil[text=durch den Hafen, wortfolge=true,"
                + " ohne=false], Teil[text=Lübeck, wortfolge=false, ohne=false], Teil[text=Kiel, wortfolge=false,"
                + " ohne=true], Teil[text=alte Speicher, wortfolge=true, ohne=true]]", folge.teile().toString());
        p.gleich("… die Wortfolge bleibt in jeder Stufe wörtlich, die Ausschlüsse hängen an jeder Stufe", List.of(
                "({durch den Hafen} {Lübeck}) NOT ({Kiel} OR {alte Speicher})",
                "({durch den Hafen} AND {Lübeck}) NOT ({Kiel} OR {alte Speicher})",
                "({durch den Hafen} AND ${Lübeck}) NOT ({Kiel} OR {alte Speicher})",
                "({durch den Hafen} AND ?{Lübeck}) NOT ({Kiel} OR {alte Speicher})",
                "({durch den Hafen} AND %Lübeck%) NOT ({Kiel} OR {alte Speicher})"), folge.stufen(null));
        p.gleich("Bereich: jede Stufe gilt nur dort", List.of("({Hafen}) WITHIN GESPROCHENER_TEXT",
                "(${Hafen}) WITHIN GESPROCHENER_TEXT", "(?{Hafen}) WITHIN GESPROCHENER_TEXT",
                "(%Hafen%) WITHIN GESPROCHENER_TEXT"), Suchausdruck.aus("Hafen").stufen("Gesprochener Text"));
        p.gleich("Bereich und Ausschluss", "((${Hafen}) WITHIN TITEL) NOT {Kiel}",
                Suchausdruck.aus("Hafen -Kiel").stufen("titel").get(1));
        p.gleich("für die Marken: dieselbe Stufenfolge ohne Bereich", zwei.fuerMedien(null), zwei.fuerMarken());
        p.gleich("für den Textausschnitt: Wortstamm oder Wortteil, mit ODER", "${Schiffe} OR %Schiffe% OR ${fahren}"
                + " OR %fahren% OR {alte Speicher}", Suchausdruck.aus("Schiffe fahren \"alte Speicher\" -Kiel")
                .fuerAusschnitt());

        Suchausdruck wild = Suchausdruck.aus("C++ a&b <aus {near} within AND (Hafen Hafen? \\x ++ -");
        List<String> worte = new ArrayList<>();
        for (Suchausdruck.Teil t : wild.teile()) {
            worte.add(t.text());
        }
        p.gleich("Sonderzeichen: { } < > & \\ fallen weg, Zeichen ohne Buchstaben auch", List.of("C++", "a b", "aus",
                "near", "within", "AND", "(Hafen", "Hafen?", "x"), worte);
        String abfrage = wild.fuerMedien(null);
        String innen = abfrage.substring(KOPF.length(), abfrage.length() - FUSS.length()).replace("<seq>", "")
                .replace("</seq>", "");
        p.pruefe("… in der Abfrage steht außerhalb der Vorlage kein < und kein &", !innen.contains("<")
                && !innen.contains("&") && !innen.contains("\\"), innen.length() + " Zeichen");
        p.pruefe("… Operatorwörter stehen in geschweiften Klammern", abfrage.contains("{near}")
                && abfrage.contains("{within}") && abfrage.contains("{AND}") && abfrage.contains("{(Hafen}"), null);

        p.gleich("nichts eingegeben", "Es fehlt ein Suchwort.", Suchausdruck.aus("   ").problem());
        p.gleich("nur ausgeschlossen", "Es fehlt ein Suchwort – nur ausschließen geht nicht.",
                Suchausdruck.aus("-Kiel").problem());
        p.pruefe("ohne Suchwort gibt es keine Abfrage", wirft(() -> Suchausdruck.aus("-Kiel").fuerMedien(null)), null);
        p.gleich("mit Suchwort: kein Problem", null, zwei.problem());

        Suchausdruck roh = Suchausdruck.roh(" Hafen NEAR Lübeck ");
        p.gleich("roher Ausdruck: unverändert", "Hafen NEAR Lübeck", roh.fuerMedien(null));
        p.gleich("roher Ausdruck mit Bereich", "(Hafen NEAR Lübeck) WITHIN TITEL", roh.fuerMedien("Titel"));
        p.gleich("roher Ausdruck für Marken und Ausschnitt", "Hafen NEAR Lübeck|Hafen NEAR Lübeck",
                roh.fuerMarken() + "|" + roh.fuerAusschnitt());
        p.gleich("leerer roher Ausdruck", "Der Ausdruck ist leer.", Suchausdruck.roh(" ").problem());
    }

    // ================================================================ 2 Bereiche

    private static void bereiche(Pruefer p) {
        p.abschnitt("2 Bereichsnamen");
        String[][] soll = {{"Gesprochener Text", "GESPROCHENER_TEXT"}, {"SIEHE AUCH", "SIEHE_AUCH"},
            {"kurzbeschreibung", "KURZBESCHREIBUNG"}, {"2024", "X_2024"}, {"_intern", "X__INTERN"},
            {"Maße", "MA_E"}, {"Größe (cm)", "GR__E__CM_"}, {"  Ort ", "ORT"}, {"Über-Sicht", "_BER_SICHT"}};
        StringBuilder falsch = new StringBuilder();
        for (String[] s : soll) {
            String ist = Suchausdruck.bereich(s[0]);
            String erwartet = s[1].startsWith("_") ? "X_" + s[1] : s[1];
            if (!erwartet.equals(ist)) {
                falsch.append(s[0]).append(" → ").append(ist).append(" statt ").append(erwartet).append("; ");
            }
        }
        p.pruefe(soll.length + " Namen: Großbuchstaben, sonst _, vor Ziffer oder _ am Anfang ein X_",
                falsch.length() == 0, falsch.toString());
        p.gleich("leerer Name", null, Suchausdruck.bereich("  "));
        p.gleich("höchstens 100 Zeichen", 100, Suchausdruck.bereich("a".repeat(150)).length());
    }

    // ================================================================ 3 Dienst

    private static void dienst(Pruefer p) throws Exception {
        p.abschnitt("3 SucheDienst gegen den Stellvertreter");
        FakeJdbc fake = new FakeJdbc();
        Verbindungen v = new Verbindungen(fake.fabrik());
        Sitzung s = v.oeffnen(Profil.vorschlag(), "x".toCharArray());
        try {
            fake.antwort("ctx_doc.snippet(index_name", (q, b) -> FakeJdbc.zeilen(
                    new Object[] {new BigDecimal(7), "HAFEN", "Hafenrundfahrt in Lübeck", "FILM", new BigDecimal(82),
                        "Das Schiff [[fährt]] durch den\n[[Hafen]]. … Speicher &amp; Kräne &lt;aus Backstein&gt;."},
                    new Object[] {new BigDecimal(9), "MOEWE", "Möwen über der Förde", "BILD", new BigDecimal(3),
                        null}));
            fake.vergessen();
            Suchausdruck q = Suchausdruck.aus("Schiffe Hafen");
            List<Treffer> t = s.jetzt("Medien", a -> SucheDienst.medien(a, "erklaervideo", q, "Kurzbeschreibung", 50));
            FakeJdbc.Anweisung an = letzte(fake, "contains(");
            p.pruefe("Medien: eine Anweisung mit CONTAINS auf der Ankerspalte, Bewertung, Ausschnitt und Grenze",
                    an != null && an.sql().contains("FROM ERKLAERVIDEO m WHERE CONTAINS(m.kennung, ?, 1) > 0")
                    && an.sql().contains("ORDER BY SCORE(1) DESC, m.kennung") && an.sql().contains("ROWNUM <= ?")
                    && an.sql().contains("textkey => TO_CHAR(t.medium_id)"), an == null ? "keine" : an.sql());
            p.gleich("… gebunden: Index, Abfrage für den Ausschnitt, Marken, Trenner, Abfrage, Grenze", List.of(
                    "ERKLAERVIDEO_SX", q.fuerAusschnitt(), "[[", "]]", " … ", q.fuerMedien("KURZBESCHREIBUNG"), 50)
                    .toString(), an == null ? null : an.binde().toString());
            p.gleich("… zwei Treffer in der Reihenfolge der Datenbank", "HAFEN 82, MOEWE 3", t.get(0).kennung() + " "
                    + t.get(0).bewertung() + ", " + t.get(1).kennung() + " " + t.get(1).bewertung());
            p.gleich("… der Ausschnitt: eine Zeile, Sonderzeichen zurückübersetzt", "Das Schiff [[fährt]] durch den"
                    + " [[Hafen]]. … Speicher & Kräne <aus Backstein>.", t.get(0).ausschnitt());
            p.gleich("… in Stücken: Text und gefundenes Wort im Wechsel", List.of("Das Schiff ", "fährt",
                    " durch den ", "Hafen", ". … Speicher & Kräne <aus Backstein>."),
                    SucheDienst.stuecke(t.get(0).ausschnitt()));
            p.gleich("… ein Treffer ohne Ausschnitt bleibt ohne", null, t.get(1).ausschnitt());
            p.gleich("… Stücke ohne Ausschnitt: keine", 0, SucheDienst.stuecke(null).size());

            fake.scheitert("ctx_doc.snippet(index_name", "ORA-20000: Oracle Text-Fehler:\nDRG-50900: Fehler bei"
                    + " Textabfrageparser\nORA-06512: in \"CTXSYS.CTX_DOC\", Zeile 2301");
            fake.antwort("t.bewertung from (select m.medium_id", (x, b) -> FakeJdbc.zeilen(new Object[] {
                new BigDecimal(7), "HAFEN", "Hafenrundfahrt in Lübeck", "FILM", new BigDecimal(40)}));
            fake.vergessen();
            Suchausdruck roh = Suchausdruck.roh("Hafen NEAR Lübeck");
            List<Treffer> ohne = s.jetzt("Medien", a -> SucheDienst.medien(a, "ERKLAERVIDEO", roh, null, 10));
            p.gleich("scheitert nur der Textausschnitt: dieselbe Suche noch einmal ohne ihn", "1 · HAFEN · null · 2",
                    ohne.size() + " · " + ohne.get(0).kennung() + " · " + ohne.get(0).ausschnitt() + " · "
                    + zaehle(fake, "contains("));

            fake.scheitert("contains(m.kennung", "ORA-29902: Fehler bei der Ausführung von Routine ODCIIndexStart()\n"
                    + "ORA-20000: Oracle Text error:\nDRG-50901: Syntaxfehler bei Textabfrageparser in Zeile 1,"
                    + " Spalte 10");
            SQLException fehler = null;
            try {
                s.jetzt("Medien", a -> SucheDienst.medien(a, "ERKLAERVIDEO", Suchausdruck.roh("Hafen AND"), null, 10));
            } catch (SQLException x) {
                fehler = x;
            }
            p.gleich("scheitert die Suche selbst, kommt die Meldung von Oracle Text in einem Satz", "DRG-50901:"
                    + " Syntaxfehler bei Textabfrageparser in Zeile 1, Spalte 10", fehler == null ? null
                    : SucheDienst.meldung(fehler));

            fake.antwort("from erklaervideo_marke where contains(text", (x, b) -> FakeJdbc.zeilen(
                    new Object[] {new BigDecimal(7), "TEXT", new BigDecimal(5000), "Wir legen ab und fahren hinaus.",
                        new BigDecimal(12)},
                    new Object[] {new BigDecimal(7), "KAPITEL", new BigDecimal(42000), "Durch den Hafen",
                        new BigDecimal(9)}));
            fake.vergessen();
            List<Markentreffer> m = s.jetzt("Marken", a -> SucheDienst.marken(a, "ERKLAERVIDEO", q, 200));
            FakeJdbc.Anweisung am = letzte(fake, "erklaervideo_marke");
            p.pruefe("Marken: CONTAINS auf dem Text der Marken, nach Medium und Zeit", am != null
                    && am.sql().contains("FROM ERKLAERVIDEO_marke WHERE CONTAINS(text, ?, 1) > 0 ORDER BY medium_id,"
                    + " ab_ms") && am.binde().toString().equals(List.of(q.fuerMarken(), 200).toString()),
                    am == null ? "keine" : am.sql() + " " + am.binde());
            p.gleich("… zwei Marken mit ihrer Stelle", "7 TEXT 5000 12, 7 KAPITEL 42000 9", m.get(0).mediumId() + " "
                    + m.get(0).art() + " " + m.get(0).abMs() + " " + m.get(0).bewertung() + ", " + m.get(1).mediumId()
                    + " " + m.get(1).art() + " " + m.get(1).abMs() + " " + m.get(1).bewertung());

            fake.antwort("from mdb_suche_v", (x, b) -> FakeJdbc.zeilen(
                    new Object[] {"ERKLAERVIDEO", "MEDIEN", "ERKLAERVIDEO_SX", "INDEXED", new BigDecimal(0),
                        new BigDecimal(0), null},
                    new Object[] {"ERKLAERVIDEO", "MARKEN", "ERKLAERVIDEO_MARKE_SX", "FAILED", new BigDecimal(3),
                        new BigDecimal(1), "DRG-12604"}));
            List<Index> st = s.jetzt("Stand", SucheDienst::stand);
            p.gleich("Stand: je Index Zustand, Ausstehendes und Fehler", "MEDIEN bereit 0 0 · MARKEN nicht bereit 3 1"
                    + " DRG-12604", st.get(0).teil() + (st.get(0).bereit() ? " bereit " : " nicht bereit ")
                    + st.get(0).ausstehend() + " " + st.get(0).fehler() + " · " + st.get(1).teil()
                    + (st.get(1).bereit() ? " bereit " : " nicht bereit ") + st.get(1).ausstehend() + " "
                    + st.get(1).fehler() + " " + st.get(1).letzterFehler());

            fake.vergessen();
            s.jetzt("Pflege", a -> {
                SucheDienst.abgleichen(a, "ERKLAERVIDEO");
                SucheDienst.optimieren(a, "ERKLAERVIDEO");
                SucheDienst.neuAufbauen(a, "ERKLAERVIDEO");
                return null;
            });
            List<String> rufe = new ArrayList<>();
            for (FakeJdbc.Anweisung a : fake.ausgefuehrt()) {
                if (a.sql().startsWith("BEGIN mdb_suche")) {
                    rufe.add(a.sql() + " " + a.binde());
                }
            }
            p.gleich("Pflege: drei Aufrufe des Pakets MDB_SUCHE", List.of("BEGIN mdb_suche.abgleichen(?); END;"
                    + " [ERKLAERVIDEO]", "BEGIN mdb_suche.optimieren(?); END; [ERKLAERVIDEO]",
                    "BEGIN mdb_suche.neu_aufbauen(?); END; [ERKLAERVIDEO]"), rufe);
            p.pruefe("ein Name, der keiner ist, kommt nicht in eine Anweisung", wirft(() -> s.jetzt("Medien",
                    a -> SucheDienst.medien(a, "x; DROP TABLE y", q, null, 10))), null);
        } finally {
            v.schliessen();
        }
    }

    // ================================================================ 4 Versionen und Skripte

    private static void skripte(Pruefer p) throws Exception {
        p.abschnitt("4 Versionen und Skripte");
        p.pruefe("Studio ab 0.9.0; das Schema steht seit E3 mindestens auf 0.5.1", Version.mindestens("0.9.0")
                && Version.SCHEMA_ERWARTET.compareTo("0.5.1") >= 0, Version.STUDIO + " · " + Version.SCHEMA_ERWARTET + " · "
                + Version.SCHEMA_STAND);
        File db = new File("db");
        if (!db.isDirectory()) {
            p.info("Der Ordner db/ liegt nicht im Arbeitsverzeichnis – die Skripte werden nicht geprüft.");
            return;
        }
        String info = lies(new File(db, "20_katalog/20_mdb_info.sql"));
        p.pruefe("mdb_info nennt dieselbe Version und denselben Stand wie das Studio", info.contains("c_version   "
                + "CONSTANT VARCHAR2(20) := '" + Version.SCHEMA_ERWARTET + "'") && info.contains("c_stand     CONSTANT"
                + " VARCHAR2(20) := '" + Version.SCHEMA_STAND + "'"), null);
        for (String skript : List.of("install.sql", Pruefstand.NACHTRAG, "laden.sql")) {
            List<String> fehlt = new ArrayList<>();
            int n = 0;
            Matcher m = Pattern.compile("(?m)^@(db/\\S+\\.sql)\\s*$").matcher(lies(new File(db, skript)));
            while (m.find()) {
                n++;
                if (!new File(m.group(1)).isFile()) {
                    fehlt.add(m.group(1));
                }
            }
            p.pruefe("db/" + skript + ": jede der " + n + " aufgerufenen Dateien ist da", n > 0 && fehlt.isEmpty(),
                    fehlt.toString());
        }
        String nachtrag = lies(new File(db, Pruefstand.NACHTRAG));
        String install = lies(new File(db, "install.sql"));
        p.pruefe("Installation und Nachtrag übersetzen MDB_SUCHE vor MDB_TABELLEN", vor(install,
                "32a_mdb_suche.sql", "33_mdb_tabellen.sql") && vor(nachtrag, "32a_mdb_suche.sql",
                "33_mdb_tabellen.sql"), null);
        p.pruefe("der Nachtrag hält an, bevor er etwas ändert, wenn das Recht auf CTX_DDL fehlt", vor(nachtrag,
                "MEDIADB fehlt EXECUTE auf CTXSYS.CTX_DDL", "@db/20_katalog/20_mdb_info.sql"), null);
        p.pruefe("das Recht steht in der Installation und im Teil für SYSTEM", lies(new File(db,
                "10_fundament/13_benutzer.sql")).contains("GRANT EXECUTE ON ctxsys.ctx_ddl TO mediadb")
                && lies(new File(db, "nachtrag_0.5.0_system.sql")).contains("GRANT EXECUTE ON ctxsys.ctx_ddl TO"
                + " mediadb;"), null);
        String suche = lies(new File(db, "30_generator/32a_mdb_suche.sql"));
        p.pruefe("MDB_SUCHE: Paket, Prozedur für Oracle Text und Sicht", suche.contains("CREATE OR REPLACE PACKAGE"
                + " BODY mdb_suche") && suche.contains("CREATE OR REPLACE PROCEDURE mdb_suchdok(rid IN ROWID, tlob IN"
                + " OUT NOCOPY CLOB)") && suche.contains("CREATE OR REPLACE VIEW mdb_suche_v"), null);
        p.pruefe("der Generator hängt die Anweisungen der Suche an und richtet vorher ein", lies(new File(db,
                "30_generator/33_mdb_tabellen.sql")).contains("mdb_suche.anweisungen(p_tabelle.name)")
                && lies(new File(db, "30_generator/33_mdb_tabellen.sql")).contains("mdb_suche.einrichten;"), null);
        p.pruefe("die überholten Nachträge verweisen auf den neuesten und ändern nichts", lies(new File(db,
                "nachtrag_0.4.1.sql")).contains("@db/" + Pruefstand.NACHTRAG) && !lies(new File(db, "nachtrag_0.4.1.sql"))
                .contains("\n@db/") && !lies(new File(db, "nachtrag_0.5.0.sql")).contains("\n@db/"), null);
    }

    // ================================================================ Helfer

    private interface Lauf {
        void laufen() throws Exception;
    }

    private static boolean wirft(Lauf l) {
        try {
            l.laufen();
            return false;
        } catch (IllegalArgumentException | IllegalStateException x) {
            return true;
        } catch (Exception x) {
            return x.getCause() instanceof IllegalArgumentException || x.getCause() instanceof IllegalStateException;
        }
    }

    private static FakeJdbc.Anweisung letzte(FakeJdbc fake, String teil) {
        FakeJdbc.Anweisung aus = null;
        for (FakeJdbc.Anweisung a : fake.ausgefuehrt()) {
            if (a.sql().toLowerCase(java.util.Locale.ROOT).contains(teil)) {
                aus = a;
            }
        }
        return aus;
    }

    private static int zaehle(FakeJdbc fake, String teil) {
        int n = 0;
        for (FakeJdbc.Anweisung a : fake.ausgefuehrt()) {
            if (a.sql().toLowerCase(java.util.Locale.ROOT).contains(teil)) {
                n++;
            }
        }
        return n;
    }

    private static boolean vor(String text, String erst, String dann) {
        int a = text.indexOf(erst);
        int b = text.indexOf(dann);
        return a >= 0 && b > a;
    }

    private static String lies(File f) throws Exception {
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }
}
