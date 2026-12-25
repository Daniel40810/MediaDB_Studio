package com.dan.mediadbstudio.betrachter.bild;

import com.dan.ordx.Ergebnis;
import com.dan.ordx.Optionen;
import com.dan.ordx.Ordx;
import com.dan.ordx.quelle.ByteQuelle;
import com.dan.ordx.quelle.Senke;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import javax.imageio.ImageIO;

/**
 * Dekodiert Bilder für die Vorschau: zuerst ImageIO (JPEG, PNG, GIF, BMP, TIFF),
 * sonst die ORDX-Engine (Entscheidung A2-7). Die Engine gibt die Pixel ihrer
 * verlustfreien Formate in der Tiefe VOLL als RGBA an eine Senke – dieselbe
 * Schnittstelle, die in der Datenbank die Pixel-Prüfsumme bildet. So liest das
 * Studio auch PNM, Sun-Raster und TGA mit den Lesern der Engine, ohne eigenen
 * Code und ohne neue Engine-Fassung.
 */
public final class Dekoder {

    /** Ein dekodiertes Bild und wer es dekodiert hat ({@code ImageIO} oder {@code ORDX}). */
    public record Dekodiert(BufferedImage bild, String dekoder) {
    }

    private Dekoder() {
    }

    /** @return das Bild oder {@code null}, wenn keiner es lesen kann */
    public static Dekodiert bild(byte[] daten, String name) {
        BufferedImage b = imageIo(daten);
        if (b != null) {
            return new Dekodiert(b, "ImageIO");
        }
        b = ordx(daten, name);
        return b == null ? null : new Dekodiert(b, "ORDX");
    }

    /** Nur ImageIO; {@code null}, wenn kein Leser passt oder das Lesen scheitert. */
    public static BufferedImage imageIo(byte[] daten) {
        try {
            ImageIO.setUseCache(false);
            return ImageIO.read(new ByteArrayInputStream(daten));
        } catch (IOException | RuntimeException x) {
            return null;
        }
    }

    /** Nur die ORDX-Engine (verlustfreie Formate); {@code null}, wenn sie keine Pixel liefert. */
    public static BufferedImage ordx(byte[] daten, String name) {
        PixelSenke s = new PixelSenke();
        Ergebnis e = Ordx.analysieren(new ByteQuelle(daten), name,
                Optionen.standard().tiefe(Optionen.Tiefe.VOLL), s, null);
        Object w = e.wert("breite");
        Object h = e.wert("hoehe");
        if (!(w instanceof Number) || !(h instanceof Number) || e.wert("pixel_bytes") == null) {
            return null;
        }
        int bw = ((Number) w).intValue();
        int bh = ((Number) h).intValue();
        byte[] rgba = s.daten();
        if ((long) bw * bh * 4 != rgba.length) {
            return null;
        }
        int[] px = new int[bw * bh];
        for (int i = 0, j = 0; i < px.length; i++, j += 4) {
            px[i] = (rgba[j + 3] & 0xFF) << 24 | (rgba[j] & 0xFF) << 16 | (rgba[j + 1] & 0xFF) << 8 | rgba[j + 2] & 0xFF;
        }
        BufferedImage b = new BufferedImage(bw, bh, BufferedImage.TYPE_INT_ARGB);
        b.setRGB(0, 0, bw, bh, px, 0, bw);
        return b;
    }

    /** Nimmt die RGBA-Zeilen des ersten Einzelbilds auf. */
    static final class PixelSenke extends Senke {
        private final ByteArrayOutputStream puffer = new ByteArrayOutputStream();
        private MessageDigest md = neu();

        private static MessageDigest neu() {
            try {
                return MessageDigest.getInstance("SHA-256");
            } catch (NoSuchAlgorithmException x) {
                throw new IllegalStateException(x);
            }
        }

        @Override
        public void schreiben(byte[] b, int off, int len) {
            puffer.write(b, off, len);
            md.update(b, off, len);
        }

        @Override
        public void verwerfen() {
            puffer.reset();
            md = neu();
        }

        @Override
        public String sha256() {
            StringBuilder s = new StringBuilder(64);
            for (byte x : md.digest()) {
                s.append(Character.forDigit(x >> 4 & 0xF, 16)).append(Character.forDigit(x & 0xF, 16));
            }
            return s.toString();
        }

        byte[] daten() {
            return puffer.toByteArray();
        }
    }
}
