package com.dan.mediadbstudio.betrachter.dokument.pdf;

import com.dan.ordx.dokument.PdfDatei;
import com.dan.ordx.dokument.PdfParser;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Eine PDF-Datei im Betrachter (Entscheidung C1-10 A, C1b-1 A): Querverweise und Objekte über
 * den Objektleser der Engine, dazu die Seiten mit ihren geerbten Einträgen, das
 * Infowörterbuch, das XMP-Paket und – über {@link PdfMaler} – Text, Schriften und Bilder jeder
 * Seite. Fehlen die Querverweise (F15), sucht der Leser die Objekte selbst und vermerkt das.
 *
 * <p>Wirft nie: was nicht geht, steht in {@link #befunde()} oder {@link #hinweise()}.</p>
 */
public final class PdfDokument {

    private static final Pattern VERSION = Pattern.compile("%PDF-(\\d\\.\\d)");
    private static final String[] INFO = {"Title", "Author", "Subject", "Keywords", "Creator", "Producer",
        "CreationDate", "ModDate", "Trapped"};
    /** PDFDocEncoding 0x80–0xA0 (ISO 32000-1, Anhang D), wie im Leser der Engine. */
    private static final String PDFDOC_80 = "\u2022\u2020\u2021\u2026\u2014\u2013\u0192\u2044\u2039\u203a\u2212"
        + "\u2030\u201e\u201c\u201d\u2018\u2019\u201a\u2122\ufb01\ufb02\u0141\u0152\u0160\u0178\u017d\u0131"
        + "\u0142\u0153\u0161\u017e\ufffd\u20ac";

    final PdfDatei datei;
    private final List<PdfSeite> seiten = new ArrayList<>();
    private final Map<String, String> info = new LinkedHashMap<>();
    private final List<String> befunde = new ArrayList<>();
    private final Set<String> hinweise = new LinkedHashSet<>();
    final Map<Object, PdfSchrift> schriften = new IdentityHashMap<>();
    final Map<Object, Map<Integer, BufferedImage>> bilder = new IdentityHashMap<>();
    private String version;
    private Integer fassungen;
    private String querverweise = "–";
    private String problem;
    private boolean verschluesselt;
    private boolean linearisiert;
    private String xmp;
    private Map<String, Object> katalog;

    private PdfDokument(byte[] d) {
        this.datei = newDatei(d);
    }

    private static PdfDatei newDatei(byte[] d) {
        try {
            return new PdfDatei(new com.dan.ordx.quelle.ByteQuelle(d));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Liest Querverweise, Katalog, Seitenbaum, Info und XMP. */
    public static PdfDokument lesen(byte[] d) {
        PdfDokument p = new PdfDokument(d);
        p.lesenIntern(d);
        return p;
    }

    private void lesenIntern(byte[] d) {
        String kopf = new String(d, 0, Math.min(1024, d.length), StandardCharsets.ISO_8859_1);
        Matcher mv = VERSION.matcher(kopf);
        version = mv.find() ? mv.group(1) : null;
        linearisiert = kopf.contains("/Linearized");
        if (version == null) {
            befunde.add("FEHLER Kopf %PDF-n.n fehlt");
        }
        try {
            datei.querverweise();
            if (datei.problem == null) {
                try {
                    katalog = datei.verzeichnis(datei.trailer.get("Root"));
                } catch (IllegalArgumentException x) {
                    datei.problem = x.getMessage();
                }
                if (katalog == null && datei.problem == null) {
                    datei.problem = "Katalog (/Root) nicht lesbar";
                }
            }
            if (datei.problem != null) {
                problem = datei.problem;
                datei.wiederherstellen();
                befunde.add("WARNUNG Querverweise fehlen oder sind fehlerhaft, Objekte selbst gesucht: " + problem);
                katalog = datei.verzeichnis(datei.trailer.get("Root"));
                querverweise = "wiederhergestellt (" + problem + ")";
            } else {
                fassungen = datei.fassungen - (linearisiert ? 1 : 0);
                querverweise = datei.mitTabelle && datei.mitStrom ? "Tabelle und Strom (hybrid)"
                        : datei.mitStrom ? "Strom" : "Tabelle";
                if (datei.eofFehlt) {
                    befunde.add("WARNUNG %%EOF fehlt nach startxref");
                }
            }
            Object v = datei.trailer.get("Encrypt");
            if (v != null && v != PdfParser.NULL) {
                verschluesselt = true;
                befunde.add("WARNUNG verschlüsselt – Inhalte lassen sich nicht zeigen");
            }
            if (katalog == null) {
                befunde.add("FEHLER Katalog (/Root) nicht gefunden");
                return;
            }
            String kv = PdfDatei.name(datei.aufloesen(katalog.get("Version")));
            if (kv != null && version != null && kv.matches("\\d\\.\\d") && kv.compareTo(version) > 0) {
                version = kv;
            }
            seitenLesen();
            if (!verschluesselt) {
                infoLesen();
                Object m = datei.aufloesen(katalog.get("Metadata"));
                if (m instanceof PdfParser.Strom s) {
                    try {
                        xmp = new String(datei.daten(s), StandardCharsets.UTF_8);
                    } catch (IllegalArgumentException x) {
                        befunde.add("WARNUNG XMP nicht lesbar: " + x.getMessage());
                    }
                }
            }
        } catch (IOException | RuntimeException x) {
            befunde.add("FEHLER " + (x.getMessage() == null ? x.toString() : x.getMessage()));
        }
    }

    private void seitenLesen() throws IOException {
        Object wurzel = katalog.get("Pages");
        if (datei.verzeichnis(wurzel) == null) {
            befunde.add("FEHLER Seitenbaum (/Pages) fehlt");
            return;
        }
        sammeln(wurzel, new LinkedHashMap<>(), new HashSet<>(), 0);
    }

    private void sammeln(Object knoten, Map<String, Object> geerbt, Set<Object> gesehen, int tiefe) throws IOException {
        if (tiefe > 64 || knoten instanceof PdfParser.Ref && !gesehen.add(knoten)) {
            befunde.add("WARNUNG Seitenbaum fehlerhaft (Zyklus oder zu tief)");
            return;
        }
        Map<String, Object> k = datei.verzeichnis(knoten);
        if (k == null) {
            return;
        }
        Map<String, Object> erbe = new LinkedHashMap<>(geerbt);
        for (String s : new String[] {"Resources", "MediaBox", "CropBox", "Rotate"}) {
            if (k.containsKey(s)) {
                erbe.put(s, k.get(s));
            }
        }
        Object kids = datei.aufloesen(k.get("Kids"));
        String typ = PdfDatei.name(k.get("Type"));
        if ("Page".equals(typ) || kids == null || kids == PdfParser.NULL) {
            Map<String, Object> res = datei.verzeichnis(erbe.get("Resources"));
            Rectangle2D mb = rechteck(erbe.get("MediaBox"));
            if (mb == null) {
                mb = new Rectangle2D.Double(0, 0, 595, 842);
                hinweise.add("Seite ohne /MediaBox: A4 angenommen");
            }
            Rectangle2D cb = rechteck(erbe.get("CropBox"));
            int dreh = (int) datei.zahl(erbe.get("Rotate"), 0);
            int nr = knoten instanceof PdfParser.Ref r ? r.nr : 0;
            seiten.add(new PdfSeite(seiten.size() + 1, nr, k, res == null ? new LinkedHashMap<>() : res, mb, cb, dreh));
            return;
        }
        if (kids instanceof List<?> l) {
            for (Object kind : l) {
                sammeln(kind, erbe, gesehen, tiefe + 1);
            }
        }
    }

    private Rectangle2D rechteck(Object o) throws IOException {
        Object a = datei.aufloesen(o);
        if (!(a instanceof List<?> l) || l.size() < 4) {
            return null;
        }
        double x0 = PdfMaler.zahl(datei.aufloesen(l.get(0)), 0);
        double y0 = PdfMaler.zahl(datei.aufloesen(l.get(1)), 0);
        double x1 = PdfMaler.zahl(datei.aufloesen(l.get(2)), 0);
        double y1 = PdfMaler.zahl(datei.aufloesen(l.get(3)), 0);
        Rectangle2D r = new Rectangle2D.Double(Math.min(x0, x1), Math.min(y0, y1), Math.abs(x1 - x0), Math.abs(y1 - y0));
        return r.getWidth() <= 0 || r.getHeight() <= 0 ? null : r;
    }

    private void infoLesen() {
        Map<String, Object> in;
        try {
            in = datei.verzeichnis(datei.trailer.get("Info"));
        } catch (IOException | RuntimeException x) {
            befunde.add("WARNUNG Infowörterbuch nicht lesbar: " + x.getMessage());
            return;
        }
        if (in == null) {
            return;
        }
        List<String> schluessel = new ArrayList<>(List.of(INFO));
        for (String k : in.keySet()) {
            if (!schluessel.contains(k)) {
                schluessel.add(k);
            }
        }
        for (String k : schluessel) {
            if (!in.containsKey(k)) {
                continue;
            }
            try {
                Object v = datei.aufloesen(in.get(k));
                String t = v instanceof byte[] b ? text(b) : v instanceof PdfParser.Name n ? n.wert : null;
                if (t != null && !t.isBlank()) {
                    info.put(k, t.trim());
                }
            } catch (IOException | RuntimeException x) {
                befunde.add("WARNUNG Infofeld " + k + ": " + x.getMessage());
            }
        }
    }

    /** Text einer PDF-Zeichenkette: UTF-16BE (FE FF), UTF-8 (EF BB BF) oder PDFDocEncoding. */
    static String text(byte[] b) {
        if (b.length >= 2 && (b[0] & 0xFF) == 0xFE && (b[1] & 0xFF) == 0xFF) {
            return new String(b, 2, b.length - 2, StandardCharsets.UTF_16BE);
        }
        if (b.length >= 3 && (b[0] & 0xFF) == 0xEF && (b[1] & 0xFF) == 0xBB && (b[2] & 0xFF) == 0xBF) {
            return new String(b, 3, b.length - 3, StandardCharsets.UTF_8);
        }
        StringBuilder sb = new StringBuilder(b.length);
        for (byte x : b) {
            int c = x & 0xFF;
            sb.append(c >= 0x80 && c <= 0xA0 ? PDFDOC_80.charAt(c - 0x80) : (char) c);
        }
        return sb.toString();
    }

    /** {@code D:20261220143000+01'00'} → {@code 20.12.2026 14:30:00 +01:00}; sonst unverändert. */
    public static String datum(String d) {
        if (d == null) {
            return null;
        }
        Matcher m = Pattern.compile("D:(\\d{4})(\\d{2})?(\\d{2})?(\\d{2})?(\\d{2})?(\\d{2})?([Zz+\\-])?(\\d{2})?'?(\\d{2})?'?")
                .matcher(d.trim());
        if (!m.matches()) {
            return d;
        }
        StringBuilder sb = new StringBuilder();
        sb.append(m.group(3) == null ? "01" : m.group(3)).append('.').append(m.group(2) == null ? "01" : m.group(2))
                .append('.').append(m.group(1));
        if (m.group(4) != null) {
            sb.append(' ').append(m.group(4)).append(':').append(m.group(5) == null ? "00" : m.group(5)).append(':')
                    .append(m.group(6) == null ? "00" : m.group(6));
        }
        if (m.group(7) != null) {
            sb.append(' ').append("Zz".contains(m.group(7)) ? "UTC" : m.group(7) + (m.group(8) == null ? "00" : m.group(8))
                    + ":" + (m.group(9) == null ? "00" : m.group(9)));
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ Seiten

    /** Liest jede Seite einmal ohne zu malen: Text, Schriften, Bilder, Hinweise. */
    public void alleSeitenLesen() {
        for (PdfSeite s : seiten) {
            seiteLesen(s);
        }
    }

    /** Liest eine Seite, falls noch nicht geschehen. */
    public void seiteLesen(PdfSeite s) {
        if (!s.gelesen) {
            new PdfMaler(this, s, null).seite();
        }
    }

    /**
     * Malt eine Seite: weißes Papier, dann den Inhalt.
     *
     * @param g     Ziel; seine Transformation bleibt unberührt
     * @param skala Bildpunkte je Punkt
     */
    public void malen(PdfSeite s, Graphics2D g, double skala) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setColor(Color.WHITE);
            // genau so groß wie die Seite: aufgerundet bliebe neben randlosen Bildern ein weißer Strich
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g2.fill(new Rectangle2D.Double(0, 0, s.breite() * skala, s.hoehe() * skala));
            if (verschluesselt) {
                return;
            }
            g2.transform(s.geraet(skala));
            new PdfMaler(this, s, g2).seite();
        } finally {
            g2.dispose();
        }
    }

    void hinweis(String h) {
        hinweise.add(h);
    }

    // ------------------------------------------------------------------ Zugriff

    /**
     * Breite eines Glyphen in einer Standard-14-Schrift (1000 Einheiten je Geviert) oder -1 –
     * die Tabelle, mit der das Studio Text ohne Breitenangabe streckt (Entscheidung C1b-3 A).
     */
    public static int standardbreite(String schrift, String glyph) {
        return Glyphen.breite(Glyphen.standard(schrift), glyph);
    }

    /**
     * Die Breiten einer Standard-14-Schrift für die 256 Codes einer Kodierung (etwa {@code WinAnsiEncoding}), in
     * 1000 Einheiten je Geviert; 0, wo die Kodierung keinen Glyphen hat. Damit misst der PDF-Schreiber des Studios
     * ({@code druck}, seit 1.0.2) seinen Text mit denselben Tabellen, mit denen der Betrachter ihn setzt.
     *
     * @return {@code null}, wenn Schrift oder Kodierung unbekannt sind
     */
    public static int[] standardbreiten(String schrift, String kodierung) {
        String s = Glyphen.standard(schrift);
        String[] k = Glyphen.kodierung(kodierung);
        if (s == null || k == null) {
            return null;
        }
        int[] b = new int[256];
        for (int i = 0; i < 256; i++) {
            b[i] = k[i] == null ? 0 : Math.max(0, Glyphen.breite(s, k[i]));
        }
        return b;
    }

    public String version() {
        return version;
    }

    /** Zahl der Fassungen; {@code null}, wenn die Querverweise fehlten. */
    public Integer fassungen() {
        return fassungen;
    }

    /** Tabelle, Strom, hybrid oder wiederhergestellt. */
    public String querverweise() {
        return querverweise;
    }

    public boolean wiederhergestellt() {
        return datei.wiederhergestellt;
    }

    public boolean verschluesselt() {
        return verschluesselt;
    }

    public boolean linearisiert() {
        return linearisiert;
    }

    public String xmp() {
        return xmp;
    }

    public List<PdfSeite> seiten() {
        return Collections.unmodifiableList(seiten);
    }

    public int seitenzahl() {
        return seiten.size();
    }

    /** Das Infowörterbuch in der üblichen Reihenfolge. */
    public Map<String, String> info() {
        return Collections.unmodifiableMap(info);
    }

    /** Befunde mit Stufe vorn, z. B. {@code WARNUNG Querverweise fehlen …}. */
    public List<String> befunde() {
        return Collections.unmodifiableList(befunde);
    }

    /** Was das Studio nicht oder nur angenähert zeigt: Dokument und alle gelesenen Seiten. */
    public Set<String> hinweise() {
        Set<String> s = new LinkedHashSet<>(hinweise);
        for (PdfSeite p : seiten) {
            s.addAll(p.hinweise);
        }
        return s;
    }

    public int objekte() {
        return datei.objektnummern().size();
    }

    /** Der Text aller gelesenen Seiten, durch Seitenwechsel ({@code \f}) getrennt. */
    public String text() {
        StringBuilder sb = new StringBuilder();
        for (PdfSeite s : seiten) {
            if (sb.length() > 0) {
                sb.append('\f');
            }
            sb.append(s.text().text());
        }
        return sb.toString();
    }
}
