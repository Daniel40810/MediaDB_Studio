package com.dan.mediadbstudio.oberflaeche;

import com.dan.ficons.FIcon;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;

/**
 * Die Glyphen des Studios: in Java2D gemalt, ohne Bilddateien, in den Farben des
 * aktuellen Themas. Linien in der Primärfarbe, Akzente in Gold.
 */
public enum Glyphe implements FIcon {
    START, ARCHIV, BETRACHTER, TON, FILM, LADEN, LABOR, PRUEFSTAND,
    WERKSTATT, AEHNLICH, KARTE, SUCHE, MIGRATION, DASHBOARD,
    PROTOKOLL, VERBINDEN, TRENNEN, PROFILE, THEMA, EXPORT, UEBER, ABBRECHEN, AKTUALISIEREN, BAUM, DETAIL, TABELLEN;

    @Override
    public void paintGlyph(Graphics2D g0, int size) {
        Graphics2D g = (Graphics2D) g0.create();
        try {
            Look.glatt(g);
            float s = size;
            float w = Math.max(1.2f, s * 0.085f);
            Color linie = Look.primaer();
            Color gold = Look.gold();
            g.setStroke(new BasicStroke(w, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(linie);
            malen(g, s, linie, gold);
        } finally {
            g.dispose();
        }
    }

    private void malen(Graphics2D g, float s, Color linie, Color gold) {
        switch (this) {
            case TABELLEN: {
                g.draw(new java.awt.geom.RoundRectangle2D.Float(s * 0.12f, s * 0.18f, s * 0.76f, s * 0.64f, s * 0.12f, s * 0.12f));
                g.draw(new Line2D.Float(s * 0.40f, s * 0.36f, s * 0.40f, s * 0.82f));
                g.draw(new Line2D.Float(s * 0.12f, s * 0.59f, s * 0.88f, s * 0.59f));
                g.setColor(gold);
                g.draw(new Line2D.Float(s * 0.12f, s * 0.36f, s * 0.88f, s * 0.36f));
                g.setColor(linie);
                break;
            }
            case START: {
                Path2D turm = new Path2D.Float();
                turm.moveTo(s * 0.36, s * 0.90);
                turm.lineTo(s * 0.42, s * 0.36);
                turm.lineTo(s * 0.58, s * 0.36);
                turm.lineTo(s * 0.64, s * 0.90);
                turm.closePath();
                g.draw(turm);
                g.draw(new Line2D.Float(s * 0.39f, s * 0.62f, s * 0.61f, s * 0.62f));
                g.setColor(gold);
                g.fill(new Rectangle2D.Float(s * 0.43f, s * 0.20f, s * 0.14f, s * 0.13f));
                g.draw(new Line2D.Float(s * 0.62f, s * 0.24f, s * 0.92f, s * 0.12f));
                g.draw(new Line2D.Float(s * 0.62f, s * 0.29f, s * 0.92f, s * 0.38f));
                g.setColor(linie);
                g.draw(new Line2D.Float(s * 0.10f, s * 0.92f, s * 0.90f, s * 0.92f));
                break;
            }
            case ARCHIV: {
                g.draw(new RoundRectangle2D.Float(s * 0.14f, s * 0.16f, s * 0.72f, s * 0.30f, s * 0.08f, s * 0.08f));
                g.draw(new RoundRectangle2D.Float(s * 0.14f, s * 0.54f, s * 0.72f, s * 0.30f, s * 0.08f, s * 0.08f));
                g.setColor(gold);
                g.draw(new Line2D.Float(s * 0.42f, s * 0.31f, s * 0.58f, s * 0.31f));
                g.draw(new Line2D.Float(s * 0.42f, s * 0.69f, s * 0.58f, s * 0.69f));
                break;
            }
            case BETRACHTER: {
                g.draw(new RoundRectangle2D.Float(s * 0.12f, s * 0.20f, s * 0.76f, s * 0.60f, s * 0.08f, s * 0.08f));
                Path2D berg = new Path2D.Float();
                berg.moveTo(s * 0.18, s * 0.74);
                berg.lineTo(s * 0.40, s * 0.48);
                berg.lineTo(s * 0.56, s * 0.64);
                berg.lineTo(s * 0.66, s * 0.54);
                berg.lineTo(s * 0.82, s * 0.74);
                g.draw(berg);
                g.setColor(gold);
                g.fill(new Ellipse2D.Float(s * 0.60f, s * 0.29f, s * 0.12f, s * 0.12f));
                break;
            }
            case TON: {
                float[] h = {0.20f, 0.46f, 0.70f, 0.34f, 0.56f, 0.24f};
                for (int i = 0; i < h.length; i++) {
                    float x = s * (0.18f + i * 0.128f);
                    g.setColor(i % 2 == 0 ? linie : gold);
                    g.draw(new Line2D.Float(x, s * (0.5f - h[i] / 2), x, s * (0.5f + h[i] / 2)));
                }
                break;
            }
            case FILM: {
                g.draw(new RoundRectangle2D.Float(s * 0.14f, s * 0.12f, s * 0.72f, s * 0.76f, s * 0.06f, s * 0.06f));
                g.draw(new Line2D.Float(s * 0.30f, s * 0.12f, s * 0.30f, s * 0.88f));
                g.draw(new Line2D.Float(s * 0.70f, s * 0.12f, s * 0.70f, s * 0.88f));
                g.setColor(gold);
                for (int i = 0; i < 4; i++) {
                    float y = s * (0.20f + i * 0.18f);
                    g.fill(new Rectangle2D.Float(s * 0.18f, y, s * 0.08f, s * 0.07f));
                    g.fill(new Rectangle2D.Float(s * 0.74f, y, s * 0.08f, s * 0.07f));
                }
                g.draw(new Line2D.Float(s * 0.30f, s * 0.50f, s * 0.70f, s * 0.50f));
                break;
            }
            case LADEN: {
                Path2D schale = new Path2D.Float();
                schale.moveTo(s * 0.14, s * 0.58);
                schale.lineTo(s * 0.14, s * 0.84);
                schale.lineTo(s * 0.86, s * 0.84);
                schale.lineTo(s * 0.86, s * 0.58);
                g.draw(schale);
                g.setColor(gold);
                g.draw(new Line2D.Float(s * 0.50f, s * 0.14f, s * 0.50f, s * 0.64f));
                Path2D spitze = new Path2D.Float();
                spitze.moveTo(s * 0.32, s * 0.47);
                spitze.lineTo(s * 0.50, s * 0.66);
                spitze.lineTo(s * 0.68, s * 0.47);
                g.draw(spitze);
                break;
            }
            case LABOR: {
                Path2D glas = new Path2D.Float();
                glas.moveTo(s * 0.38, s * 0.12);
                glas.lineTo(s * 0.38, s * 0.72);
                glas.quadTo(s * 0.38, s * 0.90, s * 0.50, s * 0.90);
                glas.quadTo(s * 0.62, s * 0.90, s * 0.62, s * 0.72);
                glas.lineTo(s * 0.62, s * 0.12);
                g.draw(glas);
                g.draw(new Line2D.Float(s * 0.32f, s * 0.12f, s * 0.68f, s * 0.12f));
                g.setColor(Look.alpha(gold, 200));
                Path2D fluessig = new Path2D.Float();
                fluessig.moveTo(s * 0.42, s * 0.52);
                fluessig.lineTo(s * 0.42, s * 0.72);
                fluessig.quadTo(s * 0.42, s * 0.85, s * 0.50, s * 0.85);
                fluessig.quadTo(s * 0.58, s * 0.85, s * 0.58, s * 0.72);
                fluessig.lineTo(s * 0.58, s * 0.52);
                fluessig.closePath();
                g.fill(fluessig);
                break;
            }
            case PRUEFSTAND: {
                g.draw(new RoundRectangle2D.Float(s * 0.20f, s * 0.16f, s * 0.60f, s * 0.72f, s * 0.08f, s * 0.08f));
                g.draw(new Line2D.Float(s * 0.38f, s * 0.16f, s * 0.62f, s * 0.16f));
                g.setColor(gold);
                Path2D haken = new Path2D.Float();
                haken.moveTo(s * 0.32, s * 0.52);
                haken.lineTo(s * 0.45, s * 0.66);
                haken.lineTo(s * 0.68, s * 0.38);
                g.draw(haken);
                break;
            }
            case WERKSTATT: {
                g.draw(new Line2D.Float(s * 0.22f, s * 0.80f, s * 0.58f, s * 0.44f));
                g.draw(new Arc2D.Float(s * 0.50f, s * 0.14f, s * 0.36f, s * 0.36f, 120, 270, Arc2D.OPEN));
                g.setColor(gold);
                g.fill(new Ellipse2D.Float(s * 0.17f, s * 0.75f, s * 0.11f, s * 0.11f));
                break;
            }
            case AEHNLICH: {
                g.draw(new RoundRectangle2D.Float(s * 0.12f, s * 0.14f, s * 0.48f, s * 0.48f, s * 0.08f, s * 0.08f));
                g.setColor(gold);
                g.draw(new RoundRectangle2D.Float(s * 0.40f, s * 0.38f, s * 0.48f, s * 0.48f, s * 0.08f, s * 0.08f));
                break;
            }
            case KARTE: {
                Path2D nadel = new Path2D.Float();
                nadel.moveTo(s * 0.50, s * 0.90);
                nadel.curveTo(s * 0.22, s * 0.56, s * 0.22, s * 0.40, s * 0.22, s * 0.38);
                nadel.curveTo(s * 0.22, s * 0.20, s * 0.36, s * 0.10, s * 0.50, s * 0.10);
                nadel.curveTo(s * 0.64, s * 0.10, s * 0.78, s * 0.20, s * 0.78, s * 0.38);
                nadel.curveTo(s * 0.78, s * 0.40, s * 0.78, s * 0.56, s * 0.50, s * 0.90);
                g.draw(nadel);
                g.setColor(gold);
                g.fill(new Ellipse2D.Float(s * 0.41f, s * 0.29f, s * 0.18f, s * 0.18f));
                break;
            }
            case SUCHE: {
                // Lupe über Zeilen
                g.draw(new Line2D.Float(s * 0.12f, s * 0.20f, s * 0.44f, s * 0.20f));
                g.draw(new Line2D.Float(s * 0.12f, s * 0.42f, s * 0.28f, s * 0.42f));
                g.draw(new Line2D.Float(s * 0.12f, s * 0.64f, s * 0.30f, s * 0.64f));
                g.setColor(gold);
                g.draw(new Ellipse2D.Float(s * 0.38f, s * 0.30f, s * 0.36f, s * 0.36f));
                g.draw(new Line2D.Float(s * 0.69f, s * 0.61f, s * 0.90f, s * 0.86f));
                break;
            }
            case MIGRATION: {
                zylinder(g, s * 0.10f, s * 0.24f, s * 0.30f, s * 0.52f);
                g.setColor(gold);
                zylinder(g, s * 0.60f, s * 0.24f, s * 0.30f, s * 0.52f);
                g.setColor(linie);
                g.draw(new Line2D.Float(s * 0.42f, s * 0.50f, s * 0.58f, s * 0.50f));
                Path2D spitze = new Path2D.Float();
                spitze.moveTo(s * 0.52, s * 0.42);
                spitze.lineTo(s * 0.58, s * 0.50);
                spitze.lineTo(s * 0.52, s * 0.58);
                g.draw(spitze);
                break;
            }
            case DASHBOARD: {
                g.draw(new Arc2D.Float(s * 0.12f, s * 0.18f, s * 0.76f, s * 0.76f, 0, 180, Arc2D.OPEN));
                g.draw(new Line2D.Float(s * 0.12f, s * 0.56f, s * 0.88f, s * 0.56f));
                g.setColor(gold);
                g.draw(new Line2D.Float(s * 0.50f, s * 0.56f, s * 0.70f, s * 0.32f));
                g.fill(new Ellipse2D.Float(s * 0.45f, s * 0.51f, s * 0.10f, s * 0.10f));
                break;
            }
            case PROTOKOLL: {
                for (int i = 0; i < 4; i++) {
                    float y = s * (0.22f + i * 0.18f);
                    g.setColor(gold);
                    g.fill(new Ellipse2D.Float(s * 0.14f, y - s * 0.04f, s * 0.08f, s * 0.08f));
                    g.setColor(linie);
                    g.draw(new Line2D.Float(s * 0.32f, y, s * (i % 2 == 0 ? 0.86f : 0.72f), y));
                }
                break;
            }
            case VERBINDEN:
            case TRENNEN: {
                boolean getrennt = this == TRENNEN;
                float spalt = getrennt ? s * 0.08f : 0f;
                g.draw(new RoundRectangle2D.Float(s * 0.14f - spalt, s * 0.34f, s * 0.30f, s * 0.32f, s * 0.08f, s * 0.08f));
                g.draw(new Line2D.Float(s * 0.44f - spalt, s * 0.42f, s * 0.54f - spalt, s * 0.42f));
                g.draw(new Line2D.Float(s * 0.44f - spalt, s * 0.58f, s * 0.54f - spalt, s * 0.58f));
                g.draw(new Line2D.Float(s * 0.06f - spalt, s * 0.50f, s * 0.14f - spalt, s * 0.50f));
                g.setColor(getrennt ? Look.fehler() : gold);
                g.draw(new RoundRectangle2D.Float(s * 0.56f + spalt, s * 0.30f, s * 0.30f, s * 0.40f, s * 0.08f, s * 0.08f));
                g.draw(new Line2D.Float(s * 0.86f + spalt, s * 0.50f, s * 0.96f + spalt, s * 0.50f));
                break;
            }
            case PROFILE: {
                zylinder(g, s * 0.16f, s * 0.14f, s * 0.42f, s * 0.62f);
                g.setColor(gold);
                g.fill(new Ellipse2D.Float(s * 0.62f, s * 0.48f, s * 0.20f, s * 0.20f));
                g.draw(new Arc2D.Float(s * 0.56f, s * 0.70f, s * 0.32f, s * 0.32f, 0, 180, Arc2D.OPEN));
                break;
            }
            case THEMA: {
                g.draw(new Ellipse2D.Float(s * 0.18f, s * 0.18f, s * 0.64f, s * 0.64f));
                g.setColor(gold);
                g.fill(new Arc2D.Float(s * 0.18f, s * 0.18f, s * 0.64f, s * 0.64f, 90, 180, Arc2D.CHORD));
                break;
            }
            case EXPORT: {
                Path2D schale = new Path2D.Float();
                schale.moveTo(s * 0.14, s * 0.56);
                schale.lineTo(s * 0.14, s * 0.86);
                schale.lineTo(s * 0.86, s * 0.86);
                schale.lineTo(s * 0.86, s * 0.56);
                g.draw(schale);
                g.setColor(gold);
                g.draw(new Line2D.Float(s * 0.50f, s * 0.68f, s * 0.50f, s * 0.14f));
                Path2D spitze = new Path2D.Float();
                spitze.moveTo(s * 0.32, s * 0.32);
                spitze.lineTo(s * 0.50, s * 0.13);
                spitze.lineTo(s * 0.68, s * 0.32);
                g.draw(spitze);
                break;
            }
            case UEBER: {
                g.draw(new Ellipse2D.Float(s * 0.14f, s * 0.14f, s * 0.72f, s * 0.72f));
                g.setColor(gold);
                g.draw(new Line2D.Float(s * 0.50f, s * 0.46f, s * 0.50f, s * 0.70f));
                g.fill(new Ellipse2D.Float(s * 0.45f, s * 0.27f, s * 0.10f, s * 0.10f));
                break;
            }
            case ABBRECHEN: {
                g.draw(new Ellipse2D.Float(s * 0.14f, s * 0.14f, s * 0.72f, s * 0.72f));
                g.setColor(Look.fehler());
                g.fill(new RoundRectangle2D.Float(s * 0.36f, s * 0.36f, s * 0.28f, s * 0.28f, s * 0.06f, s * 0.06f));
                break;
            }
            case AKTUALISIEREN: {
                g.draw(new Arc2D.Float(s * 0.16f, s * 0.16f, s * 0.68f, s * 0.68f, 40, 280, Arc2D.OPEN));
                g.setColor(gold);
                Path2D spitze = new Path2D.Float();
                spitze.moveTo(s * 0.62, s * 0.12);
                spitze.lineTo(s * 0.80, s * 0.26);
                spitze.lineTo(s * 0.60, s * 0.34);
                g.draw(spitze);
                break;
            }
            case BAUM: {
                // Wurzel oben, drei Äste mit Knoten; der gewählte in Gold
                g.draw(new Line2D.Float(s * 0.26f, s * 0.24f, s * 0.26f, s * 0.80f));
                for (int i = 0; i < 3; i++) {
                    float y = s * (0.38f + i * 0.21f);
                    g.draw(new Line2D.Float(s * 0.26f, y, s * 0.44f, y));
                    g.setColor(i == 1 ? gold : linie);
                    g.fill(new Ellipse2D.Float(s * 0.48f, y - s * 0.05f, s * 0.10f, s * 0.10f));
                    g.draw(new Line2D.Float(s * 0.64f, y, s * 0.86f, y));
                    g.setColor(linie);
                }
                g.fill(new RoundRectangle2D.Float(s * 0.18f, s * 0.14f, s * 0.16f, s * 0.12f, s * 0.04f, s * 0.04f));
                break;
            }
            case DETAIL: {
                // Blatt mit Bildfläche oben und Zeilen darunter
                g.draw(new RoundRectangle2D.Float(s * 0.20f, s * 0.12f, s * 0.60f, s * 0.76f, s * 0.08f, s * 0.08f));
                g.setColor(gold);
                g.fill(new RoundRectangle2D.Float(s * 0.30f, s * 0.22f, s * 0.40f, s * 0.20f, s * 0.04f, s * 0.04f));
                g.setColor(linie);
                for (int i = 0; i < 3; i++) {
                    float y = s * (0.54f + i * 0.11f);
                    g.draw(new Line2D.Float(s * 0.30f, y, s * (i == 2 ? 0.56f : 0.70f), y));
                }
                break;
            }
            default:
                g.draw(new Ellipse2D.Float(s * 0.2f, s * 0.2f, s * 0.6f, s * 0.6f));
        }
    }

    /** Ein liegender Zylinder (Datenbank-Symbol) im Rechteck x, y, b, h. */
    private static void zylinder(Graphics2D g, float x, float y, float b, float h) {
        float e = b * 0.32f;
        g.draw(new Ellipse2D.Float(x, y, b, e));
        g.draw(new Line2D.Float(x, y + e / 2, x, y + h - e / 2));
        g.draw(new Line2D.Float(x + b, y + e / 2, x + b, y + h - e / 2));
        g.draw(new Arc2D.Float(x, y + h - e, b, e, 180, 180, Arc2D.OPEN));
    }
}
