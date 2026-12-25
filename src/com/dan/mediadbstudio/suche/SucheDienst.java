package com.dan.mediadbstudio.suche;

import com.dan.mediadbstudio.verbindung.Abfrage;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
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

    /**
     * Ein Filter nach der Art des Mediums und nach den Eigenschaften seiner Fassungen (seit E3, Entscheidung 14).
     * Die Art ist die des Mediums. Dauer, Bildgröße und Format müssen an <em>einer</em> Fassung zusammen stimmen,
     * und zwar an einer, die ORDX gelesen hat.
     *
     * @param art           BILD, TON, FILM, DOKUMENT oder SONSTIGES; {@code null}: jede
     * @param dauerAbMs     Dauer mindestens, in Millisekunden
     * @param dauerUnterMs  Dauer darunter
     * @param langAb        lange Seite des Bildes mindestens, in Punkten
     * @param kurzAb        kurze Seite mindestens
     * @param kurzUnter     kurze Seite darunter
     * @param format        Format, wie ORDX es nennt (MP4, JFIF, PNGF …)
     */
    public record Filter(String art, Long dauerAbMs, Long dauerUnterMs, Integer langAb, Integer kurzAb,
            Integer kurzUnter, String format) {

        public static final Filter KEINER = new Filter(null, null, null, null, null, null, null);

        /** Filtert er überhaupt? */
        public boolean leer() {
            return art == null && !fassung();
        }

        /** Stellt er Bedingungen an eine Fassung? */
        public boolean fassung() {
            return dauerAbMs != null || dauerUnterMs != null || langAb != null || kurzAb != null || kurzUnter != null
                    || format != null;
        }

        /**
         * Die Bedingung für eine Abfrage über die Medien {@code m} einer Mediatabelle, mit führendem {@code AND};
         * leer, wenn nichts zu filtern ist. Die Werte kommen in dieser Reihenfolge nach {@code binde}.
         *
         * @param t der geprüfte Name der Mediatabelle
         */
        String bedingung(String t, List<Object> binde) {
            StringBuilder b = new StringBuilder();
            if (art != null) {
                b.append(" AND m.art = ?");
                binde.add(art);
            }
            if (fassung()) {
                String lang = "GREATEST(JSON_VALUE(f.eigenschaften, '$.breite' RETURNING NUMBER),"
                        + " JSON_VALUE(f.eigenschaften, '$.hoehe' RETURNING NUMBER))";
                String kurz = "LEAST(JSON_VALUE(f.eigenschaften, '$.breite' RETURNING NUMBER),"
                        + " JSON_VALUE(f.eigenschaften, '$.hoehe' RETURNING NUMBER))";
                String dauer = "JSON_VALUE(f.eigenschaften, '$.dauer_ms' RETURNING NUMBER)";
                b.append(" AND EXISTS (SELECT 1 FROM ").append(t.toLowerCase(Locale.ROOT)).append("_fassung f WHERE"
                        + " f.medium_id = m.medium_id AND JSON_VALUE(f.eigenschaften, '$.status') IN ('OK', 'WARNUNG')");
                if (dauerAbMs != null) {
                    b.append(" AND ").append(dauer).append(" >= ?");
                    binde.add(dauerAbMs);
                }
                if (dauerUnterMs != null) {
                    b.append(" AND ").append(dauer).append(" < ?");
                    binde.add(dauerUnterMs);
                }
                if (langAb != null) {
                    b.append(" AND ").append(lang).append(" >= ?");
                    binde.add(langAb);
                }
                if (kurzAb != null) {
                    b.append(" AND ").append(kurz).append(" >= ?");
                    binde.add(kurzAb);
                }
                if (kurzUnter != null) {
                    b.append(" AND ").append(kurz).append(" < ?");
                    binde.add(kurzUnter);
                }
                if (format != null) {
                    b.append(" AND JSON_VALUE(f.eigenschaften, '$.format') = ?");
                    binde.add(format);
                }
                b.append(")");
            }
            return b.toString();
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
        return medien(a, tabelle, s, bereich, Filter.KEINER, hoechstens);
    }

    /**
     * Sucht in den Medien einer Mediatabelle, die besten zuerst – nur unter denen, die der Filter durchlässt.
     *
     * @param filter Art des Mediums und Eigenschaften einer Fassung; {@code null}: kein Filter
     */
    public static List<Treffer> medien(Abfrage a, String tabelle, Suchausdruck s, String bereich, Filter filter,
            int hoechstens) throws SQLException {
        String t = name(tabelle);
        String abfrage = s.fuerMedien(bereich);
        List<Object> innenWerte = new ArrayList<>();
        innenWerte.add(abfrage);
        String bedingung = filter == null ? "" : filter.bedingung(t, innenWerte);
        innenWerte.add(hoechstens);
        String innen = "(SELECT m.medium_id, m.kennung, m.titel, m.art, SCORE(1) AS bewertung FROM " + t
                + " m WHERE CONTAINS(m.kennung, ?, 1) > 0" + bedingung + " ORDER BY SCORE(1) DESC, m.kennung) t WHERE"
                + " ROWNUM <= ?";
        try {
            List<Object> werte = new ArrayList<>(List.of(t + "_SX", s.fuerAusschnitt(), AN, AUS, TRENNER));
            werte.addAll(innenWerte);
            return a.liste("SELECT t.medium_id, t.kennung, t.titel, t.art, t.bewertung, ctx_doc.snippet(index_name"
                    + " => ?, textkey => TO_CHAR(t.medium_id), text_query => ?, starttag => ?, endtag => ?,"
                    + " separator => ?) FROM " + innen, rs -> new Treffer(tabelle, rs.getLong(1), rs.getString(2),
                    rs.getString(3), rs.getString(4), rs.getInt(5), lesbar(rs.getString(6))), werte.toArray());
        } catch (SQLException x) {
            if (!ausschnittFehlt(x)) {
                throw x;
            }
            // Die Abfrage findet, aber CTX_DOC.SNIPPET nimmt sie nicht (etwa ein roher Ausdruck): ohne Ausschnitt.
            return a.liste("SELECT t.medium_id, t.kennung, t.titel, t.art, t.bewertung FROM " + innen,
                    rs -> new Treffer(tabelle, rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4),
                            rs.getInt(5), null), innenWerte.toArray());
        }
    }

    /**
     * Die Medien einer Mediatabelle, die der Filter durchlässt – ohne Suchwort, nach Titel geordnet (seit E3).
     * Braucht keinen Text-Index. Die Treffer haben die Bewertung 0 und keinen Ausschnitt.
     */
    public static List<Treffer> gefiltert(Abfrage a, String tabelle, Filter filter, int hoechstens)
            throws SQLException {
        String t = name(tabelle);
        List<Object> werte = new ArrayList<>();
        String bedingung = filter == null ? "" : filter.bedingung(t, werte);
        werte.add(hoechstens);
        return a.liste("SELECT t.medium_id, t.kennung, t.titel, t.art FROM (SELECT m.medium_id, m.kennung, m.titel,"
                + " m.art FROM " + t.toLowerCase(Locale.ROOT) + " m WHERE m.medium_id IS NOT NULL" + bedingung + " ORDER BY m.titel, m.kennung) t"
                + " WHERE ROWNUM <= ?", rs -> new Treffer(tabelle, rs.getLong(1), rs.getString(2), rs.getString(3),
                rs.getString(4), 0, null), werte.toArray());
    }

    /**
     * Die Eigenschaften der Hauptfassungen einiger Medien, als JSON nach der Nummer des Mediums (seit E3) – für die
     * Zeile „1920 × 1080 · 1:03 · MP4“ am Treffer. Ein Medium ohne gelesene Hauptfassung fehlt.
     */
    public static Map<Long, String> merkmale(Abfrage a, String tabelle, List<Long> medien) throws SQLException {
        Map<Long, String> m = new HashMap<>();
        String t = name(tabelle);
        for (int von = 0; von < medien.size(); von += 500) {
            List<Long> teil = medien.subList(von, Math.min(medien.size(), von + 500));
            String fragezeichen = String.join(", ", java.util.Collections.nCopies(teil.size(), "?"));
            for (Object[] z : a.liste("SELECT medium_id, eigenschaften FROM " + t.toLowerCase(Locale.ROOT)
                    + "_fassung WHERE hauptfassung = 'J'"
                    + " AND eigenschaften IS NOT NULL AND medium_id IN (" + fragezeichen + ")",
                    rs -> new Object[] {rs.getLong(1), rs.getString(2)}, teil.toArray())) {
                m.put((Long) z[0], (String) z[1]);
            }
        }
        return m;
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
