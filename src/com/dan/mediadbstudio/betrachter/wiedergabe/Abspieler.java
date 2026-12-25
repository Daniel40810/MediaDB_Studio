package com.dan.mediadbstudio.betrachter.wiedergabe;

import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;

/**
 * Spielt einen Film oder einen Ton ab (Stufe D2, Entscheidung 13): die Schnittstelle zwischen der Ansicht und dem,
 * was wirklich spielt. Im Studio ist das {@link VlcAbspieler}; die Prüfklassen ohne VLC setzen einen Stellvertreter
 * ein, der die Zeit von Hand weiterstellt.
 *
 * <p>Alle Methoden sind vom EDT aus zu rufen und kehren sofort zurück – was sie anstoßen, läuft auf einem eigenen
 * Faden. Die {@link Beobachter} erfahren auf dem EDT, was daraus wurde; nur {@link Beobachter#bild()} kommt von dem
 * Faden, der das Bild liefert.</p>
 */
public interface Abspieler {

    /** Was der Abspieler gerade tut. */
    enum Zustand {
        /** Noch nichts geladen. */
        LEER("leer"),
        /** Geladen, aber noch nicht gestartet. */
        BEREIT("bereit"),
        /** Öffnet oder füllt den Puffer. */
        LAEDT("lädt"),
        SPIELT("spielt"),
        PAUSE("Pause"),
        /** Angehalten; die Zeit steht wieder am Anfang. */
        GESTOPPT("angehalten"),
        /** Bis zum Ende gespielt. */
        ENDE("zu Ende"),
        FEHLER("Fehler");

        private final String text;

        Zustand(String text) {
            this.text = text;
        }

        public String text() {
            return text;
        }
    }

    /** Erfährt, was beim Abspielen geschieht. */
    interface Beobachter {

        /** Der Zustand hat gewechselt; auf dem EDT. */
        default void zustand(Zustand z) {
        }

        /** Die Dauer ist bekannt oder hat sich geändert, in Millisekunden; auf dem EDT. */
        default void dauer(long ms) {
        }

        /** Es gibt ein Bild (oder keines mehr): {@link Abspieler#bildgroesse()} gibt jetzt Auskunft; auf dem EDT. */
        default void bildgroesse() {
        }

        /** Ein neues Bild liegt vor – von dem Faden, der es liefert: nur {@code repaint()} rufen. */
        default void bild() {
        }

        /** Das Abspielen ist gescheitert; auf dem EDT. */
        default void fehler(String text) {
        }
    }

    void beobachten(Beobachter b);

    /** Lädt ein Medium, ohne es zu starten; der Zustand wird {@link Zustand#BEREIT} oder {@link Zustand#FEHLER}. */
    void lade(Medienquelle quelle);

    /** Startet oder setzt fort; nach dem Ende beginnt es von vorn. */
    void spielen();

    void pause();

    /**
     * Zeigt das Bild der Stelle, an der der Abspieler steht, ohne weiterzuspielen (Entscheidung 11 zu Stufe D, der
     * Wechsel der Fassung aus der Pause): Er startet, hält an, sobald das Bild dieser Stelle da ist, und steht dann
     * wieder genau dort. Bei Ton hält er an, sobald die Stelle erreicht ist.
     */
    void zeigeStelle();

    /** Hält an und stellt die Zeit an den Anfang. */
    void stopp();

    /** Springt an eine Stelle, in Millisekunden. Vor dem Start merkt sich der Abspieler die Stelle. */
    void springe(long ms);

    /** Das Tempo: 1 ist normal. */
    void setzeTempo(float tempo);

    /** Die Lautstärke von 0 bis 100. */
    void setzeLautstaerke(int prozent);

    void setzeStumm(boolean stumm);

    Zustand zustand();

    /** Die Stelle, an der gerade gespielt wird, in Millisekunden. */
    long zeitMs();

    /** Die Dauer in Millisekunden; -1, solange sie nicht bekannt ist. */
    long dauerMs();

    float tempo();

    int lautstaerke();

    boolean stumm();

    /** Die Größe des Bildes; {@code null}, wenn es keines gibt (Ton, oder noch nicht gestartet). */
    Dimension bildgroesse();

    /** Wie viele Bilder bisher geliefert wurden. */
    long bilder();

    /** Malt das aktuelle Bild in das Rechteck; ohne Bild geschieht nichts. */
    void male(Graphics2D g, Rectangle ziel);

    /**
     * Eine Kopie des Bildes, das gerade zu sehen ist, in seiner eigenen Größe (Entscheidung 12 zu Stufe D);
     * {@code null}, wenn es keines gibt.
     */
    BufferedImage standbild();

    /** Gibt alles frei; danach ist der Abspieler nicht mehr zu gebrauchen. */
    void schliessen();
}
