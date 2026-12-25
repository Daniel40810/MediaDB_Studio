package com.dan.mediadbstudio.betrachter.dokument;

import java.util.ArrayList;
import java.util.List;

/** Fundstellen eines Musters in einem Text, ohne Rücksicht auf Groß- und Kleinschreibung. */
public final class Treffer {

    private Treffer() {
    }

    /** Zeichenweise in Kleinbuchstaben: die Länge bleibt, die Stellen stimmen. */
    public static String falten(String s) {
        char[] c = s.toCharArray();
        for (int i = 0; i < c.length; i++) {
            c[i] = Character.toLowerCase(c[i]);
        }
        return new String(c);
    }

    /** Alle Fundstellen {@code [anfang, ende)}, nicht überlappend. */
    public static List<int[]> finden(String text, String muster) {
        List<int[]> l = new ArrayList<>();
        if (text == null || muster == null || muster.isEmpty()) {
            return l;
        }
        String t = falten(text);
        String m = falten(muster);
        int i = t.indexOf(m);
        while (i >= 0) {
            l.add(new int[] {i, i + m.length()});
            i = t.indexOf(m, i + m.length());
        }
        return l;
    }

    /** Enthält der Text das Muster? */
    public static boolean enthaelt(String text, String muster) {
        return text != null && muster != null && !muster.isEmpty() && falten(text).contains(falten(muster));
    }
}
