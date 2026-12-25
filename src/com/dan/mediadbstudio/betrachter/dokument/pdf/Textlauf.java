package com.dan.mediadbstudio.betrachter.dokument.pdf;

import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.NoninvertibleTransformException;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;

/**
 * Ein gemalter Text ({@code Tj}, ein Teil von {@code TJ}): wo er auf der Seite steht und wo
 * jeder Glyph beginnt. Daraus setzt {@link Seitentext} den Text einer Seite zusammen und
 * die Suche ihre Markierungen (Entscheidung C1b-5 A).
 */
final class Textlauf {

    /** Textraum (mit Hochstellung) → Benutzerraum der Seite. */
    final AffineTransform t;
    /** Schriftgröße im Textraum. */
    final float groesse;
    /** Anfang jedes Glyphen und das Ende des letzten, im Textraum. */
    final float[] x;
    /** Unicode je Glyph, {@code null} ohne Zuordnung. */
    final String[] text;

    Textlauf(AffineTransform t, float groesse, float[] x, String[] text) {
        this.t = t;
        this.groesse = groesse;
        this.x = x;
        this.text = text;
    }

    int glyphen() {
        return text.length;
    }

    /** Die Fläche der Glyphen {@code [von, bis)} im Benutzerraum der Seite. */
    Shape flaeche(int von, int bis) {
        float g = Math.abs(groesse);
        Rectangle2D r = new Rectangle2D.Double(x[von], -0.24 * g, x[bis] - x[von], 1.12 * g);
        return t.createTransformedShape(r);
    }

    Point2D anfang() {
        return t.transform(new Point2D.Double(x[0], 0), null);
    }

    Point2D ende() {
        return t.transform(new Point2D.Double(x[x.length - 1], 0), null);
    }

    /** Ein Punkt der Seite im Textraum dieses Laufs (für Zeilen- und Wortgrenzen). */
    Point2D imTextraum(Point2D seite) {
        try {
            return t.inverseTransform(seite, null);
        } catch (NoninvertibleTransformException e) {
            return new Point2D.Double(Double.NaN, Double.NaN);
        }
    }
}
