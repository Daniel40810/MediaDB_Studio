package com.dan.mediadbstudio.ablage;

import java.text.Normalizer;
import java.util.Locale;

/** Aus einem Titel ein Stück Dateiname: Kleinbuchstaben ohne Akzente, Ziffern und ein Trenner. */
public final class Dateiname {

    private static final int LAENGE = 60;

    private Dateiname() {
    }

    /**
     * Umlaute werden ae, oe, ue, ß wird ss; alles andere wird zum Trenner.
     *
     * @param trenner {@code '-'} oder {@code '_'}
     * @return leer, wenn vom Titel nichts übrig bleibt
     */
    public static String aus(String titel, char trenner) {
        String s = titel.trim().toLowerCase(Locale.ROOT).replace("ä", "ae").replace("ö", "oe").replace("ü", "ue")
                .replace("ß", "ss");
        s = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .replaceAll("[^a-z0-9]+", String.valueOf(trenner)).replaceAll("^[-_]+|[-_]+$", "");
        return s.length() > LAENGE ? s.substring(0, LAENGE) : s;
    }
}
