package com.dan.mediadbstudio.betrachter.dokument.pdf;

import java.util.HashMap;
import java.util.Map;

/**
 * Die Zeichentafel ({@code cmap}) einer eingebetteten TrueType-Schrift: welcher Glyph zu einem
 * Zeichencode gehört (ISO 32000-1, 9.6.6.4). Viele Programme betten nur die benutzten Glyphen
 * ein und vergeben die Codes frei; dann führt allein diese Tafel zum richtigen Glyphen, über
 * Unicode ist er nicht zu finden.
 */
final class Zeichentafel {

    /** Unicode ({@code 3,1}, {@code 3,10}, Plattform 0), Symbol ({@code 3,0}) und Macintosh ({@code 1,0}); fehlende sind leer. */
    private final Map<Integer, Integer> unicode = new HashMap<>();
    private final Map<Integer, Integer> symbol = new HashMap<>();
    private final Map<Integer, Integer> mac = new HashMap<>();
    private final byte[] b;
    private int glyphen = 65536;

    private Zeichentafel(byte[] b) {
        this.b = b;
    }

    /** Liest die Tafel; eine kaputte oder fehlende gibt eine leere. */
    static Zeichentafel lesen(byte[] schrift) {
        Zeichentafel t = new Zeichentafel(schrift);
        try {
            t.lesen();
        } catch (IndexOutOfBoundsException e) {
            // was bis hier gelesen ist, gilt
        }
        return t;
    }

    /** Anzahl der Glyphen der Schrift. */
    int glyphen() {
        return glyphen;
    }

    /**
     * Der Glyph eines Codes einer einfachen Schrift oder −1.
     *
     * @param code    der Code aus dem PDF
     * @param zeichen der Unicode des Glyphennamens, wenn das PDF eine Kodierung nennt, sonst {@code null}
     * @param macCode der Code desselben Glyphennamens in MacRoman; bei symbolischen Schriften und ohne
     *                Kodierung der Code selbst
     */
    int glyph(int code, String zeichen, int macCode) {
        if (zeichen != null && !unicode.isEmpty()) {
            return zeichen.codePointCount(0, zeichen.length()) == 1 ? hole(unicode, zeichen.codePointAt(0)) : -1;
        }
        int g = -1;
        for (int vor : new int[] {0xF000, 0, 0xF100, 0xF200}) {
            g = g < 0 ? hole(symbol, vor + code) : g;
        }
        return g >= 0 ? g : hole(mac, macCode);
    }

    private static int hole(Map<Integer, Integer> t, int code) {
        Integer g = t.get(code);
        return g == null || g == 0 ? -1 : g;
    }

    private void lesen() {
        int tafeln = u16(4);
        int cmap = -1;
        for (int i = 0; i < tafeln; i++) {
            int e = 12 + 16 * i;
            switch (u32(e)) {
                case 0x636D6170 -> cmap = u32(e + 8);
                case 0x6D617870 -> glyphen = u16(u32(e + 8) + 4);
                default -> {
                }
            }
        }
        for (int i = 0; cmap > 0 && i < u16(cmap + 2); i++) {
            int e = cmap + 4 + 8 * i;
            int plattform = u16(e);
            int art = u16(e + 2);
            Map<Integer, Integer> ziel = plattform == 1 && art == 0 ? mac : plattform == 3 && art == 0 ? symbol
                    : plattform == 0 && art != 5 || plattform == 3 && (art == 1 || art == 10) ? unicode : null;
            if (ziel != null) {
                tafel(cmap + u32(e + 4), ziel);
            }
        }
    }

    private void tafel(int p, Map<Integer, Integer> ziel) {
        switch (u16(p)) {
            case 0 -> {
                for (int c = 0; c < 256; c++) {
                    setze(ziel, c, b[p + 6 + c] & 0xFF);
                }
            }
            case 4 -> {
                int n = u16(p + 6) / 2;
                for (int s = 0; s < n; s++) {
                    int ende = u16(p + 14 + 2 * s);
                    int anfang = u16(p + 16 + 2 * (n + s));
                    int plus = u16(p + 16 + 2 * (2 * n + s));
                    int wo = p + 16 + 2 * (3 * n + s);
                    int weit = u16(wo);
                    for (int c = anfang; c <= ende && c < 0xFFFF; c++) {
                        int g = weit == 0 ? c : u16(wo + weit + 2 * (c - anfang));
                        setze(ziel, c, weit != 0 && g == 0 ? 0 : g + plus & 0xFFFF);
                    }
                }
            }
            case 6 -> {
                int erster = u16(p + 6);
                for (int i = 0; i < u16(p + 8); i++) {
                    setze(ziel, erster + i, u16(p + 10 + 2 * i));
                }
            }
            case 12 -> {
                for (int i = 0; i < u32(p + 12); i++) {
                    int e = p + 16 + 12 * i;
                    int anfang = u32(e);
                    for (int c = anfang; c >= 0 && c <= u32(e + 4) && c - anfang < 65536; c++) {
                        setze(ziel, c, u32(e + 8) + c - anfang);
                    }
                }
            }
            default -> {
            }
        }
    }

    private void setze(Map<Integer, Integer> ziel, int code, int glyph) {
        if (glyph > 0 && glyph < glyphen) {
            ziel.putIfAbsent(code, glyph);
        }
    }

    private int u16(int p) {
        return (b[p] & 0xFF) << 8 | b[p + 1] & 0xFF;
    }

    private int u32(int p) {
        return u16(p) << 16 | u16(p + 2);
    }
}
