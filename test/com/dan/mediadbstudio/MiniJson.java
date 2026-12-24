package com.dan.mediadbstudio;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Ein kleiner JSON-Leser für die Prüfklassen (liest {@code videos.json}).
 *
 * <p>Objekte werden {@link Map}, Listen {@link List}, Zahlen {@link Double} oder {@link Long},
 * dazu {@link String}, {@link Boolean} und {@code null}.</p>
 */
final class MiniJson {

    private final String s;
    private int i;

    private MiniJson(String s) {
        this.s = s;
    }

    static Object lies(String text) {
        MiniJson j = new MiniJson(text);
        j.leer();
        Object wert = j.wert();
        j.leer();
        if (j.i != j.s.length()) {
            throw j.fehler("Text hinter dem Ende");
        }
        return wert;
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> objekt(Object o) {
        return (Map<String, Object>) o;
    }

    @SuppressWarnings("unchecked")
    static List<Object> liste(Object o) {
        return (List<Object>) o;
    }

    private Object wert() {
        if (i >= s.length()) {
            throw fehler("Wert erwartet");
        }
        char c = s.charAt(i);
        if (c == '{') {
            return objekt();
        } else if (c == '[') {
            return liste();
        } else if (c == '"') {
            return text();
        } else if (s.startsWith("true", i)) {
            i += 4;
            return Boolean.TRUE;
        } else if (s.startsWith("false", i)) {
            i += 5;
            return Boolean.FALSE;
        } else if (s.startsWith("null", i)) {
            i += 4;
            return null;
        }
        return zahl();
    }

    private Map<String, Object> objekt() {
        Map<String, Object> m = new LinkedHashMap<>();
        i++;
        leer();
        if (s.charAt(i) == '}') {
            i++;
            return m;
        }
        while (true) {
            leer();
            String name = text();
            leer();
            erwarte(':');
            leer();
            m.put(name, wert());
            leer();
            if (s.charAt(i) == ',') {
                i++;
            } else {
                erwarte('}');
                return m;
            }
        }
    }

    private List<Object> liste() {
        List<Object> l = new ArrayList<>();
        i++;
        leer();
        if (s.charAt(i) == ']') {
            i++;
            return l;
        }
        while (true) {
            leer();
            l.add(wert());
            leer();
            if (s.charAt(i) == ',') {
                i++;
            } else {
                erwarte(']');
                return l;
            }
        }
    }

    private String text() {
        erwarte('"');
        StringBuilder b = new StringBuilder();
        while (true) {
            char c = s.charAt(i++);
            if (c == '"') {
                return b.toString();
            }
            if (c != '\\') {
                b.append(c);
                continue;
            }
            char e = s.charAt(i++);
            switch (e) {
                case 'n' -> b.append('\n');
                case 't' -> b.append('\t');
                case 'r' -> b.append('\r');
                case 'b' -> b.append('\b');
                case 'f' -> b.append('\f');
                case 'u' -> {
                    b.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                    i += 4;
                }
                default -> b.append(e);
            }
        }
    }

    private Object zahl() {
        int anfang = i;
        while (i < s.length() && "+-0123456789.eE".indexOf(s.charAt(i)) >= 0) {
            i++;
        }
        String z = s.substring(anfang, i);
        if (z.isEmpty()) {
            throw fehler("Wert erwartet");
        }
        if (z.indexOf('.') < 0 && z.indexOf('e') < 0 && z.indexOf('E') < 0) {
            return Long.valueOf(z);
        }
        return Double.valueOf(z);
    }

    private void leer() {
        while (i < s.length() && Character.isWhitespace(s.charAt(i))) {
            i++;
        }
    }

    private void erwarte(char c) {
        if (i >= s.length() || s.charAt(i) != c) {
            throw fehler("'" + c + "' erwartet");
        }
        i++;
    }

    private IllegalArgumentException fehler(String was) {
        return new IllegalArgumentException("JSON, Stelle " + i + ": " + was);
    }
}
