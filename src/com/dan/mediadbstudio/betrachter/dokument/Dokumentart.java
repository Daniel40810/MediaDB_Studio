package com.dan.mediadbstudio.betrachter.dokument;

import java.util.Locale;

/**
 * Wie der Betrachter ein Dokument zeigt (nach {@code Dokumentart} aus ORD_Studio, ohne GPX – eine
 * Spur ist hier XML). Die Art folgt dem Format, das die ORDX-Engine erkennt; ohne Format (Text mit
 * Endung .pdf) entscheidet der MIME-Typ, den die Engine aus dem Inhalt liest – nicht die Endung.
 */
public enum Dokumentart {
    TEXT("Text"),
    CSV("CSV"),
    HTML("HTML"),
    RTF("RTF"),
    XML("XML"),
    PDF("PDF");

    private final String text;

    Dokumentart(String text) {
        this.text = text;
    }

    public String text() {
        return text;
    }

    /** Hat die Art einen Zeichensatz (alles außer PDF)? */
    public boolean textbasiert() {
        return this != PDF;
    }

    /**
     * @param format Format der Engine (TXT, CSV, HTML, RTF, XML, GPX, PDF) oder {@code null}
     * @param mime   MIME-Typ der Engine oder {@code null}
     * @param daten  Inhalt (für die Signatur, wenn beides fehlt)
     */
    public static Dokumentart von(String format, String mime, byte[] daten) {
        if (format != null) {
            switch (format.toUpperCase(Locale.ROOT)) {
                case "CSV":
                    return CSV;
                case "HTML", "HTM":
                    return HTML;
                case "RTF":
                    return RTF;
                case "XML", "GPX":
                    return XML;
                case "PDF":
                    return PDF;
                default:
                    return TEXT;
            }
        }
        if (mime != null) {
            String m = mime.toLowerCase(Locale.ROOT);
            if (m.equals("application/pdf")) {
                return PDF;
            }
            if (m.endsWith("/xml") || m.endsWith("+xml")) {
                return XML;
            }
            if (m.equals("text/html")) {
                return HTML;
            }
            if (m.contains("rtf")) {
                return RTF;
            }
            if (m.equals("text/csv")) {
                return CSV;
            }
        }
        if (daten != null && daten.length >= 5 && daten[0] == '%' && daten[1] == 'P' && daten[2] == 'D'
                && daten[3] == 'F' && daten[4] == '-') {
            return PDF;
        }
        return TEXT;
    }
}
