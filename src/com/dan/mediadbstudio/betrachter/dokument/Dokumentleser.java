package com.dan.mediadbstudio.betrachter.dokument;

import com.dan.mediadbstudio.betrachter.bild.Bildleser;
import com.dan.mediadbstudio.betrachter.dokument.pdf.PdfDokument;
import com.dan.ordx.Ordx;
import com.dan.ordx.quelle.ByteQuelle;
import com.dan.ordx.Ergebnis;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.swing.text.MutableAttributeSet;
import javax.swing.text.html.HTML;
import javax.swing.text.html.HTMLEditorKit;
import javax.swing.text.html.parser.ParserDelegator;

/**
 * Liest ein Dokument für den Betrachter (Stufe D1, nach {@code Dokumentleser} aus ORD_Studio), auf
 * dem Rechenfaden: erst die ORDX-Engine aus {@code ORDX_Engine.jar} (Format, Zeichensatz, BOM,
 * Zeilenende, Befunde), dann der Text im erkannten Zeichensatz und je nach Art Tabelle, XML-Baum
 * oder das PDF mit dem Text aller Seiten. Aus dem Netz oder aus der Datenbank wird nichts nachgeladen.
 */
public final class Dokumentleser {

    private static final Pattern RTF_CODEPAGE = Pattern.compile("\\\\ansicpg(\\d+)");
    private static final Pattern RTF_SCHRIFT = Pattern.compile("\\{\\\\f\\d+[^ ;{}]*\\s+([^;{}]+);");

    private Dokumentleser() {
    }

    /**
     * @param name der Dateiname – die Engine liest daran die Endung, entscheidet aber nach dem Inhalt
     */
    public static Dokumentdaten lesen(String name, byte[] d) {
        long t0 = System.nanoTime();
        Map<String, Object> map = new java.util.LinkedHashMap<>();
        List<Dokumentdaten.Befund> befunde = new ArrayList<>();
        try {
            Ergebnis e = Ordx.analysieren(new ByteQuelle(d), name == null ? "" : name);
            map.putAll(e.alsMap());
            for (com.dan.ordx.Befund b : e.befunde()) {
                befunde.add(new Dokumentdaten.Befund(b.code(), b.stufe().name(), b.text()));
            }
        } catch (RuntimeException | LinkageError x) {
            // ohne Engine entscheiden Signatur und Zeichensatz-Probe des Studios
            befunde.add(new Dokumentdaten.Befund("STUDIO", "WARNUNG", "ORDX-Engine: " + x));
        }
        String format = map.get("format") == null ? null : String.valueOf(map.get("format"));
        String mime = map.get("mime") == null ? null : String.valueOf(map.get("mime"));
        Dokumentart art = Dokumentart.von(format, mime, d);
        Dokumentdaten x = new Dokumentdaten(name, d, art, map, befunde);
        if (format == null && art == Dokumentart.TEXT) {
            x.warnungen.add("Endung und Inhalt passen nicht: als Text gezeigt (" + (mime == null ? "?" : mime) + ")");
        }
        if (art.textbasiert()) {
            Object z = map.get("zeichensatz");
            x.erkannt = z == null ? raten(d) : String.valueOf(z);
            x.geraten = z == null;
            dekodieren(x, x.erkannt);
            if (art == Dokumentart.HTML) {
                htmlKopf(x);
            } else if (art == Dokumentart.RTF) {
                String kopf = new String(d, 0, Math.min(d.length, 4096), StandardCharsets.ISO_8859_1);
                Matcher mc = RTF_CODEPAGE.matcher(kopf);
                x.rtfCodepage = mc.find() ? mc.group(1) : null;
                Matcher ms = RTF_SCHRIFT.matcher(kopf);
                while (ms.find() && x.rtfSchriften.size() < 12) {
                    x.rtfSchriften.add(ms.group(1).trim());
                }
            }
        } else {
            x.pdf = PdfDokument.lesen(d);
            x.pdf.alleSeitenLesen();
            for (String b : x.pdf.befunde()) {
                x.warnungen.add(b.replaceFirst("^(WARNUNG|FEHLER) ", ""));
            }
        }
        x.ms = (System.nanoTime() - t0) / 1_000_000;
        return x;
    }

    /** Ohne Angabe der Engine: BOM, sonst UTF-8, wenn es sich fehlerfrei liest, sonst windows-1252. */
    static String raten(byte[] d) {
        if (d.length >= 2 && (d[0] & 0xFF) == 0xFF && (d[1] & 0xFF) == 0xFE) {
            return "UTF-16LE";
        }
        if (d.length >= 2 && (d[0] & 0xFF) == 0xFE && (d[1] & 0xFF) == 0xFF) {
            return "UTF-16BE";
        }
        try {
            StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(d));
            return "UTF-8";
        } catch (CharacterCodingException e) {
            return "windows-1252";
        }
    }

    /**
     * Dekodiert den Text neu (Zeichensatz von Hand umgeschaltet) und zerlegt Tabelle und XML
     * neu. Die BOM wird nur abgeschnitten, wenn der Zeichensatz der erkannte ist.
     */
    public static void dekodieren(Dokumentdaten x, String zeichensatz) {
        x.gewaehlt = zeichensatz;
        boolean bom = x.bom() && zeichensatz.equalsIgnoreCase(x.erkannt);
        x.klartext = Klartext.dekodieren(x.roh, Klartext.zeichensatz(zeichensatz), bom);
        x.warnungen.removeIf(w -> w.startsWith("XML nicht wohlgeformt") || w.startsWith("Bytes im Zeichensatz")
                || w.startsWith("CSV:"));
        if (x.klartext.ersetzt() > 0) {
            x.warnungen.add("Bytes im Zeichensatz " + zeichensatz + " nicht lesbar: " + x.klartext.ersetzt()
                    + " (als \uFFFD gezeigt)");
        }
        x.csv = null;
        x.xml = null;
        switch (x.art) {
            case CSV -> {
                x.csv = CsvDaten.lesen(x.klartext.text());
                int abweichend = 0;
                for (List<String> z : x.csv.zeilen()) {
                    if (z.size() != x.csv.spalten()) {
                        abweichend++;
                    }
                }
                if (abweichend > 0) {
                    x.warnungen.add("CSV: " + abweichend + " Zeilen mit weniger als " + x.csv.spalten() + " Feldern");
                }
            }
            case XML -> {
                x.xml = XmlDokument.lesen(x.klartext.text());
                if (!x.xml.wohlgeformt()) {
                    x.warnungen.add("XML nicht wohlgeformt: " + x.xml.fehlerText());
                }
            }
            default -> {
            }
        }
    }

    // ------------------------------------------------------------------ HTML

    /** Titel und Sprache einer HTML-Seite; geladen wird dabei nichts. */
    private static void htmlKopf(Dokumentdaten x) {
        StringBuilder titel = new StringBuilder();
        boolean[] imTitel = {false};
        HTMLEditorKit.ParserCallback cb = new HTMLEditorKit.ParserCallback() {
            @Override
            public void handleStartTag(HTML.Tag t, MutableAttributeSet a, int pos) {
                if (t == HTML.Tag.TITLE) {
                    imTitel[0] = true;
                }
                if (t == HTML.Tag.HTML && a.getAttribute(HTML.Attribute.LANG) != null) {
                    x.htmlSprache = String.valueOf(a.getAttribute(HTML.Attribute.LANG));
                }
            }

            @Override
            public void handleEndTag(HTML.Tag t, int pos) {
                if (t == HTML.Tag.TITLE) {
                    imTitel[0] = false;
                }
            }

            @Override
            public void handleText(char[] data, int pos) {
                if (imTitel[0]) {
                    titel.append(data);
                }
            }
        };
        try {
            new ParserDelegator().parse(new StringReader(x.text()), cb, true);
        } catch (Exception e) {
            x.warnungen.add("HTML nicht ganz lesbar: " + e.getMessage());
        }
        x.htmlTitel = titel.toString().strip().isEmpty() ? null : titel.toString().strip();
    }

    /** Für Anzeigen: {@code Locale}-feste Kleinschreibung. */
    static String klein(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT);
    }
}
