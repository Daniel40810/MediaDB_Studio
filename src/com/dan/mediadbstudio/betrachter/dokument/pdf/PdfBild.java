package com.dan.mediadbstudio.betrachter.dokument.pdf;

import com.dan.ordx.dokument.PdfDatei;
import com.dan.ordx.dokument.PdfParser;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;

/**
 * Bilder in PDF-Seiten (Entscheidung C1b-2 A): Bild-XObjects und Inline-Bilder als
 * {@link BufferedImage}. JPEG ({@code DCTDecode}) dekodiert ImageIO; Flate, ASCIIHex,
 * ASCII85, RunLength und unkomprimierte Daten entpackt {@link PdfDatei}. Farbräume Grau,
 * RGB, CMYK (vereinfacht), ICCBased (nach Komponenten), Indexed; Masken ({@code ImageMask})
 * in der Füllfarbe, weiche Masken ({@code SMask}) als Alpha. Was nicht geht, landet als
 * Hinweis und das Bild bleibt leer.
 */
final class PdfBild {

    private PdfBild() {
    }

    /** Ein Bild-XObject. */
    static BufferedImage lesen(PdfDatei d, PdfParser.Strom s, Color maske, Set<String> hinweise) throws IOException {
        Object[] r = d.datenBisBild(s);
        BufferedImage bi = dekodieren(d, s.dict, (byte[]) r[0], (String) r[1], maske, hinweise);
        if (bi != null) {
            Object sm = d.aufloesen(s.dict.get("SMask"));
            if (sm instanceof PdfParser.Strom m) {
                try {
                    Object[] mr = d.datenBisBild(m);
                    BufferedImage a = dekodieren(d, m.dict, (byte[]) mr[0], (String) mr[1], null, hinweise);
                    if (a != null) {
                        bi = alpha(bi, a);
                    }
                } catch (IllegalArgumentException x) {
                    hinweise.add("weiche Bildmaske nicht lesbar: " + x.getMessage());
                }
            }
        }
        return bi;
    }

    /** Ein Inline-Bild ({@code BI … ID … EI}) mit den Kurzformen der Schlüssel. */
    static BufferedImage inline(PdfDatei d, Map<String, Object> dict, byte[] daten, Map<String, Object> farbraeume,
            Color maske, Set<String> hinweise) throws IOException {
        Map<String, Object> voll = new java.util.LinkedHashMap<>();
        for (Map.Entry<String, Object> e : dict.entrySet()) {
            String k = switch (e.getKey()) {
                case "W" -> "Width";
                case "H" -> "Height";
                case "BPC" -> "BitsPerComponent";
                case "CS" -> "ColorSpace";
                case "IM" -> "ImageMask";
                case "D" -> "Decode";
                case "I" -> "Interpolate";
                default -> e.getKey();
            };
            Object v = e.getValue();
            if (k.equals("ColorSpace") && v instanceof PdfParser.Name n) {
                String c = switch (n.wert) {
                    case "G" -> "DeviceGray";
                    case "RGB" -> "DeviceRGB";
                    case "CMYK" -> "DeviceCMYK";
                    case "I" -> "Indexed";
                    default -> n.wert;
                };
                Object aus = farbraeume == null ? null : farbraeume.get(c);
                v = aus != null ? aus : new PdfParser.Name(c);
            }
            voll.put(k, v);
        }
        Object filter = dict.get("F");
        if (filter instanceof PdfParser.Name n) {
            voll.put("F", new PdfParser.Name(kurzfilter(n.wert)));
        } else if (filter instanceof List<?> l) {
            List<Object> neu = new java.util.ArrayList<>();
            for (Object o : l) {
                neu.add(o instanceof PdfParser.Name n ? new PdfParser.Name(kurzfilter(n.wert)) : o);
            }
            voll.put("F", neu);
        }
        Object[] r = d.entpacken(daten, voll);
        return dekodieren(d, voll, (byte[]) r[0], (String) r[1], maske, hinweise);
    }

    private static String kurzfilter(String f) {
        return switch (f) {
            case "AHx" -> "ASCIIHexDecode";
            case "A85" -> "ASCII85Decode";
            case "Fl" -> "FlateDecode";
            case "RL" -> "RunLengthDecode";
            case "DCT" -> "DCTDecode";
            case "CCF" -> "CCITTFaxDecode";
            case "LZW" -> "LZWDecode";
            default -> f;
        };
    }

    private static BufferedImage dekodieren(PdfDatei d, Map<String, Object> dict, byte[] daten, String bildfilter,
            Color maske, Set<String> hinweise) throws IOException {
        int w = (int) d.zahl(dict.get("Width"), 0);
        int h = (int) d.zahl(dict.get("Height"), 0);
        if (w <= 0 || h <= 0 || (long) w * h > 40_000_000L) {
            hinweise.add("Bild mit Maßen " + w + " × " + h + " übersprungen");
            return null;
        }
        if (bildfilter != null) {
            if (bildfilter.startsWith("DCT")) {
                try {
                    BufferedImage bi = ImageIO.read(new ByteArrayInputStream(daten));
                    if (bi == null) {
                        hinweise.add("JPEG im PDF nicht lesbar");
                    }
                    return bi;
                } catch (IOException | RuntimeException e) {
                    hinweise.add("JPEG im PDF nicht lesbar (" + e.getMessage() + ")");
                    return null;
                }
            }
            hinweise.add("Bildfilter " + bildfilter + " nicht unterstützt");
            return null;
        }
        boolean istMaske = Boolean.TRUE.equals(d.aufloesen(dict.get("ImageMask")));
        int bpc = istMaske ? 1 : (int) d.zahl(dict.get("BitsPerComponent"), 8);
        if (bpc != 1 && bpc != 2 && bpc != 4 && bpc != 8 && bpc != 16) {
            hinweise.add("Bild mit " + bpc + " Bit je Komponente nicht unterstützt");
            return null;
        }
        Object decode = d.aufloesen(dict.get("Decode"));
        if (istMaske) {
            boolean umkehren = decode instanceof List<?> l && !l.isEmpty() && PdfMaler.zahl(d.aufloesen(l.get(0)), 0) == 1;
            Color farbe = maske == null ? Color.BLACK : maske;
            BufferedImage bi = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            int zeile = (w + 7) / 8;
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int i = y * zeile + x / 8;
                    int bit = i < daten.length ? (daten[i] >> (7 - x % 8)) & 1 : 1;
                    if ((bit == 0) != umkehren) {
                        bi.setRGB(x, y, farbe.getRGB());
                    }
                }
            }
            return bi;
        }
        Farbraum fr = Farbraum.lesen(d, dict.get("ColorSpace"), hinweise);
        if (fr == null) {
            return null;
        }
        int n = fr.komponenten;
        int zeile = (w * n * bpc + 7) / 8;
        int max = (1 << Math.min(bpc, 15)) - 1;
        if (bpc == 16) {
            max = 65535;
        }
        double[] dmin = new double[n];
        double[] dmax = new double[n];
        for (int k = 0; k < n; k++) {
            dmin[k] = 0;
            dmax[k] = fr.indiziert ? max : 1;
            if (decode instanceof List<?> l && l.size() >= 2 * (k + 1)) {
                dmin[k] = PdfMaler.zahl(d.aufloesen(l.get(2 * k)), dmin[k]);
                dmax[k] = PdfMaler.zahl(d.aufloesen(l.get(2 * k + 1)), dmax[k]);
            }
        }
        BufferedImage bi = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        int[] px = new int[w];
        double[] v = new double[n];
        for (int y = 0; y < h; y++) {
            int basis = y * zeile;
            for (int x = 0; x < w; x++) {
                for (int k = 0; k < n; k++) {
                    int bitpos = (x * n + k) * bpc;
                    int roh = probe(daten, basis, bitpos, bpc);
                    v[k] = dmin[k] + roh * (dmax[k] - dmin[k]) / max;
                }
                px[x] = fr.rgb(v);
            }
            bi.setRGB(0, y, w, 1, px, 0, w);
        }
        return bi;
    }

    private static int probe(byte[] d, int basis, int bitpos, int bpc) {
        int i = basis + bitpos / 8;
        if (bpc == 8) {
            return i < d.length ? d[i] & 0xFF : 0;
        }
        if (bpc == 16) {
            return i + 1 < d.length ? (d[i] & 0xFF) << 8 | (d[i + 1] & 0xFF) : 0;
        }
        if (i >= d.length) {
            return 0;
        }
        int schieben = 8 - bpc - bitpos % 8;
        return (d[i] >> schieben) & ((1 << bpc) - 1);
    }

    /** Legt eine Graustufen-Maske als Alpha über das Bild (auf dessen Maße gestreckt). */
    private static BufferedImage alpha(BufferedImage bild, BufferedImage maske) {
        int w = bild.getWidth();
        int h = bild.getHeight();
        BufferedImage m = maske;
        if (m.getWidth() != w || m.getHeight() != h) {
            m = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = m.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(maske, 0, 0, w, h, null);
            g.dispose();
        }
        BufferedImage aus = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int a = m.getRGB(x, y) & 0xFF;
                aus.setRGB(x, y, (a << 24) | (bild.getRGB(x, y) & 0xFFFFFF));
            }
        }
        return aus;
    }

    /** Ein Farbraum für Bilder und Farboperatoren. */
    static final class Farbraum {
        final String name;
        final int komponenten;
        final boolean indiziert;
        private final Farbraum basis;
        private final byte[] tabelle;

        private Farbraum(String name, int komponenten, Farbraum basis, byte[] tabelle) {
            this.name = name;
            this.komponenten = komponenten;
            this.indiziert = basis != null;
            this.basis = basis;
            this.tabelle = tabelle;
        }

        static final Farbraum GRAU = new Farbraum("DeviceGray", 1, null, null);
        static final Farbraum RGB = new Farbraum("DeviceRGB", 3, null, null);
        static final Farbraum CMYK = new Farbraum("DeviceCMYK", 4, null, null);
        /** Muster, Separation ohne Umrechnung: gemalt als Grau. */
        static final Farbraum MUSTER = new Farbraum("Pattern", 1, null, null);

        static Farbraum lesen(PdfDatei d, Object o, Set<String> hinweise) throws IOException {
            Object a = d.aufloesen(o);
            if (a == null || a == PdfParser.NULL) {
                return GRAU;
            }
            if (a instanceof PdfParser.Name n) {
                return switch (n.wert) {
                    case "DeviceGray", "CalGray", "G" -> GRAU;
                    case "DeviceRGB", "CalRGB", "RGB" -> RGB;
                    case "DeviceCMYK", "CMYK" -> CMYK;
                    case "Pattern" -> MUSTER;
                    default -> {
                        hinweise.add("Farbraum " + n.wert + " als Grau gemalt");
                        yield GRAU;
                    }
                };
            }
            if (a instanceof List<?> l && !l.isEmpty()) {
                String art = PdfDatei.name(d.aufloesen(l.get(0)));
                if (art == null) {
                    return GRAU;
                }
                switch (art) {
                    case "ICCBased": {
                        Object s = l.size() > 1 ? d.aufloesen(l.get(1)) : null;
                        long nk = s instanceof PdfParser.Strom st ? d.zahl(st.dict.get("N"), 3) : 3;
                        return nk == 1 ? GRAU : nk == 4 ? CMYK : RGB;
                    }
                    case "CalGray":
                        return GRAU;
                    case "CalRGB", "Lab":
                        return RGB;
                    case "Indexed", "I": {
                        Farbraum b = l.size() > 1 ? lesen(d, l.get(1), hinweise) : RGB;
                        Object t = l.size() > 3 ? d.aufloesen(l.get(3)) : null;
                        byte[] tab = t instanceof byte[] tb ? tb : t instanceof PdfParser.Strom ts ? d.daten(ts) : new byte[0];
                        return new Farbraum("Indexed", 1, b, tab);
                    }
                    case "Pattern":
                        return MUSTER;
                    case "Separation", "DeviceN": {
                        hinweise.add("Farbraum " + art + " als Grau gemalt");
                        int nk = art.equals("DeviceN") && l.size() > 1 && d.aufloesen(l.get(1)) instanceof List<?> nl
                                ? nl.size() : 1;
                        return new Farbraum(art, nk, null, null);
                    }
                    default:
                        hinweise.add("Farbraum " + art + " als Grau gemalt");
                        return GRAU;
                }
            }
            return GRAU;
        }

        /** Werte 0–1 (bei Indexed der Index) → RGB. */
        int rgb(double[] v) {
            if (indiziert) {
                int i = (int) Math.round(v[0]);
                int nb = basis.komponenten;
                double[] b = new double[nb];
                for (int k = 0; k < nb; k++) {
                    int p = i * nb + k;
                    b[k] = p >= 0 && p < tabelle.length ? (tabelle[p] & 0xFF) / 255.0 : 0;
                }
                return basis.rgb(b);
            }
            switch (name) {
                case "DeviceRGB":
                    return rgb(v[0], v[1], v[2]);
                case "DeviceCMYK": {
                    double k = v[3];
                    return rgb((1 - v[0]) * (1 - k), (1 - v[1]) * (1 - k), (1 - v[2]) * (1 - k));
                }
                case "Separation", "DeviceN": {
                    double t = 0;
                    for (double x : v) {
                        t = Math.max(t, x);
                    }
                    return rgb(1 - t, 1 - t, 1 - t);
                }
                case "Pattern":
                    return rgb(0.5, 0.5, 0.5);
                default:
                    return rgb(v[0], v[0], v[0]);
            }
        }

        private static int rgb(double r, double g, double b) {
            return 0xFF000000 | k(r) << 16 | k(g) << 8 | k(b);
        }

        private static int k(double x) {
            return (int) Math.round(Math.max(0, Math.min(1, x)) * 255);
        }
    }
}
