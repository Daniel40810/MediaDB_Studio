package com.dan.mediadbstudio.app;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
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
 * Das Programmsymbol (Entscheidung 7 zu Stufe B): ein Datenbank-Zylinder als
 * rot-weiße Tonne in der See, davor das Wiedergabe-Dreieck – Medien in der Datenbank.
 * Abendhimmel und Goldkante wie beim Leuchtturm von ORD_Studio. Dieselbe
 * Machart wie das Symbol von ORD_Studio: in Java2D gemalt, damit Fenstersymbol,
 * Über-Dialog und {@code packaging/MediaDB_Studio.ico} für die .exe aus einer
 * Quelle kommen ({@code SymbolExport} im Testordner schreibt die .ico).
 */
public final class Programmsymbol {

    private static final Color NACHT_OBEN = new Color(0x22344B);
    private static final Color NACHT_UNTEN = new Color(0x0E1723);
    private static final Color DAEMMERUNG = new Color(0x3A2C5E);
    private static final Color ABENDROT = new Color(0xB4475C);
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

        // Kachel: Nachthimmel, zum Horizont hin weinrot
        float bogen = d * 0.40f;
        Shape kachel = new RoundRectangle2D.Float(0, 0, d, d, bogen, bogen);
        g.setPaint(new LinearGradientPaint(0, 0, 0, d * 0.84f, new float[] {0f, 0.55f, 1f},
                new Color[] {NACHT_OBEN, DAEMMERUNG, ABENDROT}));
        g.fill(kachel);
        Shape altClip = g.getClip();
        g.clip(kachel);
        if (!klein) {
            // ein paar Sterne
            g.setColor(new Color(255, 244, 214, 190));
            float[][] sterne = {{0.17f, 0.16f, 0.012f}, {0.30f, 0.09f, 0.008f}, {0.80f, 0.14f, 0.012f},
                {0.88f, 0.30f, 0.008f}, {0.12f, 0.36f, 0.008f}};
            for (float[] st : sterne) {
                g.fill(new Ellipse2D.Float(d * st[0], d * st[1], d * st[2] * 2, d * st[2] * 2));
            }
        }

        // Zylinder als Tonne: drei Scheiben, rot-weiß gebändert, von unten nach oben gemalt
        float cx = d * 0.50f;
        float breite = d * (klein ? 0.62f : 0.56f);
        float hoehe = breite * 0.34f;                 // Höhe einer Ellipse
        float oben = d * (klein ? 0.19f : 0.20f);     // Oberkante der obersten Ellipse
        float schicht = d * (klein ? 0.19f : 0.165f); // Abstand der Scheiben
        float x0 = cx - breite / 2f;
        float strich = Math.max(1f, d * (klein ? 0.05f : 0.022f));
        Color[] hell = {ROT, WEISS, ROT};
        Color[] dunkel = {ROT_SCHATTEN, WEISS_SCHATTEN, ROT_SCHATTEN};
        for (int i = 2; i >= 0; i--) {
            float y = oben + i * schicht;
            Path2D mantel = new Path2D.Float();
            mantel.moveTo(x0, y + hoehe / 2f);
            mantel.lineTo(x0, y + hoehe / 2f + schicht);
            mantel.curveTo(x0, y + hoehe * 1.16f + schicht, x0 + breite, y + hoehe * 1.16f + schicht, x0 + breite,
                    y + hoehe / 2f + schicht);
            mantel.lineTo(x0 + breite, y + hoehe / 2f);
            mantel.closePath();
            g.setPaint(new LinearGradientPaint(x0, 0, x0 + breite, 0, new float[] {0f, 0.38f, 1f},
                    new Color[] {dunkel[i], hell[i], dunkel[i]}));
            g.fill(mantel);
            Shape deckel = new Ellipse2D.Float(x0, y, breite, hoehe);
            if (i == 0) {
                g.setPaint(new GradientPaint(x0, y, WEISS, x0 + breite, y + hoehe, GOLD_HELL));
                g.fill(deckel);
            }
            g.setStroke(new BasicStroke(strich, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setPaint(new GradientPaint(x0, y, GOLD_HELL, x0 + breite, y + hoehe, GOLD_DUNKEL));
            if (i == 0) {
                g.draw(deckel);
            } else {
                // nur der vordere Bogen: die Naht zwischen zwei Scheiben
                g.draw(new java.awt.geom.Arc2D.Float(x0, y, breite, hoehe, 180, 180, java.awt.geom.Arc2D.OPEN));
            }
        }

        // See mit Wellenkämmen: die Tonne steht im Wasser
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
        if (!klein) {
            g.setColor(new Color(255, 255, 255, 80));
            g.setStroke(new BasicStroke(d * 0.012f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            Path2D kamm = new Path2D.Float();
            float ky = wy + d * 0.07f;
            kamm.moveTo(d * 0.08f, ky);
            kamm.curveTo(d * 0.16f, ky - d * 0.03f, d * 0.24f, ky - d * 0.03f, d * 0.32f, ky);
            kamm.moveTo(d * 0.62f, ky + d * 0.02f);
            kamm.curveTo(d * 0.70f, ky - d * 0.01f, d * 0.78f, ky - d * 0.01f, d * 0.86f, ky + d * 0.02f);
            g.draw(kamm);
        }

        // Wiedergabe-Dreieck in Gold mit dunklem Rand und Schatten
        float th = d * (klein ? 0.36f : 0.32f);
        float tb = th * 0.90f;
        float tx = cx - tb * 0.38f;
        float ty = d * (klein ? 0.37f : 0.40f);
        g.setPaint(new Color(0, 0, 0, 90));
        g.fill(dreieck(tx + d * 0.022f, ty + d * 0.028f, tb, th));
        Path2D spiel = dreieck(tx, ty, tb, th);
        g.setPaint(new GradientPaint(tx, ty, GOLD_HELL, tx + tb, ty + th, GOLD_DUNKEL));
        g.fill(spiel);
        g.setStroke(new BasicStroke(Math.max(1f, d * (klein ? 0.045f : 0.022f)), BasicStroke.CAP_ROUND,
                BasicStroke.JOIN_ROUND));
        g.setPaint(NACHT_UNTEN);
        g.draw(spiel);

        g.setClip(altClip);

        // Goldkante wie bei ORD_Studio
        float rand = klein ? Math.max(1f, d * 0.055f) : d * 0.045f;
        float band = klein ? Math.max(1f, d * 0.06f) : d * 0.024f;
        float innen = bogen - 2 * rand * 0.9f;
        g.setPaint(new GradientPaint(0, 0, GOLD_HELL, d, d, GOLD_DUNKEL));
        g.setStroke(new BasicStroke(band));
        g.draw(new RoundRectangle2D.Float(rand, rand, d - 2 * rand, d - 2 * rand, innen, innen));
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
