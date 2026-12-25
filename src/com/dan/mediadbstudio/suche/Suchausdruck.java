package com.dan.mediadbstudio.suche;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Macht aus dem, was jemand in die Suchzeile tippt, die Abfrage für Oracle Text (Entscheidung 8 zu Stufe E).
 *
 * <p>Die einfache Zeile kennt keine Syntax außer dreien: Worte in Anführungszeichen bleiben als Wortfolge
 * zusammen, ein Minus vor einem Wort schließt es aus, alles andere sind Worte, die alle vorkommen sollen. Daraus
 * wird eine Stufenfolge – Oracle Text nimmt die erste Stufe, die etwas findet, und bewertet sie höher als die
 * folgenden:</p>
 *
 * <ol>
 *   <li>die Worte als Wortfolge,</li>
 *   <li>alle Worte,</li>
 *   <li>alle Worte nach ihrem Wortstamm,</li>
 *   <li>alle Worte, auch ähnlich geschriebene,</li>
 *   <li>alle Worte, auch als Teil eines längeren Wortes – so findet „Rundfahrt“ die „Hafenrundfahrt“; Oracle Text
 *       zerlegt zusammengesetzte Wörter nicht (E0).</li>
 * </ol>
 *
 * <p>Jedes Wort steht in geschweiften Klammern; damit sind Operatorwörter und Sonderzeichen harmlos (E0). Die
 * Zeichen {@code { } < > & \} fallen vorher weg: In der Abfrage werden sie nicht übersetzt, und im Index stehen
 * sie ohnehin nicht.</p>
 *
 * <p>{@link #roh(String)} reicht einen Ausdruck in der Sprache von Oracle Text unverändert durch.</p>
 */
public final class Suchausdruck {

    /** Ein Teil der Eingabe: ein Wort oder eine Wortfolge, gesucht oder ausgeschlossen. */
    public record Teil(String text, boolean wortfolge, boolean ohne) {
    }

    private final String eingabe;
    private final boolean roh;
    private final List<Teil> teile;

    private Suchausdruck(String eingabe, boolean roh, List<Teil> teile) {
        this.eingabe = eingabe == null ? "" : eingabe.trim();
        this.roh = roh;
        this.teile = List.copyOf(teile);
    }

    /** Die einfache Suchzeile. */
    public static Suchausdruck aus(String eingabe) {
        return new Suchausdruck(eingabe, false, zerlegen(eingabe == null ? "" : eingabe));
    }

    /** Ein Ausdruck in der Sprache von Oracle Text, unverändert. */
    public static Suchausdruck roh(String ausdruck) {
        return new Suchausdruck(ausdruck, true, List.of());
    }

    public String eingabe() {
        return eingabe;
    }

    public boolean roh() {
        return roh;
    }

    public List<Teil> teile() {
        return teile;
    }

    /** @return {@code null}, wenn sich suchen lässt, sonst was fehlt */
    public String problem() {
        if (roh) {
            return eingabe.isEmpty() ? "Der Ausdruck ist leer." : null;
        }
        for (Teil t : teile) {
            if (!t.ohne()) {
                return null;
            }
        }
        return teile.isEmpty() ? "Es fehlt ein Suchwort." : "Es fehlt ein Suchwort – nur ausschließen geht nicht.";
    }

    /**
     * Die Abfrage für den Index der Medien.
     *
     * @param bereich Name eines Bereichs (Spalte oder Abschnitt der Textdatei) oder {@code null} für alles
     */
    public String fuerMedien(String bereich) {
        pruefen();
        String b = bereich(bereich);
        if (roh) {
            return b == null ? eingabe : "(" + eingabe + ") WITHIN " + b;
        }
        return vorlage(stufen(b));
    }

    /** Die Abfrage für den Index der Marken; Bereiche gibt es dort nicht. */
    public String fuerMarken() {
        pruefen();
        return roh ? eingabe : vorlage(stufen(null));
    }

    /**
     * Die Abfrage für den Textausschnitt: {@code CTX_DOC.SNIPPET} nimmt keine Stufenfolge (E0), also alle Worte
     * nach Wortstamm und als Wortteil, mit ODER verbunden.
     */
    public String fuerAusschnitt() {
        pruefen();
        if (roh) {
            return eingabe;
        }
        Set<String> s = new LinkedHashSet<>();
        for (Teil t : teile) {
            if (!t.ohne()) {
                s.add(stamm(t));
                s.add(wortteil(t));
            }
        }
        return String.join(" OR ", s);
    }

    /** Die Stufen der einfachen Zeile, in der Reihenfolge, in der Oracle Text sie versucht. */
    public List<String> stufen(String bereich) {
        if (roh) {
            return List.of();
        }
        String b = bereich(bereich);
        List<Teil> mit = new ArrayList<>();
        List<String> ohne = new ArrayList<>();
        for (Teil t : teile) {
            if (t.ohne()) {
                ohne.add(genau(t));
            } else {
                mit.add(t);
            }
        }
        Set<String> kerne = new LinkedHashSet<>();
        if (mit.size() > 1) {
            kerne.add(verbinde(mit, " ", Suchausdruck::genau));
        }
        kerne.add(verbinde(mit, " AND ", Suchausdruck::genau));
        kerne.add(verbinde(mit, " AND ", Suchausdruck::stamm));
        kerne.add(verbinde(mit, " AND ", Suchausdruck::aehnlich));
        kerne.add(verbinde(mit, " AND ", Suchausdruck::wortteil));
        List<String> aus = new ArrayList<>();
        for (String k : kerne) {
            String s = mit.size() > 1 || b != null || !ohne.isEmpty() ? "(" + k + ")" : k;
            if (b != null) {
                s = s + " WITHIN " + b;
            }
            if (!ohne.isEmpty()) {
                s = (b != null ? "(" + s + ")" : s) + " NOT " + (ohne.size() == 1 ? ohne.get(0)
                        : "(" + String.join(" OR ", ohne) + ")");
            }
            aus.add(s);
        }
        return aus;
    }

    /**
     * Der Name des Bereichs zu einem Abschnitt der Textdatei oder einer Spalte – dieselbe Regel wie
     * {@code mdb_suche.bereich}: Großbuchstaben, alles außer A–Z, 0–9 und _ wird zu _, vor eine Ziffer oder einen
     * Unterstrich am Anfang kommt {@code X_}.
     *
     * @return {@code null} für einen leeren Namen
     */
    public static String bereich(String name) {
        if (name == null || name.trim().isEmpty()) {
            return null;
        }
        String n = name.length() > 100 ? name.substring(0, 100).trim() : name.trim();
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < n.length(); i++) {
            char c = Character.toUpperCase(n.charAt(i));
            b.append(c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || c == '_' ? c : '_');
        }
        char erstes = b.charAt(0);
        return erstes >= 'A' && erstes <= 'Z' ? b.toString() : "X_" + b;
    }

    @Override
    public String toString() {
        return (roh ? "roh: " : "") + eingabe;
    }

    // ------------------------------------------------------------------ intern

    private void pruefen() {
        String p = problem();
        if (p != null) {
            throw new IllegalStateException(p);
        }
    }

    private interface Form {
        String von(Teil t);
    }

    private static String verbinde(List<Teil> teile, String mit, Form form) {
        StringBuilder b = new StringBuilder();
        for (Teil t : teile) {
            b.append(b.length() == 0 ? "" : mit).append(form.von(t));
        }
        return b.toString();
    }

    private static String vorlage(List<String> stufen) {
        StringBuilder b = new StringBuilder("<query><textquery grammar=\"CONTEXT\"><progression>");
        for (String s : stufen) {
            b.append("<seq>").append(s).append("</seq>");
        }
        return b.append("</progression></textquery><score datatype=\"INTEGER\"/></query>").toString();
    }

    private static String genau(Teil t) {
        return "{" + t.text() + "}";
    }

    private static String stamm(Teil t) {
        return einWort(t) ? "${" + t.text() + "}" : genau(t);
    }

    private static String aehnlich(Teil t) {
        return einWort(t) ? "?{" + t.text() + "}" : genau(t);
    }

    /** Als Teil eines längeren Wortes – nur für ein Wort aus Buchstaben und Ziffern, ab drei Zeichen. */
    private static String wortteil(Teil t) {
        String s = t.text();
        if (!einWort(t) || s.length() < 3) {
            return stamm(t);
        }
        for (int i = 0; i < s.length(); i++) {
            if (!Character.isLetterOrDigit(s.charAt(i))) {
                return stamm(t);
            }
        }
        return "%" + s + "%";
    }

    private static boolean einWort(Teil t) {
        return !t.wortfolge() && t.text().indexOf(' ') < 0;
    }

    private static boolean anfuehrung(char c) {
        return c == '"' || c == '„' || c == '“' || c == '”' || c == '«' || c == '»';
    }

    /** Zerlegt die Zeile in Worte und Wortfolgen; ein Minus direkt vor einem Teil schließt ihn aus. */
    private static List<Teil> zerlegen(String zeile) {
        List<Teil> aus = new ArrayList<>();
        int i = 0;
        int n = zeile.length();
        while (i < n) {
            char c = zeile.charAt(i);
            if (Character.isWhitespace(c)) {
                i++;
                continue;
            }
            boolean ohne = false;
            if (c == '-' && i + 1 < n && !Character.isWhitespace(zeile.charAt(i + 1))) {
                ohne = true;
                i++;
                c = zeile.charAt(i);
            }
            int ab;
            int bis;
            boolean folge = anfuehrung(c);
            if (folge) {
                ab = ++i;
                while (i < n && !anfuehrung(zeile.charAt(i))) {
                    i++;
                }
                bis = i;
                i = Math.min(n, i + 1);
            } else {
                ab = i;
                while (i < n && !Character.isWhitespace(zeile.charAt(i)) && !anfuehrung(zeile.charAt(i))) {
                    i++;
                }
                bis = i;
            }
            String text = sauber(zeile.substring(ab, bis));
            if (!text.isEmpty()) {
                aus.add(new Teil(text, folge && text.indexOf(' ') >= 0, ohne));
            }
        }
        return aus;
    }

    /** Ohne die Zeichen, die in der Abfrage stören; leer, wenn kein Buchstabe und keine Ziffer bleibt. */
    private static String sauber(String s) {
        StringBuilder b = new StringBuilder();
        boolean inhalt = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '{' || c == '}' || c == '<' || c == '>' || c == '&' || c == '\\' || Character.isWhitespace(c)
                    || Character.isISOControl(c)) {
                c = ' ';
            }
            if (c == ' ' && (b.length() == 0 || b.charAt(b.length() - 1) == ' ')) {
                continue;
            }
            inhalt |= Character.isLetterOrDigit(c);
            b.append(c);
        }
        return inhalt ? b.toString().trim() : "";
    }
}
