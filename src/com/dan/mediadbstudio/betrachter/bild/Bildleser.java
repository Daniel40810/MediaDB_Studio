package com.dan.mediadbstudio.betrachter.bild;

import com.dan.mediadbstudio.betrachter.bild.Dekoder;
import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.color.ColorSpace;
import java.awt.image.BufferedImage;
import java.awt.image.ColorModel;
import java.awt.image.IndexColorModel;
import java.awt.image.Raster;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.stream.ImageInputStream;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;

/**
 * Dekodiert ein Bild für den Betrachter (Entscheidung C1-2 A): erst ImageIO mit allen
 * Einzelbildern und den Originalwerten, sonst die ORDX-Engine über ihre Pixel-Senke wie
 * die Vorschau (A2-7). Warnungen des Dekoders bleiben erhalten; ein abgeschnittenes JPEG
 * kommt so weit, wie es lesbar ist.
 */
public final class Bildleser {

    /** Höchstens so viele Einzelbilder (Speicher). */
    public static final int EINZELBILDER = 64;

    /** Ergebnis: das Bild oder {@code null}, dazu, was schiefging. */
    public record Ergebnis(Bilddaten daten, List<String> meldungen) {
    }

    private Bildleser() {
    }

    public static Ergebnis lesen(byte[] daten, String name) {
        List<String> meldungen = new ArrayList<>();
        if (daten == null || daten.length == 0) {
            meldungen.add("kein Inhalt (0 Byte)");
            return new Ergebnis(null, meldungen);
        }
        Bilddaten b = imageIo(daten, meldungen);
        if (b == null) {
            java.awt.image.BufferedImage o = Dekoder.ordx(daten, name);
            if (o != null) {
                List<Einzelbild> l = new ArrayList<>();
                l.add(Einzelbild.aus(o, null, 0, 0, 0));
                b = new Bilddaten(l, "ORDX", formatNachName(name), "RGBA, 8 Bit je Kanal (ORDX-Pixel-Senke)", 8, false,
                        meldungen);
            } else {
                meldungen.add("weder ImageIO noch die ORDX-Engine liefern Pixel");
            }
        }
        return new Ergebnis(b, meldungen);
    }

    private static String formatNachName(String name) {
        int i = name == null ? -1 : name.lastIndexOf('.');
        return i < 0 ? "?" : name.substring(i + 1).toLowerCase(java.util.Locale.ROOT);
    }

    private static Bilddaten imageIo(byte[] daten, List<String> meldungen) {
        ImageIO.setUseCache(false);
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(daten))) {
            Iterator<ImageReader> it = ImageIO.getImageReaders(in);
            if (!it.hasNext()) {
                return null;
            }
            ImageReader r = it.next();
            List<String> warnungen = new ArrayList<>(meldungen);
            try {
                r.setInput(in, false, false);
                r.addIIOReadWarningListener((quelle, w) -> warnungen.add("ImageIO: " + w));
                String format = r.getFormatName().toLowerCase(java.util.Locale.ROOT);
                int n;
                try {
                    n = r.getNumImages(true);
                } catch (IOException | RuntimeException x) {
                    n = 1;
                }
                n = Math.max(1, Math.min(n, EINZELBILDER));
                List<Einzelbild> bilder = new ArrayList<>();
                BufferedImage erstes;
                if ("gif".equals(format) && n > 1) {
                    erstes = gif(r, n, bilder, warnungen);
                } else {
                    erstes = r.read(0);
                    bilder.add(Einzelbild.aus(anzeige(erstes), erstes, 0, 0, 0));
                    for (int i = 1; i < n; i++) {
                        try {
                            BufferedImage o = r.read(i);
                            bilder.add(Einzelbild.aus(anzeige(o), o, 0, 0, 0));
                        } catch (IOException | RuntimeException x) {
                            warnungen.add("Einzelbild " + (i + 1) + ": " + x.getMessage());
                            break;
                        }
                    }
                }
                ColorModel cm = erstes.getColorModel();
                return new Bilddaten(bilder, "ImageIO", format, farbmodell(cm), cm.getComponentSize(0),
                        cm instanceof IndexColorModel, warnungen);
            } catch (IOException | RuntimeException x) {
                meldungen.add("ImageIO (" + r.getFormatName() + "): " + (x.getMessage() == null
                        ? x.getClass().getSimpleName() : x.getMessage()));
                return null;
            } finally {
                r.dispose();
            }
        } catch (IOException x) {
            meldungen.add("ImageIO: " + x.getMessage());
            return null;
        }
    }

    /** Setzt die Teilbilder eines animierten GIF auf der logischen Fläche zusammen. */
    private static BufferedImage gif(ImageReader r, int n, List<Einzelbild> bilder, List<String> warnungen)
            throws IOException {
        int bw = -1;
        int bh = -1;
        IIOMetadata sm = r.getStreamMetadata();
        if (sm != null) {
            Node lsd = kind(sm.getAsTree("javax_imageio_gif_stream_1.0"), "LogicalScreenDescriptor");
            bw = zahl(lsd, "logicalScreenWidth", -1);
            bh = zahl(lsd, "logicalScreenHeight", -1);
        }
        BufferedImage erstes = null;
        BufferedImage flaeche = null;
        for (int i = 0; i < n; i++) {
            BufferedImage teil;
            try {
                teil = r.read(i);
            } catch (IOException | RuntimeException x) {
                warnungen.add("Einzelbild " + (i + 1) + ": " + x.getMessage());
                break;
            }
            Node baum = r.getImageMetadata(i).getAsTree("javax_imageio_gif_image_1.0");
            Node bd = kind(baum, "ImageDescriptor");
            Node gce = kind(baum, "GraphicControlExtension");
            int x = zahl(bd, "imageLeftPosition", 0);
            int y = zahl(bd, "imageTopPosition", 0);
            int ms = zahl(gce, "delayTime", 0) * 10;
            String entsorgen = text(gce, "disposalMethod");
            if (erstes == null) {
                erstes = teil;
                if (bw <= 0 || bh <= 0) {
                    bw = teil.getWidth() + x;
                    bh = teil.getHeight() + y;
                }
                flaeche = new BufferedImage(bw, bh, BufferedImage.TYPE_INT_ARGB);
            }
            BufferedImage vorher = "restoreToPrevious".equals(entsorgen) ? kopie(flaeche) : null;
            Graphics2D g = flaeche.createGraphics();
            g.drawImage(anzeige(teil), x, y, null);
            g.dispose();
            bilder.add(Einzelbild.aus(kopie(flaeche), teil, x, y, ms));
            if ("restoreToBackgroundColor".equals(entsorgen)) {
                Graphics2D h = flaeche.createGraphics();
                h.setComposite(AlphaComposite.Clear);
                h.fillRect(x, y, teil.getWidth(), teil.getHeight());
                h.dispose();
            } else if (vorher != null) {
                flaeche = vorher;
            }
        }
        if (erstes == null) {
            throw new IOException("kein Einzelbild lesbar");
        }
        return erstes;
    }

    private static BufferedImage kopie(BufferedImage b) {
        BufferedImage k = new BufferedImage(b.getWidth(), b.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = k.createGraphics();
        g.setComposite(AlphaComposite.Src);
        g.drawImage(b, 0, 0, null);
        g.dispose();
        return k;
    }

    private static Node kind(Node n, String name) {
        if (n == null) {
            return null;
        }
        for (Node k = n.getFirstChild(); k != null; k = k.getNextSibling()) {
            if (name.equals(k.getNodeName())) {
                return k;
            }
        }
        return null;
    }

    private static String text(Node n, String attr) {
        if (n == null) {
            return null;
        }
        NamedNodeMap m = n.getAttributes();
        Node a = m == null ? null : m.getNamedItem(attr);
        return a == null ? null : a.getNodeValue();
    }

    private static int zahl(Node n, String attr, int sonst) {
        try {
            String t = text(n, attr);
            return t == null ? sonst : Integer.parseInt(t.trim());
        } catch (NumberFormatException x) {
            return sonst;
        }
    }

    /**
     * Die Anzeige als ARGB mit 8 Bit je Kanal. Graustufen und Farben werden je Kanal auf
     * 8 Bit gebracht (oberes Byte, ohne Farbraum-Umrechnung), Paletten über ihre Farben.
     */
    public static BufferedImage anzeige(BufferedImage o) {
        int w = o.getWidth();
        int h = o.getHeight();
        int[] px = new int[w * h];
        ColorModel cm = o.getColorModel();
        Raster r = o.getRaster();
        int typ = cm.getColorSpace().getType();
        boolean einfach = !(cm instanceof IndexColorModel) && (typ == ColorSpace.TYPE_RGB || typ == ColorSpace.TYPE_GRAY)
                && !cm.isAlphaPremultiplied();
        if (cm instanceof IndexColorModel icm) {
            int[] zeile = new int[w];
            for (int y = 0; y < h; y++) {
                r.getSamples(0, y, w, 1, 0, zeile);
                for (int x = 0; x < w; x++) {
                    px[y * w + x] = icm.getRGB(zeile[x]);
                }
            }
        } else if (einfach) {
            int nb = r.getNumBands();
            int farben = cm.getNumColorComponents();
            boolean alpha = cm.hasAlpha();
            int[] bits = new int[nb];
            for (int b = 0; b < nb; b++) {
                bits[b] = cm.getComponentSize(Math.min(b, cm.getNumComponents() - 1));
            }
            int[] s = new int[w * nb];
            for (int y = 0; y < h; y++) {
                r.getPixels(0, y, w, 1, s);
                for (int x = 0; x < w; x++) {
                    int o0 = x * nb;
                    int rr;
                    int gg;
                    int bb;
                    if (farben == 1) {
                        rr = acht(s[o0], bits[0]);
                        gg = rr;
                        bb = rr;
                    } else {
                        rr = acht(s[o0], bits[0]);
                        gg = acht(s[o0 + 1], bits[1]);
                        bb = acht(s[o0 + 2], bits[2]);
                    }
                    int aa = alpha ? acht(s[o0 + nb - 1], bits[nb - 1]) : 255;
                    px[y * w + x] = aa << 24 | rr << 16 | gg << 8 | bb;
                }
            }
        } else {
            o.getRGB(0, 0, w, h, px, 0, w);
        }
        BufferedImage a = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        a.setRGB(0, 0, w, h, px, 0, w);
        return a;
    }

    /** Ein Wert mit {@code bits} Bit auf 8 Bit: das obere Byte, kleine Tiefen gespreizt. */
    static int acht(int v, int bits) {
        if (bits == 8) {
            return v & 0xFF;
        }
        if (bits > 8) {
            return v >>> (bits - 8) & 0xFF;
        }
        int max = (1 << bits) - 1;
        return max == 0 ? 0 : (v * 255 + max / 2) / max;
    }

    /** Lesbares Farbmodell eines Originals. */
    public static String farbmodell(ColorModel cm) {
        if (cm instanceof IndexColorModel icm) {
            return "Palette, " + icm.getMapSize() + " Farben, " + icm.getPixelSize() + " Bit"
                    + (icm.hasAlpha() ? ", mit Transparenz" : "");
        }
        int typ = cm.getColorSpace().getType();
        String art = typ == ColorSpace.TYPE_GRAY ? "Graustufen" : typ == ColorSpace.TYPE_RGB ? "RGB"
                : typ == ColorSpace.TYPE_CMYK ? "CMYK" : "Farbraum " + typ;
        return art + (cm.hasAlpha() ? " mit Alpha" : "") + ", " + cm.getComponentSize(0) + " Bit je Kanal";
    }
}
