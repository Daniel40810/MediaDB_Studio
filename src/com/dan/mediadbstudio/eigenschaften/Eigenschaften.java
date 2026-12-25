package com.dan.mediadbstudio.eigenschaften;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Die Eigenschaften einer Fassung: die Antwort von ORDX, wie sie als JSON an der Fassung steht, lesbar gemacht.
 *
 * <p>Die Antwort ist ein flaches Objekt – {@code {"status":"OK","art":"VIDEO","format":"MP4","breite":1920,…}} –
 * mit einer Liste {@code befunde}. {@code status} ist OK, WARNUNG (gelesen, mit Befunden) oder FEHLER; was ORDX
 * nicht lesen konnte, hat dazu einen {@code fehlertext}. Die Klasse ändert nichts und wirft nicht: Ein Text, der kein JSON ist, ergibt Eigenschaften
 * ohne Werte, die das sagen.</p>
 */
public final class Eigenschaften {

    /** Keine Eigenschaften: Die Fassung ist noch nicht gelesen. */
    public static final Eigenschaften KEINE = new Eigenschaften(null, Collections.emptyMap(), null);

    private final String json;
    private final Map<String, Object> werte;
    private final String kaputt;

    private Eigenschaften(String json, Map<String, Object> werte, String kaputt) {
        this.json = json;
        this.werte = werte;
        this.kaputt = kaputt;
    }

    /** Liest ein JSON-Objekt; {@code null} oder leer ergibt {@link #KEINE}. */
    public static Eigenschaften aus(String json) {
        if (json == null || json.isBlank()) {
            return KEINE;
        }
        try {
            Leser l = new Leser(json);
            Object o = l.wert();
            l.ende();
            if (o instanceof Map<?, ?> m) {
                Map<String, Object> w = new LinkedHashMap<>();
                for (Map.Entry<?, ?> e : m.entrySet()) {
                    w.put(String.valueOf(e.getKey()), e.getValue());
                }
                return new Eigenschaften(json, Collections.unmodifiableMap(w), null);
            }
            return new Eigenschaften(json, Collections.emptyMap(), "Die Eigenschaften sind kein JSON-Objekt.");
        } catch (RuntimeException x) {
            return new Eigenschaften(json, Collections.emptyMap(), "Die Eigenschaften sind kein JSON: " + x.getMessage());
        }
    }

    /** Der Text, wie er an der Fassung steht; {@code null} bei {@link #KEINE}. */
    public String json() {
        return json;
    }

    /** Noch nicht gelesen? */
    public boolean leer() {
        return json == null;
    }

    /**
     * Hat ORDX die Datei erkannt? Das gilt beim Status OK und bei WARNUNG – eine Warnung ist etwa eine Endung, die
     * nicht zum Inhalt passt; sie steht dann bei den Befunden.
     */
    public boolean ok() {
        String s = text("status");
        return "OK".equals(s) || "WARNUNG".equals(s);
    }

    /** Alle Werte in der Reihenfolge der Antwort. */
    public Map<String, Object> werte() {
        return werte;
    }

    public String text(String schluessel) {
        Object o = werte.get(schluessel);
        return o == null ? null : o instanceof BigDecimal b ? b.stripTrailingZeros().toPlainString() : String.valueOf(o);
    }

    public Long zahl(String schluessel) {
        Object o = werte.get(schluessel);
        if (o instanceof BigDecimal b) {
            return b.longValue();
        }
        return null;
    }

    public Boolean ja(String schluessel) {
        Object o = werte.get(schluessel);
        return o instanceof Boolean b ? b : null;
    }

    /** BILD, VIDEO, AUDIO oder DOKUMENT; {@code null}, wenn ORDX die Datei nicht erkannt hat. */
    public String art() {
        return text("art");
    }

    public String format() {
        return text("format");
    }

    public Long breite() {
        return zahl("breite");
    }

    public Long hoehe() {
        return zahl("hoehe");
    }

    public Long dauerMs() {
        return zahl("dauer_ms");
    }

    /** Warum ORDX die Datei nicht lesen konnte; {@code null}, wenn es sie gelesen hat oder noch nichts da ist. */
    public String hinweis() {
        if (kaputt != null) {
            return kaputt;
        }
        if (leer() || ok()) {
            return null;
        }
        String t = text("fehlertext");
        return t != null ? t : "ORDX meldet den Status " + text("status") + ".";
    }

    /** Die Art in den Worten des Studios: Bild, Film, Ton, Dokument. */
    public static String artText(String art) {
        switch (art == null ? "" : art) {
            case "BILD":
                return "Bild";
            case "VIDEO":
                return "Film";
            case "AUDIO":
                return "Ton";
            case "DOKUMENT":
                return "Dokument";
            default:
                return art == null ? "" : art;
        }
    }

    /**
     * Das Wichtigste in einer Zeile: „1920 × 1080 · 1:03 · MP4“, „640 × 360 · JFIF“, „0:03 · WAVE“ – leer, wenn
     * nichts gelesen ist, „nicht lesbar“, wenn ORDX die Datei nicht erkannt hat.
     */
    public String kurz() {
        if (leer()) {
            return "";
        }
        if (!ok()) {
            return "nicht lesbar";
        }
        List<String> t = new ArrayList<>();
        if (breite() != null && hoehe() != null) {
            t.add(breite() + " × " + hoehe());
        }
        if (dauerMs() != null) {
            t.add(dauer(dauerMs()));
        }
        Long seiten = zahl("seiten");
        if (seiten != null && seiten > 0) {
            t.add(seiten + (seiten == 1 ? " Seite" : " Seiten"));
        }
        if (format() != null) {
            t.add(format());
        }
        return String.join(" · ", t);
    }

    /**
     * Die Eigenschaften als Zeilen für ein Detailblatt: je Zeile Titel und Text. Leer, wenn nichts gelesen ist.
     */
    public List<String[]> zeilen() {
        List<String[]> z = new ArrayList<>();
        if (leer()) {
            return z;
        }
        if (!ok()) {
            z.add(new String[] {"Nicht lesbar", hinweis()});
            String erkannt = text("erkannt");
            if (erkannt != null) {
                z.add(new String[] {"Erkannt als", erkannt});
            }
            return z;
        }
        String art = art();
        z.add(new String[] {"Format", verbinde(artText(art), format(), text("mime"))});
        if (breite() != null && hoehe() != null) {
            String rate = text("bildrate_genau") != null ? text("bildrate_genau") : text("bildrate");
            Long bilder = zahl("einzelbilder");
            z.add(new String[] {"Bild", verbinde(breite() + " × " + hoehe() + " Punkte", rate == null ? null
                    : rate.replace('.', ',') + " Bilder/s", text("kompression"), text("inhaltsformat"),
                    zahl("farbtiefe") == null ? null : zahl("farbtiefe") + " Bit", "BILD".equals(art) && bilder != null
                    && bilder > 1 ? bilder + " Einzelbilder" : null)});
        }
        if (dauerMs() != null) {
            Long bitrate = zahl("bitrate");
            z.add(new String[] {"Dauer", verbinde(dauer(dauerMs()), bitrate == null || bitrate <= 0 ? null
                    : String.format(Locale.GERMANY, "%,d kbit/s", Math.round(bitrate / 1000.0)))});
        }
        if ("VIDEO".equals(art)) {
            Boolean ton = ja("ton");
            if (ton != null) {
                z.add(new String[] {"Ton", ton ? verbinde(text("ton_kompression"), khz(zahl("ton_abtastrate")),
                        kanaele(zahl("ton_kanaele")), zahl("ton_bits") == null ? null : zahl("ton_bits") + " Bit")
                        : "ohne Ton"});
            }
        } else if ("AUDIO".equals(art)) {
            z.add(new String[] {"Ton", verbinde(text("kompression"), khz(zahl("abtastrate")), kanaele(zahl("kanaele")),
                    zahl("bits") == null ? null : zahl("bits") + " Bit")});
        } else if ("DOKUMENT".equals(art)) {
            Long seiten = zahl("seiten");
            String d = verbinde(seiten == null || seiten <= 0 ? null : seiten + (seiten == 1 ? " Seite" : " Seiten"),
                    text("zeichensatz"));
            if (!d.isEmpty()) {
                z.add(new String[] {"Dokument", d});
            }
        }
        List<String> dabei = new ArrayList<>();
        for (String[] k : new String[][] {{"exif", "EXIF"}, {"xmp", "XMP"}, {"gps", "GPS"}}) {
            if (Boolean.TRUE.equals(ja(k[0]))) {
                dabei.add(k[1]);
            }
        }
        if (text("metadaten") != null) {
            dabei.add(text("metadaten"));
        }
        if (!dabei.isEmpty()) {
            z.add(new String[] {"Metadaten", String.join(" · ", dabei)});
        }
        Object befunde = werte.get("befunde");
        if (befunde instanceof List<?> l && !l.isEmpty()) {
            List<String> b = new ArrayList<>();
            for (Object o : l) {
                if (o instanceof Map<?, ?> m && m.get("text") != null) {
                    b.add(String.valueOf(m.get("text")));
                } else if (o != null) {
                    b.add(String.valueOf(o));
                }
            }
            if (!b.isEmpty()) {
                z.add(new String[] {"Befunde", String.join(" · ", b)});
            }
        }
        return z;
    }

    private static String verbinde(String... teile) {
        List<String> t = new ArrayList<>();
        for (String s : teile) {
            if (s != null && !s.isBlank()) {
                t.add(s);
            }
        }
        return String.join(" · ", t);
    }

    private static String khz(Long hz) {
        if (hz == null || hz <= 0) {
            return null;
        }
        return (hz % 1000 == 0 ? String.valueOf(hz / 1000) : String.format(Locale.GERMANY, "%.1f", hz / 1000.0))
                + " kHz";
    }

    private static String kanaele(Long n) {
        return n == null || n <= 0 ? null : n == 1 ? "1 Kanal" : n + " Kanäle";
    }

    /** Millisekunden als „1:03“ oder „1:02:03“ – auf Sekunden gerundet, wie die Bibliothek die Dauer zeigt. */
    public static String dauer(long ms) {
        long s = Math.round(Math.max(0, ms) / 1000.0);
        return s >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s % 3600 / 60, s % 60)
                : String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    @Override
    public String toString() {
        return leer() ? "keine Eigenschaften" : kurz();
    }

    // ================================================================ JSON lesen

    /** Ein kleiner Leser für JSON: Objekt, Liste, Text, Zahl, wahr/falsch, null. */
    private static final class Leser {

        private final String s;
        private int i;

        Leser(String s) {
            this.s = s;
        }

        void ende() {
            leer();
            if (i < s.length()) {
                throw new IllegalArgumentException("Zeichen nach dem Ende an Stelle " + i);
            }
        }

        private void leer() {
            while (i < s.length() && Character.isWhitespace(s.charAt(i))) {
                i++;
            }
        }

        Object wert() {
            leer();
            if (i >= s.length()) {
                throw new IllegalArgumentException("unerwartetes Ende");
            }
            char c = s.charAt(i);
            switch (c) {
                case '{':
                    return objekt();
                case '[':
                    return liste();
                case '"':
                    return zeichenkette();
                case 't':
                    wort("true");
                    return Boolean.TRUE;
                case 'f':
                    wort("false");
                    return Boolean.FALSE;
                case 'n':
                    wort("null");
                    return null;
                default:
                    return zahl();
            }
        }

        private void wort(String w) {
            if (!s.startsWith(w, i)) {
                throw new IllegalArgumentException("unbekanntes Wort an Stelle " + i);
            }
            i += w.length();
        }

        private Map<String, Object> objekt() {
            Map<String, Object> m = new LinkedHashMap<>();
            i++;
            leer();
            if (i < s.length() && s.charAt(i) == '}') {
                i++;
                return m;
            }
            while (true) {
                leer();
                if (i >= s.length() || s.charAt(i) != '"') {
                    throw new IllegalArgumentException("Name erwartet an Stelle " + i);
                }
                String k = zeichenkette();
                leer();
                erwarte(':');
                m.put(k, wert());
                leer();
                if (i < s.length() && s.charAt(i) == ',') {
                    i++;
                    continue;
                }
                erwarte('}');
                return m;
            }
        }

        private List<Object> liste() {
            List<Object> l = new ArrayList<>();
            i++;
            leer();
            if (i < s.length() && s.charAt(i) == ']') {
                i++;
                return l;
            }
            while (true) {
                l.add(wert());
                leer();
                if (i < s.length() && s.charAt(i) == ',') {
                    i++;
                    continue;
                }
                erwarte(']');
                return l;
            }
        }

        private void erwarte(char c) {
            if (i >= s.length() || s.charAt(i) != c) {
                throw new IllegalArgumentException("„" + c + "“ erwartet an Stelle " + i);
            }
            i++;
        }

        private String zeichenkette() {
            StringBuilder b = new StringBuilder();
            i++;
            while (i < s.length()) {
                char c = s.charAt(i++);
                if (c == '"') {
                    return b.toString();
                }
                if (c != '\\') {
                    b.append(c);
                    continue;
                }
                if (i >= s.length()) {
                    break;
                }
                char e = s.charAt(i++);
                switch (e) {
                    case 'n':
                        b.append('\n');
                        break;
                    case 't':
                        b.append('\t');
                        break;
                    case 'r':
                        b.append('\r');
                        break;
                    case 'b':
                        b.append('\b');
                        break;
                    case 'f':
                        b.append('\f');
                        break;
                    case 'u':
                        if (i + 4 > s.length()) {
                            throw new IllegalArgumentException("unvollständiges \\u an Stelle " + i);
                        }
                        b.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                        i += 4;
                        break;
                    default:
                        b.append(e);
                        break;
                }
            }
            throw new IllegalArgumentException("Text ohne Ende");
        }

        private BigDecimal zahl() {
            int von = i;
            while (i < s.length() && "+-0123456789.eE".indexOf(s.charAt(i)) >= 0) {
                i++;
            }
            if (i == von) {
                throw new IllegalArgumentException("unerwartetes Zeichen an Stelle " + i);
            }
            return new BigDecimal(s.substring(von, i));
        }
    }
}
