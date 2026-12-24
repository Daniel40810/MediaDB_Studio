package com.dan.mediadbstudio.oberflaeche;

import com.dan.fbutton.FButton;
import com.dan.fbutton.FButtonVariant;

/**
 * Knöpfe für „voriges“ und „nächstes“. Sie tragen ‹ und › statt ◀ und ▶: die beiden
 * stehen in Windows-1252 und damit in jeder Windows-Schrift, ◀ und ▶ nicht (unter Windows
 * erschienen sie als leere Kästchen).
 */
public final class Pfeil {

    /** Wohin der Pfeil zeigt. */
    public enum Richtung {
        LINKS("‹"), RECHTS("›");

        private final String zeichen;

        Richtung(String zeichen) {
            this.zeichen = zeichen;
        }

        public String zeichen() {
            return zeichen;
        }
    }

    private Pfeil() {
    }

    /** Ein flacher Knopf mit Pfeil und Hilfetext. */
    public static FButton knopf(Richtung r, String hilfe) {
        FButton b = new FButton(r.zeichen());
        b.setVariant(FButtonVariant.GHOST);
        b.setToolTipText(hilfe);
        return b;
    }
}
