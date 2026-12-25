package com.dan.mediadbstudio.betrachter.dokument.pdf;

import java.awt.geom.AffineTransform;
import java.awt.geom.Rectangle2D;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Eine Seite: ihr Verzeichnis mit den geerbten Einträgen ({@code Resources},
 * {@code MediaBox}, {@code CropBox}, {@code Rotate}), die Abbildung auf den Bildschirm und –
 * nach dem ersten Durchlauf des Inhaltsstroms – ihr Text, ihre Schriften, Bilder und Hinweise.
 */
public final class PdfSeite {

    /** Nummer ab 1. */
    final int nr;
    final int objekt;
    final Map<String, Object> dict;
    final Map<String, Object> ressourcen;
    final Rectangle2D medienbox;
    final Rectangle2D sichtbar;
    final int drehung;

    // nach dem ersten Durchlauf
    Seitentext text;
    final Set<String> schriften = new LinkedHashSet<>();
    final Set<String> hinweise = new LinkedHashSet<>();
    int bilder;
    int operatoren;
    boolean gelesen;

    PdfSeite(int nr, int objekt, Map<String, Object> dict, Map<String, Object> ressourcen, Rectangle2D medienbox,
            Rectangle2D beschnitt, int drehung) {
        this.nr = nr;
        this.objekt = objekt;
        this.dict = dict;
        this.ressourcen = ressourcen;
        this.medienbox = medienbox;
        Rectangle2D s = beschnitt == null ? medienbox : beschnitt.createIntersection(medienbox);
        this.sichtbar = s.isEmpty() ? medienbox : s;
        int r = ((drehung % 360) + 360) % 360;
        this.drehung = r - r % 90;
    }

    public int nr() {
        return nr;
    }

    /** Objektnummer des Seitenverzeichnisses, 0 ohne. */
    public int objekt() {
        return objekt;
    }

    /** Breite in Punkt, so wie die Seite erscheint (gedreht). */
    public double breite() {
        return drehung % 180 == 0 ? sichtbar.getWidth() : sichtbar.getHeight();
    }

    /** Höhe in Punkt, so wie die Seite erscheint (gedreht). */
    public double hoehe() {
        return drehung % 180 == 0 ? sichtbar.getHeight() : sichtbar.getWidth();
    }

    public int drehung() {
        return drehung;
    }

    public Rectangle2D medienbox() {
        return medienbox;
    }

    public Rectangle2D sichtbar() {
        return sichtbar;
    }

    /**
     * Benutzerraum der Seite → Bildpunkte mit Ursprung oben links.
     *
     * @param skala Bildpunkte je Punkt
     */
    public AffineTransform geraet(double skala) {
        double w = sichtbar.getWidth();
        double h = sichtbar.getHeight();
        AffineTransform t = new AffineTransform();
        t.scale(skala, skala);
        // Drehung im Uhrzeigersinn: (u, v) der ungedrehten Anzeige → gedrehte Anzeige
        switch (drehung) {
            case 90 -> t.concatenate(new AffineTransform(0, 1, -1, 0, h, 0));
            case 180 -> t.concatenate(new AffineTransform(-1, 0, 0, -1, w, h));
            case 270 -> t.concatenate(new AffineTransform(0, -1, 1, 0, 0, w));
            default -> {
            }
        }
        // y nach unten, Ursprung oben links der sichtbaren Fläche
        t.translate(0, h);
        t.scale(1, -1);
        t.translate(-sichtbar.getX(), -sichtbar.getY());
        return t;
    }

    /** Der Text der Seite (leer, solange sie nicht gelesen ist). */
    public Seitentext text() {
        return text == null ? Seitentext.LEER : text;
    }

    public Set<String> schriften() {
        return Collections.unmodifiableSet(schriften);
    }

    public Set<String> hinweise() {
        return Collections.unmodifiableSet(hinweise);
    }

    public int bilder() {
        return bilder;
    }

    public int operatoren() {
        return operatoren;
    }
}
