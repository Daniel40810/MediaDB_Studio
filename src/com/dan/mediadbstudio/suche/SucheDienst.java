package com.dan.mediadbstudio.suche;

import com.dan.mediadbstudio.verbindung.Abfrage;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Die Volltextsuche an der Datenbank (Stufe E1): Treffer in den Medien mit Textausschnitt, Treffer in den Marken
 * mit ihrer Stelle im Film, dazu Stand und Pflege der Indizes. Die Indizes gehören dem Paket {@code MDB_SUCHE};
 * dieser Dienst fragt nur und ruft dessen Unterprogramme.
 */
public final class SucheDienst {

    /** Vor und hinter einem gefundenen Wort im Textausschnitt. */
    public static final String AN = "[[";
    public static final String AUS = "]]";
    /** Zwischen zwei Stücken eines Textausschnitts. */
    public static final String TRENNER = " … ";

    private static final Pattern NAME = Pattern.compile("[A-Z][A-Z0-9_]{0,29}");

    /**
     * Ein Medium, das die Suche gefunden hat.
     *
     * @param bewertung  1 bis 100; die Stufe der Abfrage, die gegriffen hat, bestimmt den Bereich
     * @param ausschnitt Text um die gefundenen Worte, diese zwischen {@link #AN} und {@link #AUS}; {@code null},
     *                   wenn Oracle Text keinen liefert
     */
    public record Treffer(String tabelle, long mediumId, String kennung, String titel, String art, int bewertung,
            String ausschnitt) {
    }

    /** Eine Marke, die die Suche gefunden hat: die Stelle im Film. */
    public record Markentreffer(String tabelle, long mediumId, String art, long abMs, String text, int bewertung) {
    }

    /** Stand eines der beiden Indizes einer Mediatabelle ({@code teil}: MEDIEN oder MARKEN). */
    public record Index(String tabelle, String teil, String name, String zustand, long ausstehend, long fehler,
            String letzterFehler) {

        public boolean bereit() {
            return "INDEXED".equals(zustand);
        }
    }

    private SucheDienst() {
    }

    /**
     * Sucht in den Medien einer Mediatabelle, die besten zuerst.
     *
     * @param bereich    Bereich (Spalte oder Abschnitt der Textdatei) oder {@code null} für alles
     * @param hoechstens so viele Treffer höchstens
     */
    public static List<Treffer> medien(Abfrage a, String tabelle, Suchausdruck s, String bereich, int hoechstens)
            throws SQLException {
        String t = name(tabelle);
        String abfrage = s.fuerMedien(bereich);
        String innen = "(SELECT m.medium_id, m.kennung, m.titel, m.art, SCORE(1) AS bewertung FROM " + t
                + " m WHERE CONTAINS(m.kennung, ?, 1) > 0 ORDER BY SCORE(1) DESC, m.kennung) t WHERE ROWNUM <= ?";
        try {
            return a.liste("SELECT t.medium_id, t.kennung, t.titel, t.art, t.bewertung, ctx_doc.snippet(index_name"
                    + " => ?, textkey => TO_CHAR(t.medium_id), text_query => ?, starttag => ?, endtag => ?,"
                    + " separator => ?) FROM " + innen, rs -> new Treffer(tabelle, rs.getLong(1), rs.getString(2),
                    rs.getString(3), rs.getString(4), rs.getInt(5), lesbar(rs.getString(6))), t + "_SX",
                    s.fuerAusschnitt(), AN, AUS, TRENNER, abfrage, hoechstens);
        } catch (SQLException x) {
            if (!ausschnittFehlt(x)) {
                throw x;
            }
            // Die Abfrage findet, aber CTX_DOC.SNIPPET nimmt sie nicht (etwa ein roher Ausdruck): ohne Ausschnitt.
            return a.liste("SELECT t.medium_id, t.kennung, t.titel, t.art, t.bewertung FROM " + innen,
                    rs -> new Treffer(tabelle, rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4),
                            rs.getInt(5), null), abfrage, hoechstens);
        }
    }

    /** Sucht in den Marken einer Mediatabelle; geordnet nach Medium und Zeit. */
    public static List<Markentreffer> marken(Abfrage a, String tabelle, Suchausdruck s, int hoechstens)
            throws SQLException {
        String t = name(tabelle);
        return a.liste("SELECT k.medium_id, k.art, k.ab_ms, k.text, k.bewertung FROM (SELECT medium_id, art, ab_ms,"
                + " text, SCORE(1) AS bewertung FROM " + t + "_marke WHERE CONTAINS(text, ?, 1) > 0 ORDER BY"
                + " medium_id, ab_ms, art) k WHERE ROWNUM <= ?", rs -> new Markentreffer(tabelle, rs.getLong(1),
                rs.getString(2), rs.getLong(3), rs.getString(4), rs.getInt(5)), s.fuerMarken(), hoechstens);
    }

    /** Stand aller Indizes, geordnet nach Mediatabelle; eine Mediatabelle ohne Index fehlt in der Liste. */
    public static List<Index> stand(Abfrage a) throws SQLException {
        return a.liste("SELECT tabelle, teil, index_name, zustand, ausstehend, fehler, letzter_fehler FROM"
                + " mdb_suche_v ORDER BY tabelle, teil DESC", rs -> new Index(rs.getString(1), rs.getString(2),
                rs.getString(3), rs.getString(4), rs.getLong(5), rs.getLong(6), rs.getString(7)));
    }

    /** Führt nach, was aussteht. */
    public static void abgleichen(Abfrage a, String tabelle) throws SQLException {
        a.ausfuehren("BEGIN mdb_suche.abgleichen(?); END;", tabelle);
    }

    public static void optimieren(Abfrage a, String tabelle) throws SQLException {
        a.ausfuehren("BEGIN mdb_suche.optimieren(?); END;", tabelle);
    }

    /** Entfernt beide Indizes und legt sie neu an. */
    public static void neuAufbauen(Abfrage a, String tabelle) throws SQLException {
        a.ausfuehren("BEGIN mdb_suche.neu_aufbauen(?); END;", tabelle);
    }

    /** Das Suchdokument eines Mediums, wie der Index es sieht. */
    public static String dokument(Abfrage a, String tabelle, long mediumId) throws SQLException {
        return a.text("SELECT mdb_suche.dokument_von(?, ?) FROM dual", tabelle, mediumId);
    }

    /**
     * Die Meldung von Oracle Text in einem Satz – aus {@code ORA-29902 … DRG-50901: …} wird der Teil, der etwas
     * sagt.
     */
    public static String meldung(SQLException x) {
        String m = x.getMessage() == null ? String.valueOf(x) : x.getMessage();
        List<String> drg = new ArrayList<>();
        for (String z : m.split("\\R")) {
            String s = z.trim();
            if (s.startsWith("DRG-")) {
                drg.add(s);
            }
        }
        if (!drg.isEmpty()) {
            return String.join(" · ", drg);
        }
        for (String z : m.split("\\R")) {
            if (!z.trim().isEmpty()) {
                return z.trim();
            }
        }
        return m;
    }

    /** Zerlegt einen Ausschnitt in Stücke: abwechselnd Text und gefundenes Wort, beginnend mit Text. */
    public static List<String> stuecke(String ausschnitt) {
        List<String> l = new ArrayList<>();
        if (ausschnitt == null) {
            return l;
        }
        int i = 0;
        while (true) {
            int an = ausschnitt.indexOf(AN, i);
            int aus = an < 0 ? -1 : ausschnitt.indexOf(AUS, an + AN.length());
            if (an < 0 || aus < 0) {
                l.add(ausschnitt.substring(i));
                return l;
            }
            l.add(ausschnitt.substring(i, an));
            l.add(ausschnitt.substring(an + AN.length(), aus));
            i = aus + AUS.length();
        }
    }

    // ------------------------------------------------------------------ intern

    /** Der Name einer Mediatabelle, wie er in einer Anweisung stehen darf. */
    static String name(String tabelle) {
        String t = tabelle == null ? "" : tabelle.trim().toUpperCase(java.util.Locale.ROOT);
        if (!NAME.matcher(t).matches()) {
            throw new IllegalArgumentException("kein Name einer Mediatabelle: " + tabelle);
        }
        return t;
    }

    /** Liegt der Fehler am Ausschnitt und nicht an der Suche? Dann steht CTX_DOC in der Meldung. */
    private static boolean ausschnittFehlt(SQLException x) {
        String m = String.valueOf(x.getMessage());
        return m.contains("CTX_DOC") || m.contains("DRG-50905");
    }

    /** Der Ausschnitt ohne Zeilenwechsel und mit den Sonderzeichen, die Oracle Text umschreibt. */
    static String lesbar(String s) {
        if (s == null) {
            return null;
        }
        String t = s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'")
                .replace("&amp;", "&");
        return t.replaceAll("\\s+", " ").trim();
    }
}
