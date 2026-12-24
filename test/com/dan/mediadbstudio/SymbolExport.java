package com.dan.mediadbstudio;

import com.dan.mediadbstudio.app.Programmsymbol;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import javax.imageio.ImageIO;

/**
 * Schreibt das Programmsymbol aus {@link Programmsymbol} als
 * {@code packaging/MediaDB_Studio.ico} (16 bis 256 Pixel, PNG im ICO) und daneben eine
 * Vorschau {@code packaging/MediaDB_Studio_256.png}. Das Ant-Ziel {@code exe} gibt die
 * .ico an jpackage. Nur nötig, wenn sich das Symbol ändert: diese Klasse laufen
 * lassen (Umschalt+F6), dann {@code exe} neu bauen.
 */
public final class SymbolExport {

    static final int[] GROESSEN = {16, 24, 32, 48, 64, 128, 256};

    private SymbolExport() {
    }

    /** Schreibt eine ICO-Datei mit PNG-Bildern; Windows liest dieses Format seit Vista. */
    static void ico(File datei, int[] groessen) throws IOException {
        byte[][] png = new byte[groessen.length][];
        for (int i = 0; i < groessen.length; i++) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            ImageIO.write(Programmsymbol.malen(groessen[i]), "png", b);
            png[i] = b.toByteArray();
        }
        File ordner = datei.getAbsoluteFile().getParentFile();
        if (ordner != null && !ordner.isDirectory() && !ordner.mkdirs()) {
            throw new IOException("Ordner lässt sich nicht anlegen: " + ordner);
        }
        try (OutputStream os = new FileOutputStream(datei); DataOutputStream aus = new DataOutputStream(os)) {
            le16(aus, 0);
            le16(aus, 1);
            le16(aus, groessen.length);
            int versatz = 6 + 16 * groessen.length;
            for (int i = 0; i < groessen.length; i++) {
                aus.writeByte(groessen[i] >= 256 ? 0 : groessen[i]);
                aus.writeByte(groessen[i] >= 256 ? 0 : groessen[i]);
                aus.writeByte(0);
                aus.writeByte(0);
                le16(aus, 1);
                le16(aus, 32);
                le32(aus, png[i].length);
                le32(aus, versatz);
                versatz += png[i].length;
            }
            for (byte[] p : png) {
                aus.write(p);
            }
        }
    }

    private static void le16(DataOutputStream aus, int v) throws IOException {
        aus.writeByte(v & 0xFF);
        aus.writeByte(v >> 8 & 0xFF);
    }

    private static void le32(DataOutputStream aus, int v) throws IOException {
        le16(aus, v & 0xFFFF);
        le16(aus, v >> 16 & 0xFFFF);
    }

    public static void main(String[] args) throws IOException {
        File ico = new File(args.length > 0 ? args[0] : "packaging/MediaDB_Studio.ico");
        ico(ico, GROESSEN);
        File png = new File(ico.getAbsoluteFile().getParentFile(), "MediaDB_Studio_256.png");
        ImageIO.write(Programmsymbol.malen(256), "png", png);
        Pruefer.AUS.println("Programmsymbol geschrieben: " + ico.getAbsolutePath() + " (" + ico.length() + " Byte)");
        Pruefer.AUS.println("Vorschau: " + png.getAbsolutePath());
    }
}
