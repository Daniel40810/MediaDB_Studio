package com.dan.mediadbstudio.oberflaeche;

import java.awt.Color;

/** Bewertung eines Prüfpunkts in Ampelfarben. */
public enum Ampel {
    OK("OK"),
    WARNUNG("Warnung"),
    FEHLER("Fehler"),
    INFO("Info"),
    OFFEN("offen");

    private final String text;

    Ampel(String text) {
        this.text = text;
    }

    public String text() {
        return text;
    }

    public Color farbe() {
        switch (this) {
            case OK:
                return Look.ok();
            case WARNUNG:
                return Look.warnung();
            case FEHLER:
                return Look.fehler();
            case INFO:
                return Look.primaer();
            default:
                return Look.leise();
        }
    }

    /** Die schlechtere von zwei Bewertungen (FEHLER vor WARNUNG vor OK). */
    public static Ampel schlechter(Ampel a, Ampel b) {
        return rang(a) >= rang(b) ? a : b;
    }

    private static int rang(Ampel a) {
        switch (a) {
            case FEHLER:
                return 3;
            case WARNUNG:
                return 2;
            case OK:
                return 1;
            default:
                return 0;
        }
    }
}
