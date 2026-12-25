package com.dan.mediadbstudio.betrachter.dokument;

import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Der Text eines Dokuments in einem Zeichensatz (Entscheidung C1-6 A): ohne BOM, Zeilenenden
 * einheitlich {@code \n}, das ursprüngliche Ende jeder Zeile gemerkt (für die sichtbaren
 * Steuerzeichen), andere Steuerzeichen als Bildzeichen (U+2400 …) – die Länge jeder Zeile
 * bleibt dabei gleich. Dazu die Kennzahlen Zeilen, Zeichen, Wörter.
 */
public final class Klartext {

    /** Zeichensätze, zwischen denen der Betrachter umschalten kann. */
    public static final List<String> ZEICHENSAETZE = List.of("UTF-8", "ISO-8859-1", "windows-1252", "UTF-16LE",
            "UTF-16BE", "US-ASCII");

    /** Ende einer Zeile. */
    public static final byte LF = 0;
    public static final byte CRLF = 1;
    public static final byte CR = 2;
    public static final byte KEINES = 3;

    private final String text;
    private final Charset zeichensatz;
    private final boolean bomEntfernt;
    private final byte[] enden;
    private final int lf;
    private final int crlf;
    private final int cr;
    private final int steuerzeichen;
    private final int ersetzt;
    private final int woerter;
    private final int zeichen;

    private Klartext(String text, Charset cs, boolean bom, byte[] enden, int lf, int crlf, int cr, int steuer,
            int ersetzt) {
        this.text = text;
        this.zeichensatz = cs;
        this.bomEntfernt = bom;
        this.enden = enden;
        this.lf = lf;
        this.crlf = crlf;
        this.cr = cr;
        this.steuerzeichen = steuer;
        this.ersetzt = ersetzt;
        int w = 0;
        boolean imWort = false;
        int z = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c != '\n') {
                z++;
            }
            boolean leer = Character.isWhitespace(c);
            if (!leer && !imWort) {
                w++;
            }
            imWort = !leer;
        }
        this.woerter = w;
        this.zeichen = z;
    }

    /** Ein Zeichensatz nach Namen; unbekannte Namen ergeben UTF-8. */
    public static Charset zeichensatz(String name) {
        if (name == null) {
            return StandardCharsets.UTF_8;
        }
        try {
            return Charset.forName(name);
        } catch (IllegalArgumentException e) {
            return StandardCharsets.UTF_8;
        }
    }

    /**
     * Dekodiert die Bytes.
     *
     * @param bom eine passende BOM am Anfang abschneiden
     */
    public static Klartext dekodieren(byte[] d, Charset cs, boolean bom) {
        int start = 0;
        boolean weg = false;
        if (bom) {
            String n = cs.name().toUpperCase(java.util.Locale.ROOT);
            if (n.equals("UTF-8") && d.length >= 3 && (d[0] & 0xFF) == 0xEF && (d[1] & 0xFF) == 0xBB
                    && (d[2] & 0xFF) == 0xBF) {
                start = 3;
            } else if ((n.equals("UTF-16LE") && d.length >= 2 && (d[0] & 0xFF) == 0xFF && (d[1] & 0xFF) == 0xFE)
                    || (n.equals("UTF-16BE") && d.length >= 2 && (d[0] & 0xFF) == 0xFE && (d[1] & 0xFF) == 0xFF)) {
                start = 2;
            }
            weg = start > 0;
        }
        CharsetDecoder dec = cs.newDecoder().onMalformedInput(CodingErrorAction.REPLACE)
                .onUnmappableCharacter(CodingErrorAction.REPLACE);
        String roh;
        try {
            CharBuffer cb = dec.decode(ByteBuffer.wrap(d, start, d.length - start));
            roh = cb.toString();
        } catch (CharacterCodingException e) {
            roh = new String(d, start, d.length - start, cs);
        }
        StringBuilder sb = new StringBuilder(roh.length());
        java.io.ByteArrayOutputStream ende = new java.io.ByteArrayOutputStream();
        int nlf = 0;
        int ncrlf = 0;
        int ncr = 0;
        int steuer = 0;
        int ersetzt = 0;
        for (int i = 0; i < roh.length(); i++) {
            char c = roh.charAt(i);
            if (c == '\r') {
                if (i + 1 < roh.length() && roh.charAt(i + 1) == '\n') {
                    i++;
                    ncrlf++;
                    ende.write(CRLF);
                } else {
                    ncr++;
                    ende.write(CR);
                }
                sb.append('\n');
            } else if (c == '\n') {
                nlf++;
                ende.write(LF);
                sb.append('\n');
            } else if (c == '\t') {
                sb.append(c);
            } else if (c < 0x20) {
                steuer++;
                sb.append((char) (0x2400 + c));
            } else if (c == 0x7F) {
                steuer++;
                sb.append('\u2421');
            } else {
                if (c == '\uFFFD') {
                    ersetzt++;
                }
                sb.append(c);
            }
        }
        ende.write(KEINES);
        return new Klartext(sb.toString(), cs, weg, ende.toByteArray(), nlf, ncrlf, ncr, steuer, ersetzt);
    }

    public String text() {
        return text;
    }

    public Charset zeichensatz() {
        return zeichensatz;
    }

    public boolean bomEntfernt() {
        return bomEntfernt;
    }

    /** Ende der Zeile {@code i} (ab 0): {@link #LF}, {@link #CRLF}, {@link #CR} oder {@link #KEINES}. */
    public byte ende(int zeile) {
        return zeile >= 0 && zeile < enden.length ? enden[zeile] : KEINES;
    }

    /** Zeilen; ein Zeilenende ganz am Schluss eröffnet keine weitere. */
    public int zeilen() {
        return text.endsWith("\n") ? enden.length - 1 : enden.length;
    }

    public int zeichen() {
        return zeichen;
    }

    public int woerter() {
        return woerter;
    }

    /** Steuerzeichen außer Tab und Zeilenende, als Bildzeichen gezeigt. */
    public int steuerzeichen() {
        return steuerzeichen;
    }

    /** Bytes, die im Zeichensatz nicht lesbar waren (als U+FFFD gezeigt). */
    public int ersetzt() {
        return ersetzt;
    }

    /** {@code LF}, {@code CRLF}, {@code CR}, {@code gemischt (…)} oder {@code –}. */
    public String zeilenende() {
        int arten = (lf > 0 ? 1 : 0) + (crlf > 0 ? 1 : 0) + (cr > 0 ? 1 : 0);
        if (arten == 0) {
            return "–";
        }
        if (arten > 1) {
            java.util.List<String> t = new java.util.ArrayList<>();
            if (crlf > 0) {
                t.add(crlf + " CRLF");
            }
            if (lf > 0) {
                t.add(lf + " LF");
            }
            if (cr > 0) {
                t.add(cr + " CR");
            }
            return "gemischt (" + String.join(", ", t) + ")";
        }
        return crlf > 0 ? "CRLF" : lf > 0 ? "LF" : "CR";
    }
}
