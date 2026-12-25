package com.dan.mediadbstudio.betrachter.wiedergabe;

import java.awt.Color;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;

/**
 * Probemedien für {@code D2SmokeTest} und {@code D2Check}, hier erzeugt – ohne Dateien im Projekt und ohne fremde
 * Werkzeuge: ein Ton als WAV (PCM) und ein Film als AVI mit Einzelbildern im JPEG-Format (Motion JPEG), jedes Bild
 * ein Schlüsselbild. Beides spielt VLC ohne Weiteres ab.
 */
public final class D2Medien {

    private D2Medien() {
    }

    /** Ein Sinuston: PCM, 16 Bit, mono, 44,1 kHz. */
    public static byte[] wav(int ms, int hertz) {
        int rate = 44_100;
        int n = (int) ((long) rate * ms / 1000);
        ByteBuffer b = ByteBuffer.allocate(44 + n * 2).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(36 + n * 2);
        b.put("WAVEfmt ".getBytes(StandardCharsets.US_ASCII)).putInt(16).putShort((short) 1).putShort((short) 1);
        b.putInt(rate).putInt(rate * 2).putShort((short) 2).putShort((short) 16);
        b.put("data".getBytes(StandardCharsets.US_ASCII)).putInt(n * 2);
        for (int i = 0; i < n; i++) {
            // leise, mit weichem Anfang und Ende
            double huelle = Math.min(1, Math.min(i, n - i) / (rate * 0.05));
            b.putShort((short) Math.round(Math.sin(2 * Math.PI * hertz * i / rate) * 6000 * huelle));
        }
        return b.array();
    }

    /** Das Bild Nummer {@code i} des Probefilms: ein Balken, der wandert, und die Nummer – so ist jede Stelle zu erkennen. */
    public static BufferedImage bild(int breite, int hoehe, int i, int bilder, String aufschrift) {
        BufferedImage b = new BufferedImage(breite, hoehe, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = b.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setPaint(new GradientPaint(0, 0, new Color(8, 28, 52), 0, hoehe, new Color(16, 58, 84)));
        g.fillRect(0, 0, breite, hoehe);
        double anteil = bilder <= 1 ? 0 : (double) i / (bilder - 1);
        g.setColor(new Color(221, 180, 92));
        g.fillRect(0, hoehe - hoehe / 12, (int) Math.round(breite * anteil), hoehe / 12);
        // rechts oben ein Feld, dessen Rot mit der Nummer wächst: daran liest die Prüfung die Stelle ab
        g.setColor(new Color(Math.min(255, 40 + (int) Math.round(200 * anteil)), 20, 20));
        g.fillRect(breite - breite / 8, 0, breite / 8, hoehe / 6);
        g.setColor(new Color(240, 246, 250));
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, hoehe / 6));
        String t = "Bild " + (i + 1);
        g.drawString(t, (breite - g.getFontMetrics().stringWidth(t)) / 2, hoehe / 2);
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, hoehe / 14));
        g.drawString(aufschrift, (breite - g.getFontMetrics().stringWidth(aufschrift)) / 2, hoehe / 2 + hoehe / 7);
        g.dispose();
        return b;
    }

    /**
     * Ein Film ohne Ton: AVI mit JPEG-Einzelbildern und Index.
     *
     * @param bilder     Anzahl der Bilder
     * @param jeSekunde  Bilder je Sekunde
     */
    public static byte[] avi(int breite, int hoehe, int bilder, int jeSekunde, String aufschrift) {
        List<byte[]> jpeg = new ArrayList<>();
        int groesstes = 0;
        long summe = 0;
        for (int i = 0; i < bilder; i++) {
            byte[] j = jpeg(bild(breite, hoehe, i, bilder, aufschrift));
            jpeg.add(j);
            groesstes = Math.max(groesstes, j.length);
            summe += j.length + (j.length & 1) + 8;
        }
        int movi = (int) (4 + summe);
        int hdrl = 4 + (8 + 56) + (8 + 4 + (8 + 56) + (8 + 40));
        int idx = bilder * 16;
        int riff = 4 + (8 + hdrl) + (8 + movi) + (8 + idx);
        ByteBuffer b = ByteBuffer.allocate(8 + riff).order(ByteOrder.LITTLE_ENDIAN);
        vier(b, "RIFF").putInt(riff);
        vier(b, "AVI ");
        vier(b, "LIST").putInt(hdrl);
        vier(b, "hdrl");
        vier(b, "avih").putInt(56);
        b.putInt(1_000_000 / jeSekunde).putInt(groesstes * jeSekunde).putInt(0).putInt(0x10).putInt(bilder).putInt(0)
                .putInt(1).putInt(groesstes).putInt(breite).putInt(hoehe).putInt(0).putInt(0).putInt(0).putInt(0);
        vier(b, "LIST").putInt(4 + (8 + 56) + (8 + 40));
        vier(b, "strl");
        vier(b, "strh").putInt(56);
        vier(b, "vids");
        vier(b, "MJPG").putInt(0).putShort((short) 0).putShort((short) 0).putInt(0).putInt(1).putInt(jeSekunde)
                .putInt(0).putInt(bilder).putInt(groesstes).putInt(-1).putInt(0).putShort((short) 0).putShort((short) 0)
                .putShort((short) breite).putShort((short) hoehe);
        vier(b, "strf").putInt(40);
        b.putInt(40).putInt(breite).putInt(hoehe).putShort((short) 1).putShort((short) 24);
        vier(b, "MJPG").putInt(breite * hoehe * 3).putInt(0).putInt(0).putInt(0).putInt(0);
        vier(b, "LIST").putInt(movi);
        int moviAb = b.position();
        vier(b, "movi");
        int[] ab = new int[bilder];
        for (int i = 0; i < bilder; i++) {
            byte[] j = jpeg.get(i);
            ab[i] = b.position() - moviAb;
            vier(b, "00dc").putInt(j.length);
            b.put(j);
            if ((j.length & 1) == 1) {
                b.put((byte) 0);
            }
        }
        vier(b, "idx1").putInt(idx);
        for (int i = 0; i < bilder; i++) {
            vier(b, "00dc").putInt(0x10).putInt(ab[i]).putInt(jpeg.get(i).length);
        }
        return b.array();
    }

    private static ByteBuffer vier(ByteBuffer b, String s) {
        return b.put(s.getBytes(StandardCharsets.US_ASCII));
    }

    private static byte[] jpeg(BufferedImage bild) {
        try {
            ByteArrayOutputStream aus = new ByteArrayOutputStream(32_000);
            ImageWriter w = ImageIO.getImageWritersByFormatName("jpeg").next();
            ImageWriteParam p = w.getDefaultWriteParam();
            p.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            p.setCompressionQuality(0.8f);
            try (MemoryCacheImageOutputStream s = new MemoryCacheImageOutputStream(aus)) {
                w.setOutput(s);
                w.write(null, new IIOImage(bild, null, null), p);
            } finally {
                w.dispose();
            }
            return aus.toByteArray();
        } catch (IOException x) {
            throw new UncheckedIOException(x);
        }
    }
}
