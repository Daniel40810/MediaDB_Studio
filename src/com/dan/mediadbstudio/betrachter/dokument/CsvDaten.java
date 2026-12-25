package com.dan.mediadbstudio.betrachter.dokument;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Eine CSV-Datei als Tabelle (Entscheidung C1-7 A, C1b-7 A): Trenner und Anführungszeichen
 * erkannt, Felder mit Zeilenumbrüchen und verdoppelten Anführungszeichen, Kopfzeile
 * vermutet (umschaltbar), dazu die Art jeder Spalte – Ganzzahl, Dezimal (Komma oder
 * Punkt), Datum, Text oder leer –, nach der sortiert und gerechnet wird.
 */
public final class CsvDaten {

    /** Art einer Spalte. */
    public enum Spaltenart {
        GANZZAHL("Ganzzahl"), DEZIMAL("Dezimal"), DATUM("Datum"), TEXT("Text"), LEER("leer");

        private final String text;

        Spaltenart(String text) {
            this.text = text;
        }

        public String text() {
            return text;
        }

        public boolean zahl() {
            return this == GANZZAHL || this == DEZIMAL;
        }
    }

    private static final char[] TRENNER = {';', ',', '\t', '|'};
    private static final Pattern GANZ = Pattern.compile("[+-]?\\d{1,18}");
    private static final Pattern DEZ_KOMMA = Pattern.compile("[+-]?(\\d{1,3}(\\.\\d{3})+|\\d+)(,\\d+)?");
    private static final Pattern DEZ_PUNKT = Pattern.compile("[+-]?(\\d{1,3}(,\\d{3})+|\\d+)(\\.\\d+)?");
    private static final Pattern DATUM_ISO = Pattern.compile("\\d{4}-\\d{2}-\\d{2}([ T]\\d{2}:\\d{2}(:\\d{2})?)?");
    private static final Pattern DATUM_DE = Pattern.compile("\\d{1,2}\\.\\d{1,2}\\.\\d{4}( \\d{1,2}:\\d{2}(:\\d{2})?)?");

    private final List<List<String>> zeilen;
    private final char trenner;
    private final char anfuehrung;
    private final boolean kopfVermutet;
    private final int spalten;
    private final boolean dezimalKomma;

    private CsvDaten(List<List<String>> zeilen, char trenner, char anfuehrung, boolean kopf) {
        this.zeilen = zeilen;
        this.trenner = trenner;
        this.anfuehrung = anfuehrung;
        this.kopfVermutet = kopf;
        int n = 0;
        for (List<String> z : zeilen) {
            n = Math.max(n, z.size());
        }
        this.spalten = n;
        this.dezimalKomma = trenner != ',';
    }

    /** Liest den Text einer CSV-Datei. */
    public static CsvDaten lesen(String text) {
        char t = trenner(text);
        char a = text.indexOf('"') >= 0 || text.indexOf('\'') < 0 ? '"' : '\'';
        List<List<String>> z = zerlegen(text, t, a);
        // Leere Zeile am Ende fällt weg
        while (!z.isEmpty() && z.get(z.size() - 1).size() == 1 && z.get(z.size() - 1).get(0).isEmpty()) {
            z.remove(z.size() - 1);
        }
        CsvDaten roh = new CsvDaten(z, t, a, false);
        return new CsvDaten(z, t, a, roh.kopfRaten());
    }

    /** Der Trenner, der in den ersten Zeilen am gleichmäßigsten und häufigsten vorkommt. */
    private static char trenner(String text) {
        String[] erste = text.split("\n", 22);
        char beste = ';';
        double wert = -1;
        for (char t : TRENNER) {
            int min = Integer.MAX_VALUE;
            int summe = 0;
            int n = 0;
            for (int i = 0; i < Math.min(20, erste.length); i++) {
                if (erste[i].isBlank()) {
                    continue;
                }
                int c = 0;
                boolean inA = false;
                for (char ch : erste[i].toCharArray()) {
                    if (ch == '"') {
                        inA = !inA;
                    } else if (ch == t && !inA) {
                        c++;
                    }
                }
                min = Math.min(min, c);
                summe += c;
                n++;
            }
            if (n == 0 || min == 0) {
                continue;
            }
            double w = min * 10.0 + summe / (double) n;
            if (w > wert) {
                wert = w;
                beste = t;
            }
        }
        return beste;
    }

    private static List<List<String>> zerlegen(String text, char t, char a) {
        List<List<String>> zeilen = new ArrayList<>();
        List<String> zeile = new ArrayList<>();
        StringBuilder feld = new StringBuilder();
        boolean inA = false;
        boolean warA = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (inA) {
                if (c == a) {
                    if (i + 1 < text.length() && text.charAt(i + 1) == a) {
                        feld.append(a);
                        i++;
                    } else {
                        inA = false;
                    }
                } else {
                    feld.append(c);
                }
            } else if (c == a && feld.toString().isBlank() && !warA) {
                inA = true;
                warA = true;
                feld.setLength(0);
            } else if (c == t) {
                zeile.add(warA ? feld.toString() : feld.toString().trim());
                feld.setLength(0);
                warA = false;
            } else if (c == '\n') {
                zeile.add(warA ? feld.toString() : feld.toString().trim());
                zeilen.add(zeile);
                zeile = new ArrayList<>();
                feld.setLength(0);
                warA = false;
            } else {
                feld.append(c);
            }
        }
        zeile.add(warA ? feld.toString() : feld.toString().trim());
        zeilen.add(zeile);
        return zeilen;
    }

    /** Kopfzeile, wenn die erste Zeile nur Text hat und darunter mindestens eine Spalte keinen Text. */
    private boolean kopfRaten() {
        if (zeilen.size() < 2) {
            return false;
        }
        for (String s : zeilen.get(0)) {
            if (s.isEmpty() || art(s) != Spaltenart.TEXT) {
                return false;
            }
        }
        for (int s = 0; s < spalten; s++) {
            Spaltenart a = art(s, true);
            if (a != Spaltenart.TEXT && a != Spaltenart.LEER) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ Arten

    private Spaltenart art(String s) {
        String v = s.trim();
        if (v.isEmpty()) {
            return Spaltenart.LEER;
        }
        if (GANZ.matcher(v).matches()) {
            return Spaltenart.GANZZAHL;
        }
        if ((dezimalKomma ? DEZ_KOMMA : DEZ_PUNKT).matcher(v).matches()) {
            return Spaltenart.DEZIMAL;
        }
        if (DATUM_ISO.matcher(v).matches() || DATUM_DE.matcher(v).matches()) {
            return Spaltenart.DATUM;
        }
        return Spaltenart.TEXT;
    }

    /** Art einer Spalte ohne die Kopfzeile ({@code ohneKopf}). */
    public Spaltenart art(int spalte, boolean ohneKopf) {
        Spaltenart ergebnis = Spaltenart.LEER;
        for (int i = ohneKopf ? 1 : 0; i < zeilen.size(); i++) {
            List<String> z = zeilen.get(i);
            Spaltenart a = spalte < z.size() ? art(z.get(spalte)) : Spaltenart.LEER;
            if (a == Spaltenart.LEER) {
                continue;
            }
            if (ergebnis == Spaltenart.LEER) {
                ergebnis = a;
            } else if (ergebnis != a) {
                if (ergebnis.zahl() && a.zahl()) {
                    ergebnis = Spaltenart.DEZIMAL;
                } else {
                    return Spaltenart.TEXT;
                }
            }
        }
        return ergebnis;
    }

    /** Leere Felder einer Spalte (ohne Kopfzeile). */
    public int leer(int spalte, boolean ohneKopf) {
        int n = 0;
        for (int i = ohneKopf ? 1 : 0; i < zeilen.size(); i++) {
            List<String> z = zeilen.get(i);
            if (spalte >= z.size() || z.get(spalte).isBlank()) {
                n++;
            }
        }
        return n;
    }

    /** Zahl eines Felds (Komma oder Punkt als Dezimalzeichen, wie die Datei) oder {@code null}. */
    public BigDecimal zahl(String s) {
        String v = s == null ? "" : s.trim();
        if (v.isEmpty()) {
            return null;
        }
        try {
            if (dezimalKomma) {
                v = v.replace(".", "").replace(',', '.');
            } else {
                v = v.replace(",", "");
            }
            return new BigDecimal(v.startsWith("+") ? v.substring(1) : v);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Ein Datum als Zeitpunkt zum Sortieren oder {@code null}. */
    public static LocalDateTime datum(String s) {
        String v = s == null ? "" : s.trim();
        try {
            if (DATUM_ISO.matcher(v).matches()) {
                return v.length() == 10 ? LocalDate.parse(v).atStartOfDay()
                        : LocalDateTime.parse(v.replace(' ', 'T').length() == 16 ? v.replace(' ', 'T') + ":00"
                                : v.replace(' ', 'T'));
            }
            if (DATUM_DE.matcher(v).matches()) {
                String[] t = v.split(" ");
                String[] d = t[0].split("\\.");
                LocalDate dd = LocalDate.of(Integer.parseInt(d[2]), Integer.parseInt(d[1]), Integer.parseInt(d[0]));
                if (t.length == 1) {
                    return dd.atStartOfDay();
                }
                String[] u = t[1].split(":");
                return dd.atTime(Integer.parseInt(u[0]), Integer.parseInt(u[1]), u.length > 2 ? Integer.parseInt(u[2]) : 0);
            }
        } catch (RuntimeException e) {
            return null;
        }
        return null;
    }

    // ------------------------------------------------------------------ Zugriff

    public List<List<String>> zeilen() {
        return Collections.unmodifiableList(zeilen);
    }

    public int spalten() {
        return spalten;
    }

    public char trenner() {
        return trenner;
    }

    /** Der Trenner zum Lesen: {@code ;}, {@code ,}, {@code Tab} oder {@code |}. */
    public String trennerText() {
        return trenner == '\t' ? "Tab" : String.valueOf(trenner);
    }

    public char anfuehrung() {
        return anfuehrung;
    }

    public boolean kopfVermutet() {
        return kopfVermutet;
    }

    public boolean dezimalKomma() {
        return dezimalKomma;
    }

    /** Feld oder leer. */
    public String feld(int zeile, int spalte) {
        List<String> z = zeilen.get(zeile);
        return spalte < z.size() ? z.get(spalte) : "";
    }

    /** Spaltenname: aus der Kopfzeile oder „Spalte n“. */
    public String name(int spalte, boolean kopf) {
        if (kopf && !zeilen.isEmpty()) {
            String n = feld(0, spalte);
            if (!n.isBlank()) {
                return n;
            }
        }
        return "Spalte " + (spalte + 1);
    }

    @Override
    public String toString() {
        return zeilen.size() + " Zeilen × " + spalten + " Spalten, Trenner " + trennerText()
                + (kopfVermutet ? ", Kopfzeile" : "");
    }
}
