package com.dan.mediadbstudio.betrachter.dokument;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Wonach eine Ansicht sucht: eine Zeichenfolge aus dem Suchfeld (Strg+F) oder seit H2 die Fundworte der
 * Volltextsuche – ganze Wörter, so wie Oracle Text sie im Dokument markiert hat. Groß und klein ist gleich.
 */
public final class Suchmuster {

    private static final Suchmuster LEER = new Suchmuster("", List.of(), null);
    /** Zwischen den Wörtern einer Folge darf stehen, was kein Buchstabe und keine Ziffer ist, auch ein Zeilenwechsel. */
    private static final String LUECKE = "[^\\p{L}\\p{N}]+";

    private final String text;
    private final List<String> worte;
    private final Pattern regel;

    private Suchmuster(String text, List<String> worte, Pattern regel) {
        this.text = text;
        this.worte = worte;
        this.regel = regel;
    }

    /** Eine Zeichenfolge, auch mitten im Wort. */
    public static Suchmuster text(String s) {
        return s == null || s.isEmpty() ? LEER : new Suchmuster(s, List.of(), null);
    }

    /** Ganze Wörter und Folgen von Wörtern. */
    public static Suchmuster worte(List<String> l) {
        String r = l.stream().sorted(Comparator.comparingInt(String::length).reversed()).map(Suchmuster::regel)
                .filter(x -> !x.isEmpty()).distinct().collect(Collectors.joining("|"));
        if (r.isEmpty()) {
            return LEER;
        }
        return new Suchmuster(String.join(", ", l), List.copyOf(l), Pattern.compile("(?<![\\p{L}\\p{N}])(?:" + r
                + ")(?![\\p{L}\\p{N}])", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE));
    }

    private static String regel(String wort) {
        StringBuilder b = new StringBuilder();
        for (String t : wort.split(LUECKE)) {
            if (!t.isEmpty()) {
                b.append(b.length() == 0 ? "" : LUECKE).append(Pattern.quote(t));
            }
        }
        return b.toString();
    }

    public boolean leer() {
        return text.isEmpty();
    }

    /** Fundworte der Volltextsuche statt einer Zeichenfolge? */
    public boolean mitWorten() {
        return regel != null;
    }

    public String text() {
        return text;
    }

    public List<String> worte() {
        return worte;
    }

    /** Alle Fundstellen {@code [anfang, ende)}, nicht überlappend. */
    public List<int[]> finden(String s) {
        if (regel == null) {
            return Treffer.finden(s, text);
        }
        List<int[]> l = new ArrayList<>();
        Matcher m = s == null ? null : regel.matcher(s);
        while (m != null && m.find()) {
            l.add(new int[] {m.start(), m.end()});
        }
        return l;
    }

    public boolean trifft(String s) {
        return regel == null ? Treffer.enthaelt(s, text) : s != null && regel.matcher(s).find();
    }
}
