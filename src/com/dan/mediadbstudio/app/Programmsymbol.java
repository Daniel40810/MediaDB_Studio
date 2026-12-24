package com.dan.mediadbstudio.app;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.geom.Ellipse2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Area;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

/**
 * Das Programmsymbol (Entscheidung 7 zu Stufe B): ein Datenbank-Zylinder, der aus
 * der See ragt, davor das Wiedergabe-Dreieck – Medien in der Datenbank. Dieselbe
 * Machart wie das Symbol von ORD_Studio: in Java2D gemalt, damit Fenstersymbol,
 * Über-Dialog und {@code packaging/MediaDB_Studio.ico} für die .exe aus einer
 * Quelle kommen ({@code SymbolExport} im Testordner schreibt die .ico).
 */
public final class Programmsymbol {

    private static final Color NACHT_OBEN = new Color(0x22344B);
    private static final Color NACHT_UNTEN = new Color(0x0E1723);
    private static final Color GOLD_HELL = new Color(0xF1D58A);
    private static final Color GOLD_DUNKEL = new Color(0xA8772A);
    private static final Color GOLD = new Color(0xDDB45C);
    private static final Color ROT = new Color(0xC23B3F);
    private static final Color ROT_SCHATTEN = new Color(0x962A30);
    private static final Color WEISS = new Color(0xF2EEE6);
    private static final Color WEISS_SCHATTEN = new Color(0xC9C4BA);
    private static final Color SEE = new Color(0x1F8E95);
    private static final Color SEE_HELL = new Color(0x56C9C4);

    /** Die Größen für Fenster und Taskleiste. */
    public static final int[] GROESSEN = {16, 20, 24, 32, 40, 48, 64, 128, 256};

    private Programmsymbol() {
    }

    public static List<BufferedImage> bilder() {
        List<BufferedImage> aus = new ArrayList<>();
        for (int s : GROESSEN) {
            aus.add(malen(s));
        }
        return aus;
    }

    public static BufferedImage malen(int groesse) {
        BufferedImage img = new BufferedImage(groesse, groesse, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            malen(g, groesse);
        } finally {
            g.dispose();
        }
        return img;
    }

    /** Malt das Symbol in ein Quadrat der Kantenlänge {@code groesse} ab (0,0). */
    public static void malen(Graphics2D g, int groesse) {
        float d = groesse;
        boolean klein = groesse <= 32;

        // Kachel
        float bogen = d * 0.40f;
        Shape kachel = new RoundRectangle2D.Float(0, 0, d, d, bogen, bogen);
        g.setPaint(new GradientPaint(0, 0, NACHT_OBEN, 0, d, NACHT_UNTEN));
        g.fill(kachel);
        Shape altClip = g.getClip();
        g.clip(kachel);

        // Zylinder: drei Scheiben, von unten nach oben
        float cx = d * 0.50f;
        float breite = d * (klein ? 0.62f : 0.58f);
        float hoehe = breite * 0.34f;                 // Höhe einer Ellipse
        float oben = d * (klein ? 0.20f : 0.19f);     // Oberkante der obersten Ellipse
        float schicht = d * (klein ? 0.19f : 0.17f);  // Abstand der Scheiben
        float x0 = cx - breite / 2f;
        float strich = Math.max(1f, d * 0.035f);
        for (int i = 2; i >= 0; i--) {
            float y = oben + i * schicht;
            Path2D mantel = new Path2D.Float();
            mantel.moveTo(x0, y + hoehe / 2f);
            mantel.lineTo(x0, y + hoehe / 2f + schicht);
            mantel.curveTo(x0, y + hoehe * 1.16f + schicht, x0 + breite, y + hoehe * 1.16f + schicht, x0 + breite,
                    y + hoehe / 2f + schicht);
            mantel.lineTo(x0 + breite, y + hoehe / 2f);
            mantel.closePath();
            g.setPaint(new GradientPaint(x0, 0, WEISS_SCHATTEN, x0 + breite * 0.45f, 0, WEISS, true));
            g.fill(mantel);
            Shape deckel = new Ellipse2D.Float(x0, y, breite, hoehe);
            g.setPaint(i == 0 ? WEISS : WEISS_SCHATTEN);
            g.fill(deckel);
            g.setStroke(new BasicStroke(strich, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setPaint(i == 0 ? GOLD : NACHT_UNTEN);
            g.draw(deckel);
        }

        // See: der Zylinder steht im Wasser
        float wy = d * 0.80f;
        Path2D welle = new Path2D.Float();
        welle.moveTo(0, wy);
        int buckel = klein ? 3 : 5;
        float bw = d / buckel;
        for (int i = 0; i < buckel; i++) {
            float wx = i * bw;
            welle.curveTo(wx + bw * 0.25f, wy - d * 0.045f, wx + bw * 0.75f, wy - d * 0.045f, wx + bw, wy);
        }
        welle.lineTo(d, d);
        welle.lineTo(0, d);
        welle.closePath();
        g.setPaint(new GradientPaint(0, wy - d * 0.05f, SEE_HELL, 0, d, SEE));
        g.fill(welle);

        // Wiedergabe-Dreieck in Gold, mit rotem Schatten
        float tx = d * (klein ? 0.40f : 0.41f);
        float ty = d * 0.36f;
        float th = d * (klein ? 0.36f : 0.33f);
        float tb = th * 0.88f;
        Path2D schatten = dreieck(tx + d * 0.025f, ty + d * 0.03f, tb, th);
        g.setPaint(ROT_SCHATTEN);
        g.fill(schatten);
        Path2D spiel = dreieck(tx, ty, tb, th);
        g.setPaint(new GradientPaint(tx, ty, GOLD_HELL, tx + tb, ty + th, GOLD_DUNKEL));
        g.fill(spiel);
        if (!klein) {
            g.setStroke(new BasicStroke(Math.max(1f, d * 0.02f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setPaint(ROT);
            g.draw(spiel);
        }

        g.setClip(altClip);
        if (!klein) {
            g.setStroke(new BasicStroke(Math.max(1f, d * 0.012f)));
            g.setPaint(new Color(GOLD.getRed(), GOLD.getGreen(), GOLD.getBlue(), 110));
            float r = d * 0.006f;
            g.draw(new RoundRectangle2D.Float(r, r, d - 2 * r, d - 2 * r, bogen, bogen));
        }
    }

    private static Path2D dreieck(float x, float y, float b, float h) {
        Path2D p = new Path2D.Float();
        p.moveTo(x, y);
        p.lineTo(x + b, y + h / 2f);
        p.lineTo(x, y + h);
        p.closePath();
        return p;
    }
}
