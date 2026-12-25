package com.dan.mediadbstudio.dashboard;

import com.dan.mediadbstudio.oberflaeche.Look;
import java.awt.Color;
import java.util.List;

/**
 * Die Kennfarben des Dashboards. Acht Töne in fester Folge, deren Nachbarn sich auch bei Farbfehlsichtigkeit
 * unterscheiden, geprüft auf dem Grund beider Themen; sie bedeuten nie einen Zustand. Grün, Orange und Rot aus
 * {@link Look} bleiben den Zuständen vorbehalten. Eine Farbe gehört zur Sache, nicht zum Platz in der Liste.
 */
final class Farben {

    private static final Color BLAU = new Color(0x338CED);
    private static final Color ORANGE = new Color(0xE76624);
    private static final Color TUERKIS = new Color(0x00A888);
    private static final Color GELB = new Color(0xD28E05);
    private static final Color MAGENTA = new Color(0xE24D8B);
    private static final Color GRUEN = new Color(0x0AAC23);
    private static final Color VIOLETT = new Color(0x9887EF);
    private static final Color ROT = new Color(0xEB6263);
    static final List<Color> FOLGE = List.of(BLAU, ORANGE, TUERKIS, GELB, MAGENTA, GRUEN, VIOLETT, ROT);

    private Farben() {
    }

    /** Die Farbe einer Mediatabelle nach ihrer Stelle im Katalog; ab der neunten Grau. */
    static Color tabelle(int stelle) {
        return stelle >= 0 && stelle < FOLGE.size() ? FOLGE.get(stelle) : Look.leise();
    }

    static Color art(String art) {
        switch (art == null ? "" : art) {
            case "FILM":
                return BLAU;
            case "TON":
                return ORANGE;
            case "BILD":
                return TUERKIS;
            case "DOKUMENT":
                return GELB;
            default:
                return Look.leise();
        }
    }

    static Color speicherart(String art) {
        switch (art == null ? "" : art) {
            case "BFILE":
                return BLAU;
            case "URL":
                return ORANGE;
            case "BLOB":
                return TUERKIS;
            default:
                return Look.leise();
        }
    }

    /** Die Teile des belegten Platzes; eingelagerte Inhalte wie die Speicherart BLOB. */
    static Color teil(String teil) {
        switch (teil == null ? "" : teil) {
            case "INHALT":
                return TUERKIS;
            case "TEXT":
                return GELB;
            case "SUCHE":
                return VIOLETT;
            case "ZEILEN":
                return ORANGE;
            default:
                return Look.leise();
        }
    }

    /** Die drei Arten von Läufen; eine einzeln umgelagerte Fassung wie ein Lauf des Umlagerns. */
    static Color lauf(String was) {
        switch (was == null ? "" : was) {
            case "LADEN":
                return BLAU;
            case "ABGLEICH":
                return ORANGE;
            default:
                return TUERKIS;
        }
    }
}
