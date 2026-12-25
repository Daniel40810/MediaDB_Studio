package com.dan.mediadbstudio.betrachter.dokument.pdf;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Feste Daten für Schriften ohne eingebettete Schrift (Entscheidung C1b-3 A): die Breiten der
 * Standard-14-Schriften aus den Adobe-AFM-Dateien, die Kodierungen aus ISO 32000-1 Anhang D
 * und die Unicode-Werte der Glyphennamen (Auszug aus der Adobe Glyph List). Die Tabellen
 * liegen als Textdateien neben dieser Klasse und werden beim ersten Gebrauch gelesen.
 */
final class Glyphen {

    /** Breite für Courier und alle seine Schnitte. */
    static final int COURIER = 600;

    private static Map<String, Map<String, Integer>> breiten;
    private static Map<String, String[]> kodierungen;
    private static Map<String, String> unicode;

    private Glyphen() {
    }

    private static synchronized void laden() {
        if (breiten != null) {
            return;
        }
        Map<String, Map<String, Integer>> b = new HashMap<>();
        for (String z : zeilen("standard14.txt")) {
            String[] t = z.split(" ");
            Map<String, Integer> m = new HashMap<>();
            for (int i = 1; i < t.length; i++) {
                int g = t[i].lastIndexOf('=');
                if (g > 0) {
                    m.put(t[i].substring(0, g), Integer.parseInt(t[i].substring(g + 1)));
                }
            }
            b.put(t[0].substring(1), m);
        }
        Map<String, String[]> k = new HashMap<>();
        for (String z : zeilen("kodierungen.txt")) {
            String[] t = z.split(" ");
            String[] codes = new String[256];
            for (int i = 1; i < t.length; i++) {
                int g = t[i].indexOf('=');
                codes[Integer.parseInt(t[i].substring(0, g))] = t[i].substring(g + 1);
            }
            k.put(t[0].substring(1), codes);
        }
        Map<String, String> u = new HashMap<>();
        for (String z : zeilen("glyphen.txt")) {
            int g = z.indexOf('=');
            StringBuilder sb = new StringBuilder();
            for (String h : z.substring(g + 1).split(" ")) {
                sb.appendCodePoint(Integer.parseInt(h, 16));
            }
            u.put(z.substring(0, g), sb.toString());
        }
        kodierungen = k;
        unicode = u;
        breiten = b;
    }

    private static java.util.List<String> zeilen(String datei) {
        java.util.List<String> l = new java.util.ArrayList<>();
        try (InputStream in = Glyphen.class.getResourceAsStream(datei)) {
            if (in == null) {
                return l;
            }
            BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            String z;
            while ((z = r.readLine()) != null) {
                if (!z.isBlank() && !z.startsWith("#")) {
                    l.add(z.trim());
                }
            }
        } catch (IOException e) {
            // ohne Tabellen: Ersatzbreiten und Latin-1
        }
        return l;
    }

    /**
     * Der Name einer Standard-14-Schrift für einen {@code /BaseFont}, oder {@code null}.
     * Untermengen-Vorsilben ({@code ABCDEF+}) und die üblichen Windows-Namen werden abgebildet.
     */
    static String standard(String baseFont) {
        if (baseFont == null) {
            return null;
        }
        String n = baseFont;
        int plus = n.indexOf('+');
        if (plus == 6) {
            n = n.substring(7);
        }
        String k = n.replace(" ", "").replace(",", "-").toLowerCase(Locale.ROOT);
        boolean fett = k.contains("bold") || k.contains("black") || k.contains("heavy");
        boolean kursiv = k.contains("italic") || k.contains("oblique");
        if (k.startsWith("helvetica") || k.startsWith("arial") || k.startsWith("liberationsans")) {
            return fett ? kursiv ? "Helvetica-BoldOblique" : "Helvetica-Bold" : kursiv ? "Helvetica-Oblique" : "Helvetica";
        }
        if (k.startsWith("times") || k.startsWith("liberationserif")) {
            return fett ? kursiv ? "Times-BoldItalic" : "Times-Bold" : kursiv ? "Times-Italic" : "Times-Roman";
        }
        if (k.startsWith("courier") || k.startsWith("liberationmono")) {
            return fett ? kursiv ? "Courier-BoldOblique" : "Courier-Bold" : kursiv ? "Courier-Oblique" : "Courier";
        }
        if (k.startsWith("symbol")) {
            return "Symbol";
        }
        if (k.startsWith("zapfdingbats") || k.startsWith("dingbats")) {
            return "ZapfDingbats";
        }
        return null;
    }

    /** Breite eines Glyphen in einer Standard-14-Schrift (1000 Einheiten) oder -1. */
    static int breite(String standard, String glyph) {
        if (standard == null || glyph == null) {
            return -1;
        }
        if (standard.startsWith("Courier")) {
            return COURIER;
        }
        laden();
        String basis = standard.replace("-Oblique", "").replace("-BoldOblique", "-Bold");
        Map<String, Integer> m = breiten.get(basis);
        Integer w = m == null ? null : m.get(glyph);
        return w == null ? -1 : w;
    }

    /** Eine Kodierung: 256 Glyphennamen ({@code null} für leere Plätze) oder {@code null}. */
    static String[] kodierung(String name) {
        laden();
        String[] k = kodierungen.get(name);
        return k == null ? null : k.clone();
    }

    /** Der Code eines Glyphennamens in MacRoman oder −1. */
    static int macCode(String glyph) {
        laden();
        String[] k = kodierungen.get("MacRomanEncoding");
        for (int c = 0; glyph != null && k != null && c < k.length; c++) {
            if (glyph.equals(k[c])) {
                return c;
            }
        }
        return -1;
    }

    /**
     * Unicode eines Glyphennamens: Adobe Glyph List, dann {@code uniXXXX}, {@code uXXXX[XX]},
     * Endungen wie {@code .sc} oder {@code _} für Ligaturen; ZapfDingbats {@code aNN} angenähert.
     */
    static String unicode(String glyph) {
        if (glyph == null || glyph.isEmpty()) {
            return null;
        }
        laden();
        String u = unicode.get(glyph);
        if (u != null) {
            return u;
        }
        int punkt = glyph.indexOf('.');
        if (punkt > 0) {
            return unicode(glyph.substring(0, punkt));
        }
        if (glyph.contains("_")) {
            StringBuilder sb = new StringBuilder();
            for (String t : glyph.split("_")) {
                String x = unicode(t);
                if (x == null) {
                    return null;
                }
                sb.append(x);
            }
            return sb.toString();
        }
        try {
            if (glyph.startsWith("uni") && glyph.length() >= 7 && (glyph.length() - 3) % 4 == 0) {
                StringBuilder sb = new StringBuilder();
                for (int i = 3; i < glyph.length(); i += 4) {
                    sb.append((char) Integer.parseInt(glyph.substring(i, i + 4), 16));
                }
                return sb.toString();
            }
            if (glyph.startsWith("u") && glyph.length() >= 5 && glyph.length() <= 7) {
                return new String(Character.toChars(Integer.parseInt(glyph.substring(1), 16)));
            }
        } catch (IllegalArgumentException e) {
            return null;
        }
        if (glyph.matches("a\\d{1,3}")) {
            // ZapfDingbats: grob in den Block Dingbats (U+2700) gelegt
            return new String(Character.toChars(0x2700 + Integer.parseInt(glyph.substring(1)) % 0xC0));
        }
        if (glyph.matches("(g|cid|G)\\d+")) {
            return null;
        }
        return null;
    }
}
