package com.dan.mediadbstudio.betrachter.dokument.pdf;

import java.awt.Shape;
import java.awt.geom.Point2D;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Der Text einer PDF-Seite in der Reihenfolge des Inhaltsstroms. Zwischen zwei Läufen setzt
 * das Studio ein Leerzeichen, wenn eine Lücke klafft, und einen Zeilenwechsel, wenn die
 * Grundlinie springt. Jedes Zeichen weiß, aus welchem Glyphen welches Laufs es stammt; so
 * lassen sich Treffer der Suche auf der Seite markieren.
 */
public final class Seitentext {

    private final String text;
    private final int[] lauf;
    private final int[] glyph;
    private final List<Textlauf> laeufe;

    private Seitentext(String text, int[] lauf, int[] glyph, List<Textlauf> laeufe) {
        this.text = text;
        this.lauf = lauf;
        this.glyph = glyph;
        this.laeufe = laeufe;
    }

    static final Seitentext LEER = new Seitentext("", new int[0], new int[0], Collections.emptyList());

    static Seitentext bauen(List<Textlauf> laeufe) {
        StringBuilder sb = new StringBuilder();
        List<int[]> zu = new ArrayList<>();
        Textlauf vorher = null;
        for (int li = 0; li < laeufe.size(); li++) {
            Textlauf l = laeufe.get(li);
            boolean leer = true;
            for (String s : l.text) {
                if (s != null && !s.isEmpty()) {
                    leer = false;
                    break;
                }
            }
            if (leer) {
                continue;
            }
            if (vorher != null && sb.length() > 0) {
                Point2D a = vorher.imTextraum(l.anfang());
                double ex = vorher.x[vorher.x.length - 1];
                double g = Math.max(1e-6, Math.abs(vorher.groesse));
                char letztes = sb.charAt(sb.length() - 1);
                if (Double.isNaN(a.getX()) || Math.abs(a.getY()) > 0.5 * g || a.getX() - ex < -1.5 * g) {
                    if (letztes != '\n') {
                        sb.append('\n');
                        zu.add(new int[] {-1, -1});
                    }
                } else if (a.getX() - ex > 0.18 * g && letztes != ' ' && letztes != '\n') {
                    sb.append(' ');
                    zu.add(new int[] {-1, -1});
                }
            }
            for (int gi = 0; gi < l.text.length; gi++) {
                String s = l.text[gi];
                if (s == null) {
                    continue;
                }
                for (int k = 0; k < s.length(); k++) {
                    sb.append(s.charAt(k));
                    zu.add(new int[] {li, gi});
                }
            }
            vorher = l;
        }
        int[] la = new int[zu.size()];
        int[] gl = new int[zu.size()];
        for (int i = 0; i < la.length; i++) {
            la[i] = zu.get(i)[0];
            gl[i] = zu.get(i)[1];
        }
        return new Seitentext(sb.toString(), la, gl, laeufe);
    }

    public String text() {
        return text;
    }

    /** Wie viele Läufe die Seite hat. */
    public int laeufe() {
        return laeufe.size();
    }

    /** Die Flächen der Zeichen {@code [von, bis)} im Benutzerraum der Seite, je Lauf eine. */
    public List<Shape> flaechen(int von, int bis) {
        List<Shape> l = new ArrayList<>();
        int i = von;
        while (i < bis && i < lauf.length) {
            if (lauf[i] < 0) {
                i++;
                continue;
            }
            int li = lauf[i];
            int g0 = glyph[i];
            int g1 = g0;
            while (i < bis && i < lauf.length && (lauf[i] == li || lauf[i] < 0 && i + 1 < bis && lauf[i + 1] == li)) {
                if (lauf[i] == li) {
                    g1 = Math.max(g1, glyph[i]);
                }
                i++;
            }
            Textlauf t = laeufe.get(li);
            l.add(t.flaeche(g0, Math.min(t.glyphen(), g1 + 1)));
        }
        return l;
    }
}
