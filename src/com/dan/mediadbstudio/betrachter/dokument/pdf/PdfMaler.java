package com.dan.mediadbstudio.betrachter.dokument.pdf;

import com.dan.ordx.dokument.PdfDatei;
import com.dan.ordx.dokument.PdfParser;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.awt.geom.AffineTransform;
import java.awt.geom.Area;
import java.awt.geom.GeneralPath;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Der Renderer des Studios (Entscheidung C1-10 A): führt den Inhaltsstrom einer Seite aus
 * (ISO 32000-1, Kapitel 8 und 9) und malt mit Java 2D – Pfade, Linien und Rechtecke,
 * Füllregeln und Beschneidung, Farben in Grau, RGB und CMYK, Deckkraft über
 * {@code gs}, Text in Standardschriften (auf die PDF-Breite gestreckt, C1b-3 A), Bilder und
 * Form-XObjects. Ohne {@link Graphics2D} läuft er nur durch und sammelt Text, Schriften,
 * Bilder und Hinweise.
 *
 * <p>Nicht unterstützt und nur als Hinweis vermerkt: Verläufe ({@code sh}, Musterfarben),
 * Type3-Glyphen (Ersatzschrift), Textbeschneidung (Modi 4–7), Mischmodi, weiche Masken in
 * {@code gs}, Bildfilter JPX, CCITT, JBIG2 und LZW.</p>
 */
final class PdfMaler {

    private static final int MAX_OPERATOREN = 2_000_000;
    private static final int MAX_TIEFE = 12;
    private static final FontRenderContext FRC = new FontRenderContext(null, true, true);

    private final PdfDokument dok;
    private final PdfDatei d;
    private final PdfSeite seite;
    private final Graphics2D g0;
    private final List<Textlauf> laeufe = new ArrayList<>();
    private final Deque<Zustand> stapel = new ArrayDeque<>();
    private final Set<Object> formen = new HashSet<>();
    private Zustand z = new Zustand();
    private GeneralPath pfad;
    private int beschneiden;
    private AffineTransform tm = new AffineTransform();
    private AffineTransform tlm = new AffineTransform();
    private int operatoren;
    private int tiefe;

    /** Grafikzustand (ISO 32000-1, 8.4). */
    private static final class Zustand implements Cloneable {
        AffineTransform ctm = new AffineTransform();
        Shape clip;
        Color fuellung = Color.BLACK;
        Color strich = Color.BLACK;
        PdfBild.Farbraum fuellRaum = PdfBild.Farbraum.GRAU;
        PdfBild.Farbraum strichRaum = PdfBild.Farbraum.GRAU;
        float fuellAlpha = 1;
        float strichAlpha = 1;
        float breite = 1;
        int kappe = BasicStroke.CAP_BUTT;
        int verbindung = BasicStroke.JOIN_MITER;
        float gehrung = 10;
        float[] strichelung;
        float phase;
        // Textzustand (9.3)
        PdfSchrift schrift;
        float groesse = 1;
        float zeichenabstand;
        float wortabstand;
        float skalierung = 1;
        float zeilenabstand;
        float hoch;
        int modus;

        @Override
        protected Zustand clone() {
            try {
                Zustand k = (Zustand) super.clone();
                k.ctm = new AffineTransform(ctm);
                return k;
            } catch (CloneNotSupportedException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    PdfMaler(PdfDokument dok, PdfSeite seite, Graphics2D g) {
        this.dok = dok;
        this.d = dok.datei;
        this.seite = seite;
        this.g0 = g;
        if (g != null) {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        }
    }

    static double zahl(Object o, double sonst) {
        return o instanceof Long l ? l : o instanceof Double x ? x : sonst;
    }

    private static float f(Object o) {
        return (float) zahl(o, 0);
    }

    // ------------------------------------------------------------------ Seite

    /** Führt alle Inhaltsströme der Seite aus. */
    void seite() {
        z.clip = seite.sichtbar;
        try {
            Object c = d.aufloesen(seite.dict.get("Contents"));
            ByteArrayOutputStream inhalt = new ByteArrayOutputStream();
            List<Object> teile = new ArrayList<>();
            if (c instanceof List<?> l) {
                teile.addAll(l);
            } else if (c != null && c != PdfParser.NULL) {
                teile.add(c);
            }
            for (Object t : teile) {
                Object s = d.aufloesen(t);
                if (s instanceof PdfParser.Strom st) {
                    try {
                        inhalt.write(d.daten(st));
                        inhalt.write('\n');
                    } catch (IllegalArgumentException x) {
                        hinweis("Inhaltsstrom nicht lesbar: " + x.getMessage());
                    }
                }
            }
            ausfuehren(inhalt.toByteArray(), seite.ressourcen);
            if (d.aufloesen(seite.dict.get("Annots")) instanceof List<?> a && !a.isEmpty()) {
                hinweis("Anmerkungen (" + a.size() + ") nicht gezeichnet");
            }
        } catch (IOException | RuntimeException x) {
            hinweis("Seite " + seite.nr + " abgebrochen: " + (x.getMessage() == null ? x.toString() : x.getMessage()));
        }
        if (!seite.gelesen) {
            seite.text = Seitentext.bauen(laeufe);
            seite.operatoren = operatoren;
            seite.gelesen = true;
        }
    }

    private void hinweis(String h) {
        if (!seite.gelesen) {
            seite.hinweise.add(h);
        }
    }

    // ------------------------------------------------------------------ Inhaltsstrom

    private void ausfuehren(byte[] inhalt, Map<String, Object> res) throws IOException {
        PdfParser p = new PdfParser(inhalt, 0, true);
        List<Object> ops = new ArrayList<>();
        while (operatoren < MAX_OPERATOREN) {
            Object o;
            p.leerraum();
            if (p.pos >= inhalt.length) {
                break;
            }
            int vor = p.pos;
            try {
                o = p.element();
            } catch (PdfParser.Ende e) {
                break;
            } catch (IllegalArgumentException e) {
                if (p.pos == vor) {
                    p.pos++;
                }
                ops.clear();
                continue;
            }
            if (o instanceof PdfParser.Wort w && o != PdfParser.NULL) {
                if (w.wert.equals("]") || w.wert.equals(">>")) {
                    continue;
                }
                operatoren++;
                try {
                    if (w.wert.equals("BI")) {
                        inlineBild(p, inhalt, res);
                    } else {
                        operator(w.wert, ops, res);
                    }
                } catch (IOException | RuntimeException x) {
                    hinweis("Operator " + w.wert + ": " + (x.getMessage() == null ? x.toString() : x.getMessage()));
                }
                ops.clear();
            } else {
                ops.add(o);
            }
        }
        if (operatoren >= MAX_OPERATOREN) {
            hinweis("mehr als " + MAX_OPERATOREN + " Operatoren – abgebrochen");
        }
    }

    private void operator(String op, List<Object> a, Map<String, Object> res) throws IOException {
        int n = a.size();
        switch (op) {
            // Grafikzustand
            case "q" -> stapel.push(z.clone());
            case "Q" -> {
                if (!stapel.isEmpty()) {
                    z = stapel.pop();
                }
            }
            case "cm" -> {
                if (n >= 6) {
                    z.ctm.concatenate(new AffineTransform(f(a.get(0)), f(a.get(1)), f(a.get(2)), f(a.get(3)),
                            f(a.get(4)), f(a.get(5))));
                }
            }
            case "w" -> z.breite = n > 0 ? f(a.get(0)) : z.breite;
            case "J" -> z.kappe = n > 0 ? kappe((int) zahl(a.get(0), 0)) : z.kappe;
            case "j" -> z.verbindung = n > 0 ? verbindung((int) zahl(a.get(0), 0)) : z.verbindung;
            case "M" -> z.gehrung = n > 0 ? Math.max(1, f(a.get(0))) : z.gehrung;
            case "d" -> strichelung(n > 0 ? a.get(0) : null, n > 1 ? f(a.get(1)) : 0);
            case "gs" -> {
                if (n > 0 && a.get(0) instanceof PdfParser.Name nm) {
                    extGState(ressource(res, "ExtGState", nm.wert));
                }
            }
            case "ri", "i" -> {
            }
            // Farben
            case "g" -> setzeFuellung(PdfBild.Farbraum.GRAU, a);
            case "G" -> setzeStrich(PdfBild.Farbraum.GRAU, a);
            case "rg" -> setzeFuellung(PdfBild.Farbraum.RGB, a);
            case "RG" -> setzeStrich(PdfBild.Farbraum.RGB, a);
            case "k" -> setzeFuellung(PdfBild.Farbraum.CMYK, a);
            case "K" -> setzeStrich(PdfBild.Farbraum.CMYK, a);
            case "cs" -> {
                z.fuellRaum = farbraum(a, res);
                z.fuellung = Color.BLACK;
            }
            case "CS" -> {
                z.strichRaum = farbraum(a, res);
                z.strich = Color.BLACK;
            }
            case "sc", "scn" -> setzeFuellung(z.fuellRaum, a);
            case "SC", "SCN" -> setzeStrich(z.strichRaum, a);
            // Pfade
            case "m" -> {
                if (n >= 2) {
                    pfad().moveTo(f(a.get(0)), f(a.get(1)));
                }
            }
            case "l" -> {
                if (n >= 2 && pfad != null && pfad.getCurrentPoint() != null) {
                    pfad.lineTo(f(a.get(0)), f(a.get(1)));
                }
            }
            case "c" -> {
                if (n >= 6 && pfad != null && pfad.getCurrentPoint() != null) {
                    pfad.curveTo(f(a.get(0)), f(a.get(1)), f(a.get(2)), f(a.get(3)), f(a.get(4)), f(a.get(5)));
                }
            }
            case "v" -> {
                if (n >= 4 && pfad != null && pfad.getCurrentPoint() != null) {
                    Point2D p = pfad.getCurrentPoint();
                    pfad.curveTo((float) p.getX(), (float) p.getY(), f(a.get(0)), f(a.get(1)), f(a.get(2)),
                            f(a.get(3)));
                }
            }
            case "y" -> {
                if (n >= 4 && pfad != null && pfad.getCurrentPoint() != null) {
                    pfad.curveTo(f(a.get(0)), f(a.get(1)), f(a.get(2)), f(a.get(3)), f(a.get(2)), f(a.get(3)));
                }
            }
            case "h" -> {
                if (pfad != null && pfad.getCurrentPoint() != null) {
                    pfad.closePath();
                }
            }
            case "re" -> {
                if (n >= 4) {
                    float x = f(a.get(0));
                    float y = f(a.get(1));
                    float w = f(a.get(2));
                    float h = f(a.get(3));
                    GeneralPath p = pfad();
                    p.moveTo(x, y);
                    p.lineTo(x + w, y);
                    p.lineTo(x + w, y + h);
                    p.lineTo(x, y + h);
                    p.closePath();
                }
            }
            // Malen
            case "S" -> malen(false, true, Path2D.WIND_NON_ZERO, false);
            case "s" -> malen(false, true, Path2D.WIND_NON_ZERO, true);
            case "f", "F" -> malen(true, false, Path2D.WIND_NON_ZERO, false);
            case "f*" -> malen(true, false, Path2D.WIND_EVEN_ODD, false);
            case "B" -> malen(true, true, Path2D.WIND_NON_ZERO, false);
            case "B*" -> malen(true, true, Path2D.WIND_EVEN_ODD, false);
            case "b" -> malen(true, true, Path2D.WIND_NON_ZERO, true);
            case "b*" -> malen(true, true, Path2D.WIND_EVEN_ODD, true);
            case "n" -> malen(false, false, Path2D.WIND_NON_ZERO, false);
            case "W" -> beschneiden = 1;
            case "W*" -> beschneiden = 2;
            // Text
            case "BT" -> {
                tm = new AffineTransform();
                tlm = new AffineTransform();
            }
            case "ET" -> {
            }
            case "Tc" -> z.zeichenabstand = n > 0 ? f(a.get(0)) : 0;
            case "Tw" -> z.wortabstand = n > 0 ? f(a.get(0)) : 0;
            case "Tz" -> z.skalierung = n > 0 ? f(a.get(0)) / 100f : 1;
            case "TL" -> z.zeilenabstand = n > 0 ? f(a.get(0)) : 0;
            case "Ts" -> z.hoch = n > 0 ? f(a.get(0)) : 0;
            case "Tr" -> z.modus = n > 0 ? (int) zahl(a.get(0), 0) : 0;
            case "Tf" -> {
                if (n >= 2 && a.get(0) instanceof PdfParser.Name nm) {
                    z.schrift = schrift(res, nm.wert);
                    z.groesse = f(a.get(1));
                }
            }
            case "Td" -> {
                if (n >= 2) {
                    zeile(f(a.get(0)), f(a.get(1)));
                }
            }
            case "TD" -> {
                if (n >= 2) {
                    z.zeilenabstand = -f(a.get(1));
                    zeile(f(a.get(0)), f(a.get(1)));
                }
            }
            case "Tm" -> {
                if (n >= 6) {
                    tlm = new AffineTransform(f(a.get(0)), f(a.get(1)), f(a.get(2)), f(a.get(3)), f(a.get(4)),
                            f(a.get(5)));
                    tm = new AffineTransform(tlm);
                }
            }
            case "T*" -> zeile(0, -z.zeilenabstand);
            case "Tj" -> {
                if (n > 0 && a.get(n - 1) instanceof byte[] s) {
                    text(s);
                }
            }
            case "TJ" -> {
                if (n > 0 && a.get(n - 1) instanceof List<?> l) {
                    for (Object o : l) {
                        if (o instanceof byte[] s) {
                            text(s);
                        } else if (o instanceof Long || o instanceof Double) {
                            tm.translate(-zahl(o, 0) / 1000.0 * z.groesse * z.skalierung, 0);
                        }
                    }
                }
            }
            case "'" -> {
                zeile(0, -z.zeilenabstand);
                if (n > 0 && a.get(n - 1) instanceof byte[] s) {
                    text(s);
                }
            }
            case "\"" -> {
                if (n >= 3) {
                    z.wortabstand = f(a.get(0));
                    z.zeichenabstand = f(a.get(1));
                }
                zeile(0, -z.zeilenabstand);
                if (n > 0 && a.get(n - 1) instanceof byte[] s) {
                    text(s);
                }
            }
            // XObjects, Verläufe
            case "Do" -> {
                if (n > 0 && a.get(0) instanceof PdfParser.Name nm) {
                    xobjekt(res, nm.wert);
                }
            }
            case "sh" -> hinweis("Verläufe (sh) nicht gezeichnet");
            case "d0", "d1", "BX", "EX", "MP", "DP", "BMC", "BDC", "EMC" -> {
            }
            case "ID", "EI" -> {
            }
            default -> hinweis("unbekannter Operator " + op);
        }
    }

    private static int kappe(int i) {
        return i == 1 ? BasicStroke.CAP_ROUND : i == 2 ? BasicStroke.CAP_SQUARE : BasicStroke.CAP_BUTT;
    }

    private static int verbindung(int i) {
        return i == 1 ? BasicStroke.JOIN_ROUND : i == 2 ? BasicStroke.JOIN_BEVEL : BasicStroke.JOIN_MITER;
    }

    private void strichelung(Object feld, float phase) throws IOException {
        Object a = d.aufloesen(feld);
        if (!(a instanceof List<?> l) || l.isEmpty()) {
            z.strichelung = null;
            return;
        }
        float[] s = new float[l.size()];
        float summe = 0;
        for (int i = 0; i < s.length; i++) {
            s[i] = Math.max(0, f(d.aufloesen(l.get(i))));
            summe += s[i];
        }
        z.strichelung = summe <= 0 ? null : s;
        z.phase = phase;
    }

    private Object ressource(Map<String, Object> res, String art, String name) throws IOException {
        Map<String, Object> m = res == null ? null : d.verzeichnis(res.get(art));
        return m == null ? null : m.get(name);
    }

    private void extGState(Object o) throws IOException {
        Map<String, Object> g = d.verzeichnis(o);
        if (g == null) {
            return;
        }
        for (Map.Entry<String, Object> e : g.entrySet()) {
            Object v = d.aufloesen(e.getValue());
            switch (e.getKey()) {
                case "LW" -> z.breite = f(v);
                case "LC" -> z.kappe = kappe((int) zahl(v, 0));
                case "LJ" -> z.verbindung = verbindung((int) zahl(v, 0));
                case "ML" -> z.gehrung = Math.max(1, f(v));
                case "CA" -> z.strichAlpha = Math.max(0, Math.min(1, f(v)));
                case "ca" -> z.fuellAlpha = Math.max(0, Math.min(1, f(v)));
                case "D" -> {
                    if (v instanceof List<?> l && l.size() >= 2) {
                        strichelung(l.get(0), f(d.aufloesen(l.get(1))));
                    }
                }
                case "Font" -> {
                    if (v instanceof List<?> l && l.size() >= 2) {
                        Map<String, Object> fd = d.verzeichnis(l.get(0));
                        if (fd != null) {
                            z.schrift = schrift(fd);
                            z.groesse = f(d.aufloesen(l.get(1)));
                        }
                    }
                }
                case "SMask" -> {
                    if (!(v instanceof PdfParser.Name nm && nm.wert.equals("None"))) {
                        hinweis("weiche Masken (SMask in gs) nicht gezeichnet");
                    }
                }
                case "BM" -> {
                    String bm = v instanceof PdfParser.Name nm ? nm.wert
                            : v instanceof List<?> l && !l.isEmpty() ? PdfDatei.name(d.aufloesen(l.get(0))) : null;
                    if (bm != null && !bm.equals("Normal") && !bm.equals("Compatible")) {
                        hinweis("Mischmodus " + bm + " als Normal gezeichnet");
                    }
                }
                default -> {
                }
            }
        }
    }

    private PdfBild.Farbraum farbraum(List<Object> a, Map<String, Object> res) throws IOException {
        if (a.isEmpty() || !(a.get(0) instanceof PdfParser.Name nm)) {
            return PdfBild.Farbraum.GRAU;
        }
        Object eintrag = switch (nm.wert) {
            case "DeviceGray", "DeviceRGB", "DeviceCMYK", "Pattern" -> nm;
            default -> ressource(res, "ColorSpace", nm.wert);
        };
        PdfBild.Farbraum f = PdfBild.Farbraum.lesen(d, eintrag == null ? nm : eintrag, laufHinweise());
        if (f == PdfBild.Farbraum.MUSTER) {
            hinweis("Musterfarben (Pattern) als Grau gezeichnet");
        }
        return f;
    }

    private Set<String> laufHinweise() {
        return seite.gelesen ? new HashSet<>() : seite.hinweise;
    }

    private Color farbe(PdfBild.Farbraum raum, List<Object> a) {
        int n = raum.komponenten;
        double[] v = new double[n];
        int zahlen = 0;
        for (Object o : a) {
            if (o instanceof Long || o instanceof Double) {
                zahlen++;
            }
        }
        if (raum == PdfBild.Farbraum.MUSTER) {
            return new Color(0x808080);
        }
        if (zahlen < n) {
            // Anzahl passt nicht: aus der Zahl der Werte raten
            raum = zahlen >= 4 ? PdfBild.Farbraum.CMYK : zahlen == 3 ? PdfBild.Farbraum.RGB : PdfBild.Farbraum.GRAU;
            n = raum.komponenten;
            v = new double[n];
        }
        int k = 0;
        for (Object o : a) {
            if ((o instanceof Long || o instanceof Double) && k < n) {
                v[k++] = zahl(o, 0);
            }
        }
        return new Color(raum.rgb(v), false);
    }

    private void setzeFuellung(PdfBild.Farbraum raum, List<Object> a) {
        z.fuellRaum = raum;
        z.fuellung = farbe(raum, a);
    }

    private void setzeStrich(PdfBild.Farbraum raum, List<Object> a) {
        z.strichRaum = raum;
        z.strich = farbe(raum, a);
    }

    // ------------------------------------------------------------------ Pfade

    private GeneralPath pfad() {
        if (pfad == null) {
            pfad = new GeneralPath(Path2D.WIND_NON_ZERO);
        }
        return pfad;
    }

    private void malen(boolean fuellen, boolean strich, int regel, boolean schliessen) {
        GeneralPath p = pfad;
        pfad = null;
        int clip = beschneiden;
        beschneiden = 0;
        if (p == null) {
            return;
        }
        if (schliessen && p.getCurrentPoint() != null) {
            p.closePath();
        }
        p.setWindingRule(regel);
        if (g0 != null && (fuellen || strich)) {
            Graphics2D g = (Graphics2D) g0.create();
            try {
                g.clip(z.clip);
                g.transform(z.ctm);
                if (fuellen) {
                    g.setComposite(alpha(z.fuellAlpha));
                    g.setColor(z.fuellung);
                    g.fill(p);
                }
                if (strich) {
                    g.setComposite(alpha(z.strichAlpha));
                    g.setColor(z.strich);
                    g.setStroke(strich(g.getTransform()));
                    g.draw(p);
                }
            } finally {
                g.dispose();
            }
        }
        if (clip != 0) {
            GeneralPath c = new GeneralPath(p);
            c.setWindingRule(clip == 2 ? Path2D.WIND_EVEN_ODD : Path2D.WIND_NON_ZERO);
            Area neu = new Area(z.ctm.createTransformedShape(c));
            Area alt = new Area(z.clip);
            alt.intersect(neu);
            z.clip = alt;
        }
    }

    private static AlphaComposite alpha(float a) {
        return a >= 1 ? AlphaComposite.SrcOver : AlphaComposite.getInstance(AlphaComposite.SRC_OVER, a);
    }

    /** Linie in Benutzereinheiten; Breite 0 (und alles darunter) ergibt einen Bildpunkt. */
    private BasicStroke strich(AffineTransform geraet) {
        double skala = Math.sqrt(Math.abs(geraet.getDeterminant()));
        float min = skala > 0 ? (float) (1 / skala) : 1;
        float b = Math.max(z.breite, min);
        float[] s = z.strichelung;
        if (s != null) {
            float[] k = new float[s.length];
            for (int i = 0; i < s.length; i++) {
                k[i] = Math.max(s[i], min / 4);
            }
            s = k;
        }
        return new BasicStroke(b, z.kappe, z.verbindung, z.gehrung, s, z.phase);
    }

    // ------------------------------------------------------------------ Text

    private void zeile(float tx, float ty) {
        tlm.translate(tx, ty);
        tm = new AffineTransform(tlm);
    }

    private PdfSchrift schrift(Map<String, Object> res, String name) throws IOException {
        Map<String, Object> fd = d.verzeichnis(ressource(res, "Font", name));
        if (fd == null) {
            hinweis("Schrift " + name + " fehlt in den Ressourcen");
            return null;
        }
        return schrift(fd);
    }

    private PdfSchrift schrift(Map<String, Object> fd) throws IOException {
        PdfSchrift s = dok.schriften.get(fd);
        if (s == null) {
            Set<String> h = new HashSet<>();
            s = PdfSchrift.lesen(d, fd, h);
            for (String x : h) {
                dok.hinweis(x);
            }
            dok.schriften.put(fd, s);
        }
        if (!seite.gelesen) {
            seite.schriften.add(s.toString());
            if (s.type3) {
                hinweis("Type3-Schrift " + s.kurzname() + " mit Ersatzschrift gemalt");
            }
        }
        return s;
    }

    private void text(byte[] s) {
        PdfSchrift f = z.schrift;
        if (f == null) {
            hinweis("Text ohne Schrift (Tf fehlt)");
            return;
        }
        int[] codes = f.codes(s);
        int n = codes.length;
        float fs = z.groesse;
        float th = z.skalierung;
        float[] x = new float[n + 1];
        String[] uni = new String[n];
        int[] glyph = new int[n];
        int bekannt = 0;
        float[] w = new float[n];
        boolean einfach = z.zeichenabstand == 0 && z.wortabstand == 0;
        for (int i = 0; i < n; i++) {
            w[i] = f.breite(codes[i]) / 1000f;
            float vor = w[i] * fs + z.zeichenabstand + (f.wortabstand(codes[i]) ? z.wortabstand : 0);
            x[i + 1] = x[i] + vor * th;
            uni[i] = f.unicode(codes[i]);
            glyph[i] = f.glyph(codes[i]);
            bekannt += glyph[i] >= 0 ? 1 : 0;
        }
        AffineTransform t0 = new AffineTransform(z.ctm);
        t0.concatenate(tm);
        t0.translate(0, z.hoch);
        if (!seite.gelesen) {
            laeufe.add(new Textlauf(t0, fs, x, uni));
        }
        int modus = z.modus & 3;
        if (g0 != null && modus != 3 && n > 0) {
            if ((z.modus & 4) != 0) {
                hinweis("Textbeschneidung (Tr " + z.modus + ") nicht ausgeführt");
            }
            Graphics2D g = (Graphics2D) g0.create();
            try {
                g.clip(z.clip);
                g.transform(t0);
                Font jf = f.java();
                if (einfach && n > 1 && bekannt == n) {
                    float pdf = 0;
                    for (float b : w) {
                        pdf += b;
                    }
                    glyphen(g, jf.createGlyphVector(FRC, glyph), 0, pdf, fs, th, modus);
                } else if (einfach && n > 1 && bekannt == 0) {
                    StringBuilder sb = new StringBuilder();
                    float pdf = 0;
                    for (int i = 0; i < n; i++) {
                        sb.append(uni[i] == null ? " " : uni[i]);
                        pdf += w[i];
                    }
                    glyphen(g, jf.createGlyphVector(FRC, sb.toString()), 0, pdf, fs, th, modus);
                } else {
                    for (int i = 0; i < n; i++) {
                        if (glyph[i] >= 0) {
                            glyphen(g, jf.createGlyphVector(FRC, new int[] {glyph[i]}), x[i], w[i], fs, th, modus);
                        } else if (uni[i] != null && !uni[i].isBlank()) {
                            glyphen(g, jf.createGlyphVector(FRC, uni[i]), x[i], w[i], fs, th, modus);
                        }
                    }
                }
            } finally {
                g.dispose();
            }
        }
        tm.translate(x[n], 0);
    }

    /**
     * Malt Glyphen an Stelle {@code x0} (Textraum), so gestreckt, dass sie {@code pdfBreite}
     * Geviert breit sind.
     */
    private void glyphen(Graphics2D g, GlyphVector gv, float x0, float pdfBreite, float fs, float th, int modus) {
        double java = gv.getGlyphPosition(gv.getNumGlyphs()).getX() / PdfSchrift.GROESSE;
        double sx = java > 1e-6 && pdfBreite > 0 ? pdfBreite / java : 1;
        Graphics2D t = (Graphics2D) g.create();
        try {
            t.translate(x0, 0);
            t.scale(fs * th * sx / PdfSchrift.GROESSE, -fs / PdfSchrift.GROESSE);
            Shape umriss = modus == 0 ? null : gv.getOutline();
            if (modus == 0 || modus == 2) {
                t.setComposite(alpha(z.fuellAlpha));
                t.setColor(z.fuellung);
                if (umriss == null) {
                    t.drawGlyphVector(gv, 0, 0);
                } else {
                    t.fill(umriss);
                }
            }
            if (modus == 1 || modus == 2) {
                t.setComposite(alpha(z.strichAlpha));
                t.setColor(z.strich);
                t.setStroke(strich(t.getTransform()));
                t.draw(umriss);
            }
        } finally {
            t.dispose();
        }
    }

    // ------------------------------------------------------------------ XObjects und Bilder

    private void xobjekt(Map<String, Object> res, String name) throws IOException {
        Object ref = ressource(res, "XObject", name);
        Object o = d.aufloesen(ref);
        if (!(o instanceof PdfParser.Strom s)) {
            hinweis("XObject " + name + " fehlt");
            return;
        }
        String typ = PdfDatei.name(d.aufloesen(s.dict.get("Subtype")));
        if ("Image".equals(typ)) {
            BufferedImage bi = bild(s);
            if (!seite.gelesen) {
                seite.bilder++;
            }
            zeichneBild(bi);
        } else if ("Form".equals(typ)) {
            if (tiefe >= MAX_TIEFE || !formen.add(s)) {
                hinweis("Form-XObject " + name + " verschachtelt sich selbst – übersprungen");
                return;
            }
            tiefe++;
            Zustand vorher = z.clone();
            try {
                Object m = d.aufloesen(s.dict.get("Matrix"));
                if (m instanceof List<?> l && l.size() >= 6) {
                    z.ctm.concatenate(new AffineTransform(f(d.aufloesen(l.get(0))), f(d.aufloesen(l.get(1))),
                            f(d.aufloesen(l.get(2))), f(d.aufloesen(l.get(3))), f(d.aufloesen(l.get(4))),
                            f(d.aufloesen(l.get(5)))));
                }
                Object bb = d.aufloesen(s.dict.get("BBox"));
                if (bb instanceof List<?> l && l.size() >= 4) {
                    double x0 = zahl(d.aufloesen(l.get(0)), 0);
                    double y0 = zahl(d.aufloesen(l.get(1)), 0);
                    double x1 = zahl(d.aufloesen(l.get(2)), 0);
                    double y1 = zahl(d.aufloesen(l.get(3)), 0);
                    Area a = new Area(z.clip);
                    a.intersect(new Area(z.ctm.createTransformedShape(new Rectangle2D.Double(Math.min(x0, x1),
                            Math.min(y0, y1), Math.abs(x1 - x0), Math.abs(y1 - y0)))));
                    z.clip = a;
                }
                Map<String, Object> eigene = d.verzeichnis(s.dict.get("Resources"));
                AffineTransform tmVorher = tm;
                AffineTransform tlmVorher = tlm;
                ausfuehren(d.daten(s), eigene != null ? eigene : res);
                tm = tmVorher;
                tlm = tlmVorher;
            } finally {
                z = vorher;
                formen.remove(s);
                tiefe--;
            }
        } else {
            hinweis("XObject-Art " + typ + " nicht gezeichnet");
        }
    }

    private BufferedImage bild(PdfParser.Strom s) {
        boolean maske = Boolean.TRUE.equals(aufloesenSicher(s.dict.get("ImageMask")));
        int schluessel = maske ? z.fuellung.getRGB() : 0;
        Map<Integer, BufferedImage> m = dok.bilder.computeIfAbsent(s, k -> new HashMap<>());
        if (m.containsKey(schluessel)) {
            return m.get(schluessel);
        }
        BufferedImage bi = null;
        try {
            bi = PdfBild.lesen(d, s, z.fuellung, laufHinweise());
        } catch (IOException | RuntimeException x) {
            hinweis("Bild nicht lesbar: " + x.getMessage());
        }
        m.put(schluessel, bi);
        return bi;
    }

    private Object aufloesenSicher(Object o) {
        try {
            return d.aufloesen(o);
        } catch (IOException e) {
            return null;
        }
    }

    private void zeichneBild(BufferedImage bi) {
        if (g0 == null) {
            return;
        }
        Graphics2D g = (Graphics2D) g0.create();
        try {
            g.clip(z.clip);
            g.transform(z.ctm);
            if (bi == null) {
                // Platzhalter: helles Feld mit Kreuz
                g.setColor(new Color(0xE6E9EE));
                g.fill(new Rectangle2D.Double(0, 0, 1, 1));
                g.setColor(new Color(0x9AA3AF));
                g.setStroke(new BasicStroke((float) (1 / Math.max(1e-6, Math.sqrt(Math.abs(g.getTransform()
                        .getDeterminant()))))));
                g.draw(new Rectangle2D.Double(0, 0, 1, 1));
                g.draw(new java.awt.geom.Line2D.Double(0, 0, 1, 1));
                g.draw(new java.awt.geom.Line2D.Double(0, 1, 1, 0));
                return;
            }
            g.setComposite(alpha(z.fuellAlpha));
            AffineTransform t = new AffineTransform(1.0 / bi.getWidth(), 0, 0, -1.0 / bi.getHeight(), 0, 1);
            double geraet = Math.sqrt(Math.abs(g.getTransform().getDeterminant())) / Math.sqrt((double) bi.getWidth()
                    * bi.getHeight());
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, geraet < 1
                    ? RenderingHints.VALUE_INTERPOLATION_BICUBIC : RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(bi, t, null);
        } finally {
            g.dispose();
        }
    }

    /** {@code BI <Verzeichnis> ID <Daten> EI}. */
    private void inlineBild(PdfParser p, byte[] inhalt, Map<String, Object> res) throws IOException {
        Map<String, Object> dict = new LinkedHashMap<>();
        while (true) {
            Object k = p.element();
            if (k instanceof PdfParser.Wort w && w.wert.equals("ID")) {
                break;
            }
            if (k instanceof PdfParser.Name nm) {
                dict.put(nm.wert, p.wert());
            }
        }
        int start = p.pos;
        if (start < inhalt.length && PdfParser.leer(inhalt[start] & 0xFF)) {
            start++;
        }
        int ende = -1;
        for (int i = start; i + 1 < inhalt.length; i++) {
            if (inhalt[i] == 'E' && inhalt[i + 1] == 'I' && (i == start || PdfParser.leer(inhalt[i - 1] & 0xFF))
                    && (i + 2 >= inhalt.length || PdfParser.leer(inhalt[i + 2] & 0xFF))) {
                ende = i;
                break;
            }
        }
        if (ende < 0) {
            hinweis("Inline-Bild ohne EI");
            p.pos = inhalt.length;
            return;
        }
        int datenEnde = ende;
        if (datenEnde > start && PdfParser.leer(inhalt[datenEnde - 1] & 0xFF)) {
            datenEnde--;
        }
        byte[] daten = java.util.Arrays.copyOfRange(inhalt, start, datenEnde);
        p.pos = ende + 2;
        if (!seite.gelesen) {
            seite.bilder++;
        }
        BufferedImage bi = null;
        try {
            Map<String, Object> raeume = res == null ? null : d.verzeichnis(res.get("ColorSpace"));
            bi = PdfBild.inline(d, dict, daten, raeume, z.fuellung, laufHinweise());
        } catch (IOException | RuntimeException x) {
            hinweis("Inline-Bild nicht lesbar: " + x.getMessage());
        }
        zeichneBild(bi);
    }
}
