package com.dan.mediadbstudio.betrachter.dokument.pdf;

import com.dan.ordx.dokument.PdfDatei;
import com.dan.ordx.dokument.PdfParser;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Eine Schrift einer PDF-Seite (ISO 32000-1, 9.6–9.10): woraus die Zeichencodes bestehen,
 * wie breit jeder Glyph ist, welcher Unicode dahinter steht und mit welcher Java-Schrift das
 * Studio ihn malt.
 *
 * <p>Einfache Schriften (Type1, TrueType, Type3) haben einen Byte je Zeichen, die Kodierung
 * aus {@code /Encoding} samt {@code /Differences}, Breiten aus {@code /Widths} oder – bei den
 * Standard-14-Schriften ohne Breiten – aus {@link Glyphen}. Zusammengesetzte Schriften (Type0)
 * lesen zwei Byte je Zeichen ({@code Identity-H}), Breiten aus {@code /W} und Text aus
 * {@code /ToUnicode}. Eingebettete TrueType-Schriften lädt Java selbst; sonst malt eine
 * Ersatzschrift, die {@link PdfMaler} auf die PDF-Breite streckt (Entscheidung C1b-3 A).</p>
 */
final class PdfSchrift {

    /** Java-Schriften in dieser Größe; der Maler skaliert sie auf 1 Geviert. */
    static final float GROESSE = 100f;

    private static String[] familien;

    final String name;
    final String typ;
    final String standard;
    final boolean zweiByte;
    final boolean type3;
    /** Hinweis, wenn die Schrift nicht wie im PDF gemalt wird (Ersatz, Type3 …), sonst null. */
    String hinweis;
    private final String[] glyph = new String[256];
    private final String[] uni = new String[256];
    private final float[] breite = new float[256];
    private final Map<Integer, String> toUnicode = new HashMap<>();
    private final Map<Integer, Float> cidBreiten = new HashMap<>();
    private float standardBreite = -1;
    private float fehlbreite = -1;
    private Font jfont;
    private boolean eingebettet;
    /** Die Zeichentafel der eingebetteten TrueType-Schrift, sonst {@code null}. */
    private Zeichentafel tafel;
    /** Der Glyph je CID aus {@code /CIDToGIDMap}; {@code null} heißt: derselbe. */
    private byte[] cidZuGlyph;
    private boolean kodiert;
    private boolean symbolisch;

    private PdfSchrift(String name, String typ, boolean zweiByte) {
        this.name = name == null ? "?" : name;
        this.typ = typ == null ? "Type1" : typ;
        this.standard = Glyphen.standard(name);
        this.zweiByte = zweiByte;
        this.type3 = "Type3".equals(typ);
        java.util.Arrays.fill(breite, -1);
    }

    /** Liest eine Schrift aus ihrem Verzeichnis. */
    static PdfSchrift lesen(PdfDatei d, Map<String, Object> f, Set<String> hinweise) throws IOException {
        String typ = PdfDatei.name(d.aufloesen(f.get("Subtype")));
        String basis = PdfDatei.name(d.aufloesen(f.get("BaseFont")));
        if ("Type0".equals(typ)) {
            return zusammengesetzt(d, f, basis, hinweise);
        }
        PdfSchrift s = new PdfSchrift(basis == null && "Type3".equals(typ) ? "Type3" : basis, typ, false);
        Map<String, Object> beschreibung = d.verzeichnis(f.get("FontDescriptor"));
        s.kodierung(d, f, beschreibung);
        // Breiten
        Object w = d.aufloesen(f.get("Widths"));
        long erstes = d.zahl(f.get("FirstChar"), 0);
        double faktor = 1;
        if (s.type3) {
            Object m = d.aufloesen(f.get("FontMatrix"));
            if (m instanceof List<?> l && !l.isEmpty()) {
                faktor = PdfMaler.zahl(d.aufloesen(l.get(0)), 0.001) * 1000;
            }
        }
        if (beschreibung != null) {
            s.fehlbreite = (float) PdfMaler.zahl(d.aufloesen(beschreibung.get("MissingWidth")), -1);
        }
        if (w instanceof List<?> l) {
            for (int i = 0; i < l.size(); i++) {
                int code = (int) erstes + i;
                if (code >= 0 && code < 256) {
                    s.breite[code] = (float) (PdfMaler.zahl(d.aufloesen(l.get(i)), 0) * faktor);
                }
            }
        }
        s.toUnicodeLesen(d, f);
        s.javaSchrift(d, beschreibung, hinweise);
        if (s.type3) {
            s.hinweis = "Type3-Schrift: Glyphen als Ersatzschrift";
        }
        return s;
    }

    private static PdfSchrift zusammengesetzt(PdfDatei d, Map<String, Object> f, String basis, Set<String> hinweise)
            throws IOException {
        PdfSchrift s = new PdfSchrift(basis, "Type0", true);
        String kod = PdfDatei.name(d.aufloesen(f.get("Encoding")));
        if (kod == null || !kod.startsWith("Identity")) {
            hinweise.add("CMap " + (kod == null ? "(eingebettet)" : kod) + " wie Identity-H gelesen");
        }
        Object nach = d.aufloesen(f.get("DescendantFonts"));
        Map<String, Object> cid = nach instanceof List<?> l && !l.isEmpty() ? d.verzeichnis(l.get(0)) : null;
        Map<String, Object> beschreibung = null;
        if (cid != null) {
            s.standardBreite = (float) PdfMaler.zahl(d.aufloesen(cid.get("DW")), 1000);
            Object w = d.aufloesen(cid.get("W"));
            if (w instanceof List<?> l) {
                for (int i = 0; i < l.size(); ) {
                    long c1 = d.zahl(l.get(i), -1);
                    Object nx = i + 1 < l.size() ? d.aufloesen(l.get(i + 1)) : null;
                    if (nx instanceof List<?> ws) {
                        for (int k = 0; k < ws.size(); k++) {
                            s.cidBreiten.put((int) c1 + k, (float) PdfMaler.zahl(d.aufloesen(ws.get(k)), 0));
                        }
                        i += 2;
                    } else if (i + 2 < l.size()) {
                        long c2 = d.zahl(l.get(i + 1), -1);
                        float b = (float) PdfMaler.zahl(d.aufloesen(l.get(i + 2)), 0);
                        for (long c = c1; c <= c2 && c - c1 < 65536; c++) {
                            s.cidBreiten.put((int) c, b);
                        }
                        i += 3;
                    } else {
                        break;
                    }
                }
            }
            beschreibung = d.verzeichnis(cid.get("FontDescriptor"));
            if (d.aufloesen(cid.get("CIDToGIDMap")) instanceof PdfParser.Strom m) {
                try {
                    s.cidZuGlyph = d.daten(m);
                } catch (IllegalArgumentException e) {
                    hinweise.add("CIDToGIDMap von " + s.kurzname() + " nicht lesbar");
                }
            }
        }
        s.toUnicodeLesen(d, f);
        s.javaSchrift(d, beschreibung, hinweise);
        if (kod == null || !kod.startsWith("Identity")) {
            s.tafel = null;
        }
        return s;
    }

    // ------------------------------------------------------------------ Kodierung

    private void kodierung(PdfDatei d, Map<String, Object> f, Map<String, Object> beschreibung) throws IOException {
        String vorgabe;
        if ("Symbol".equals(standard)) {
            vorgabe = "SymbolEncoding";
        } else if ("ZapfDingbats".equals(standard)) {
            vorgabe = "ZapfDingbatsEncoding";
        } else if ("TrueType".equals(typ)) {
            vorgabe = "WinAnsiEncoding";
        } else {
            vorgabe = "StandardEncoding";
        }
        Object e = d.aufloesen(f.get("Encoding"));
        kodiert = e != null;
        symbolisch = beschreibung != null && (d.zahl(beschreibung.get("Flags"), 0) & 4) != 0;
        String basis = vorgabe;
        List<?> unterschiede = null;
        if (e instanceof PdfParser.Name n) {
            basis = n.wert;
        } else if (e instanceof Map<?, ?> m) {
            Object be = d.aufloesen(m.get("BaseEncoding"));
            if (be instanceof PdfParser.Name n) {
                basis = n.wert;
            }
            Object diff = d.aufloesen(m.get("Differences"));
            if (diff instanceof List<?> l) {
                unterschiede = l;
            }
        }
        String[] tabelle = Glyphen.kodierung(basis);
        if (tabelle == null) {
            tabelle = Glyphen.kodierung(vorgabe);
        }
        if (tabelle != null) {
            System.arraycopy(tabelle, 0, glyph, 0, 256);
        }
        if (unterschiede != null) {
            int code = 0;
            for (Object o : unterschiede) {
                Object a = d.aufloesen(o);
                if (a instanceof Long z) {
                    code = (int) (long) z;
                } else if (a instanceof PdfParser.Name n && code >= 0 && code < 256) {
                    glyph[code++] = n.wert;
                }
            }
        }
        for (int c = 0; c < 256; c++) {
            String u = Glyphen.unicode(glyph[c]);
            if (u == null && glyph[c] == null && c >= 32 && !"Symbol".equals(standard)
                    && !"ZapfDingbats".equals(standard)) {
                u = String.valueOf((char) c);
            }
            uni[c] = u;
        }
    }

    /** Liest {@code /ToUnicode} (bfchar und bfrange); was dort steht, gewinnt gegen die Kodierung. */
    private void toUnicodeLesen(PdfDatei d, Map<String, Object> f) throws IOException {
        Object t = d.aufloesen(f.get("ToUnicode"));
        if (!(t instanceof PdfParser.Strom s)) {
            return;
        }
        byte[] b;
        try {
            b = d.daten(s);
        } catch (IllegalArgumentException e) {
            return;
        }
        PdfParser p = new PdfParser(b, 0, true);
        String modus = "";
        java.util.List<Object> puffer = new java.util.ArrayList<>();
        while (true) {
            Object o;
            try {
                p.leerraum();
                if (p.pos >= b.length) {
                    break;
                }
                int vor = p.pos;
                try {
                    o = p.element();
                } catch (IllegalArgumentException x) {
                    if (p.pos == vor) {
                        p.pos++;
                    }
                    continue;
                }
            } catch (PdfParser.Ende e) {
                break;
            }
            if (o instanceof PdfParser.Wort w && o != PdfParser.NULL) {
                switch (w.wert) {
                    case "beginbfchar", "beginbfrange" -> {
                        modus = w.wert;
                        puffer.clear();
                    }
                    case "endbfchar" -> {
                        for (int i = 0; i + 1 < puffer.size(); i += 2) {
                            if (puffer.get(i) instanceof byte[] q && puffer.get(i + 1) instanceof byte[] z) {
                                toUnicode.put(zahl(q), utf16(z));
                            }
                        }
                        modus = "";
                    }
                    case "endbfrange" -> {
                        for (int i = 0; i + 2 < puffer.size(); i += 3) {
                            if (!(puffer.get(i) instanceof byte[] lo) || !(puffer.get(i + 1) instanceof byte[] hi)) {
                                continue;
                            }
                            int a = zahl(lo);
                            int e = zahl(hi);
                            Object ziel = puffer.get(i + 2);
                            for (int c = a; c <= e && c - a < 65536; c++) {
                                if (ziel instanceof byte[] z) {
                                    char[] ch = utf16(z).toCharArray();
                                    if (ch.length > 0) {
                                        ch[ch.length - 1] += (char) (c - a);
                                    }
                                    toUnicode.put(c, new String(ch));
                                } else if (ziel instanceof List<?> l && c - a < l.size()
                                        && l.get(c - a) instanceof byte[] z) {
                                    toUnicode.put(c, utf16(z));
                                }
                            }
                        }
                        modus = "";
                    }
                    default -> {
                    }
                }
            } else if (!modus.isEmpty()) {
                puffer.add(o);
            }
        }
        if (!zweiByte) {
            for (Map.Entry<Integer, String> e : toUnicode.entrySet()) {
                if (e.getKey() >= 0 && e.getKey() < 256) {
                    uni[e.getKey()] = e.getValue();
                }
            }
        }
    }

    private static int zahl(byte[] b) {
        int v = 0;
        for (byte x : b) {
            v = (v << 8) | (x & 0xFF);
        }
        return v;
    }

    private static String utf16(byte[] b) {
        if (b.length == 1) {
            return String.valueOf((char) (b[0] & 0xFF));
        }
        return new String(b, StandardCharsets.UTF_16BE);
    }

    // ------------------------------------------------------------------ Java-Schrift

    private void javaSchrift(PdfDatei d, Map<String, Object> beschreibung, Set<String> hinweise) {
        if (beschreibung != null) {
            for (String k : new String[] {"FontFile2", "FontFile3", "FontFile"}) {
                try {
                    Object o = d.aufloesen(beschreibung.get(k));
                    if (!(o instanceof PdfParser.Strom s)) {
                        continue;
                    }
                    String unter = PdfDatei.name(d.aufloesen(s.dict.get("Subtype")));
                    byte[] b = d.daten(s);
                    int art = k.equals("FontFile") ? Font.TYPE1_FONT : Font.TRUETYPE_FONT;
                    if (k.equals("FontFile3") && !"OpenType".equals(unter)) {
                        hinweise.add("eingebettete Schrift " + kurzname() + " (" + (unter == null ? "CFF" : unter)
                                + ") durch Ersatzschrift gemalt");
                        hinweis = "eingebettet (" + (unter == null ? "CFF" : unter) + "), Ersatzschrift";
                        break;
                    }
                    jfont = Font.createFont(art, new ByteArrayInputStream(b)).deriveFont(GROESSE);
                    eingebettet = true;
                    if (k.equals("FontFile2")) {
                        tafel = Zeichentafel.lesen(b);
                    }
                    return;
                } catch (Exception | Error e) {
                    hinweise.add("eingebettete Schrift " + kurzname() + " nicht ladbar, Ersatzschrift");
                    hinweis = "eingebettet, nicht ladbar – Ersatzschrift";
                    break;
                }
            }
        }
        String std = standard;
        int stil = Font.PLAIN;
        String n = (std != null ? std : name).toLowerCase(Locale.ROOT);
        if (n.contains("bold") || n.contains("black") || n.contains("heavy") || n.contains("semibold")) {
            stil |= Font.BOLD;
        }
        if (n.contains("italic") || n.contains("oblique")) {
            stil |= Font.ITALIC;
        }
        if (beschreibung != null) {
            long flags = 0;
            try {
                flags = d.zahl(beschreibung.get("Flags"), 0);
            } catch (IOException e) {
                flags = 0;
            }
            if ((flags & (1 << 6)) != 0) {
                stil |= Font.ITALIC;
            }
            if ((flags & (1 << 18)) != 0) {
                stil |= Font.BOLD;
            }
        }
        String familie;
        if (n.startsWith("times") || n.contains("serif") && !n.contains("sans") || n.contains("roman")
                || n.contains("georgia") || n.contains("garamond")) {
            familie = familie("Times New Roman", "Liberation Serif", "Tinos", "Gelasio", Font.SERIF);
        } else if (n.startsWith("courier") || n.contains("mono") || n.contains("consol")) {
            familie = familie("Courier New", "Liberation Mono", "Cousine", Font.MONOSPACED);
        } else if (n.startsWith("symbol") || n.contains("dingbat")) {
            familie = familie("Segoe UI Symbol", "DejaVu Sans", Font.SANS_SERIF);
        } else {
            familie = familie("Arial", "Liberation Sans", "Arimo", "Helvetica", Font.SANS_SERIF);
        }
        jfont = new Font(familie, stil, 1).deriveFont(GROESSE);
        if (std == null && !type3 && hinweis == null) {
            hinweis = "nicht eingebettet, Ersatz " + familie;
        }
    }

    private static synchronized String familie(String... wunsch) {
        if (familien == null) {
            familien = GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames(Locale.ROOT);
        }
        for (String w : wunsch) {
            for (String f : familien) {
                if (f.equalsIgnoreCase(w)) {
                    return f;
                }
            }
        }
        return wunsch[wunsch.length - 1];
    }

    // ------------------------------------------------------------------ Zugriff

    /** Der Name ohne Untermengen-Vorsilbe. */
    String kurzname() {
        return name.length() > 7 && name.charAt(6) == '+' ? name.substring(7) : name;
    }

    /** Die Zeichencodes einer Zeichenkette. */
    int[] codes(byte[] s) {
        if (!zweiByte) {
            int[] c = new int[s.length];
            for (int i = 0; i < s.length; i++) {
                c[i] = s[i] & 0xFF;
            }
            return c;
        }
        int[] c = new int[s.length / 2];
        for (int i = 0; i < c.length; i++) {
            c[i] = (s[2 * i] & 0xFF) << 8 | (s[2 * i + 1] & 0xFF);
        }
        return c;
    }

    /** Breite in 1000 Einheiten je Geviert. */
    float breite(int code) {
        if (zweiByte) {
            Float b = cidBreiten.get(code);
            return b != null ? b : standardBreite >= 0 ? standardBreite : 1000;
        }
        if (code >= 0 && code < 256 && breite[code] >= 0) {
            return breite[code];
        }
        if (code >= 0 && code < 256 && standard != null) {
            int b = Glyphen.breite(standard, glyph[code]);
            if (b >= 0) {
                return b;
            }
        }
        if (fehlbreite >= 0) {
            return fehlbreite;
        }
        // Ohne Angabe: die Ersatzschrift misst
        String u = unicode(code);
        if (u != null && jfont != null) {
            java.awt.font.FontRenderContext frc = new java.awt.font.FontRenderContext(null, true, true);
            return (float) (jfont.getStringBounds(u, frc).getWidth() * 1000 / GROESSE);
        }
        return 500;
    }

    /** Unicode eines Codes oder {@code null}. */
    String unicode(int code) {
        if (zweiByte) {
            return toUnicode.get(code);
        }
        return code >= 0 && code < 256 ? uni[code] : null;
    }

    /** Der Glyph eines Codes in der eingebetteten TrueType-Schrift oder −1: dann malt das Studio über Unicode. */
    int glyph(int code) {
        if (tafel == null) {
            return -1;
        }
        if (!zweiByte) {
            if (code < 0 || code > 255) {
                return -1;
            }
            // ohne Kodierung gelten die Codes nur in der Schrift selbst
            int mac = kodiert && !symbolisch ? Glyphen.macCode(glyph[code]) : code;
            return tafel.glyph(code, kodiert ? Glyphen.unicode(glyph[code]) : null, mac);
        }
        int g = code;
        if (cidZuGlyph != null) {
            g = 2 * code + 1 < cidZuGlyph.length ? (cidZuGlyph[2 * code] & 0xFF) << 8 | cidZuGlyph[2 * code + 1] & 0xFF : 0;
        }
        return g > 0 && g < tafel.glyphen() ? g : -1;
    }

    /** Wirkt {@code Tw} auf diesen Code (nur Einzelbyte 32)? */
    boolean wortabstand(int code) {
        return code == 32 && !zweiByte;
    }

    /** Die Java-Schrift in {@link #GROESSE}. */
    Font java() {
        return jfont;
    }

    boolean eingebettet() {
        return eingebettet;
    }

    @Override
    public String toString() {
        return kurzname() + " (" + typ + (standard != null && !eingebettet ? ", Standard-14" : "")
                + (eingebettet ? ", eingebettet" : "") + ")";
    }
}
