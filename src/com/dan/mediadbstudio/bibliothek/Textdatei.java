package com.dan.mediadbstudio.bibliothek;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Die Textdatei eines Mediums, zerlegt wie das Paket {@code MDB_TEXT} sie liest (docs/KONZEPT.md, „Die
 * Textdatei“): Kopfzeilen {@code NAME: Wert} bis zum ersten Abschnitt, dann Abschnitte {@code == NAME ==} mit
 * freiem Text. Der Abschnitt KAPITEL besteht aus Zeilen {@code 0:42  Titel}.
 *
 * <p>Für das Formular des Editors (Entscheidung 11 zu Stufe C): {@link #lesen} zerlegt, {@link #schreiben} setzt
 * wieder zusammen – in fester Form, mit einer Leerzeile vor jedem Abschnitt. Kopfzeilen ohne Wert und Kapitel
 * ohne Titel werden nicht geschrieben.</p>
 */
public final class Textdatei {

    /** Eine Kopfzeile. */
    public record Kopf(String name, String wert) {
    }

    /** Ein Abschnitt mit seinem Text ohne die Zeile {@code == NAME ==}. */
    public record Teil(String name, String text) {
    }

    /** Eine Zeile des Abschnitts KAPITEL. */
    public record Kapitel(String zeit, String titel) {
    }

    /** Der Abschnitt mit den Kapiteln. */
    public static final String KAPITEL = "KAPITEL";

    private static final Pattern ABSCHNITT = Pattern.compile("^==\\s*(.+?)\\s*==\\s*$");
    private static final Pattern KOPF = Pattern.compile("^\\s*([A-Za-z][A-Za-z0-9_]*)\\s*:(.*)$");
    private static final Pattern ZEILE = Pattern.compile("^\\s*(\\d+:\\d{2}(?::\\d{2})?)\\s+(.*)$");
    private static final Pattern ZEIT = Pattern.compile("\\d+:[0-5]\\d(:[0-5]\\d)?");

    private final List<Kopf> koepfe;
    private final List<Teil> teile;

    public Textdatei(List<Kopf> koepfe, List<Teil> teile) {
        this.koepfe = List.copyOf(koepfe);
        this.teile = List.copyOf(teile);
    }

    public List<Kopf> koepfe() {
        return koepfe;
    }

    public List<Teil> teile() {
        return teile;
    }

    /** Zerlegt einen Text. Was nicht ins Muster passt, wird übergangen – wie in der Datenbank. */
    public static Textdatei lesen(String text) {
        String t = text == null ? "" : text;
        if (t.startsWith("\uFEFF")) {
            t = t.substring(1);
        }
        List<Kopf> koepfe = new ArrayList<>();
        List<Teil> teile = new ArrayList<>();
        String abschnitt = null;
        StringBuilder rumpf = new StringBuilder();
        for (String zeile : t.split("\\r?\\n", -1)) {
            Matcher a = ABSCHNITT.matcher(zeile);
            if (a.matches()) {
                if (abschnitt != null) {
                    teile.add(new Teil(abschnitt, gestutzt(rumpf)));
                }
                abschnitt = a.group(1).toUpperCase(Locale.ROOT);
                rumpf.setLength(0);
            } else if (abschnitt != null) {
                rumpf.append(zeile).append('\n');
            } else {
                Matcher k = KOPF.matcher(zeile);
                if (k.matches()) {
                    koepfe.add(new Kopf(k.group(1).toUpperCase(Locale.ROOT), k.group(2).trim()));
                }
            }
        }
        if (abschnitt != null) {
            teile.add(new Teil(abschnitt, gestutzt(rumpf)));
        }
        return new Textdatei(koepfe, teile);
    }

    private static String gestutzt(StringBuilder b) {
        return b.toString().replaceAll("^(\\s*\\n)+", "").replaceAll("\\s+$", "");
    }

    /** Setzt den Text zusammen; Kopfzeilen ohne Wert bleiben weg. */
    public String schreiben() {
        StringBuilder b = new StringBuilder();
        for (Kopf k : koepfe) {
            if (k.wert() != null && !k.wert().isBlank()) {
                b.append(k.name()).append(": ").append(k.wert().trim().replaceAll("\\s*\\R\\s*", " ")).append('\n');
            }
        }
        for (Teil t : teile) {
            b.append('\n').append("== ").append(t.name()).append(" ==\n");
            if (t.text() != null && !t.text().isBlank()) {
                b.append(t.text().replaceAll("\\s+$", "")).append('\n');
            }
        }
        return b.toString();
    }

    /** Der Wert einer Kopfzeile oder {@code null}. */
    public String kopf(String name) {
        for (Kopf k : koepfe) {
            if (k.name().equalsIgnoreCase(name)) {
                return k.wert();
            }
        }
        return null;
    }

    /** Der Text eines Abschnitts oder {@code null}. */
    public String teil(String name) {
        for (Teil t : teile) {
            if (t.name().equalsIgnoreCase(name)) {
                return t.text();
            }
        }
        return null;
    }

    /** Nennt die Textdatei Dateien (Kopfzeilen DATEI…)? Dann kommen Verweise und Hauptfassung aus ihr. */
    public boolean nenntDateien() {
        for (Kopf k : koepfe) {
            if ((k.name().equals("DATEI") || k.name().startsWith("DATEI_")) && !k.wert().isBlank()) {
                return true;
            }
        }
        return false;
    }

    /** Die Zeilen des Abschnitts KAPITEL; eine Zeile ohne Zeit setzt den Titel davor fort. */
    public List<Kapitel> kapitel() {
        return kapitel(teil(KAPITEL));
    }

    public static List<Kapitel> kapitel(String text) {
        List<Kapitel> l = new ArrayList<>();
        if (text == null) {
            return l;
        }
        for (String zeile : text.split("\\r?\\n")) {
            Matcher m = ZEILE.matcher(zeile);
            if (m.matches()) {
                l.add(new Kapitel(m.group(1), m.group(2).trim()));
            } else if (!zeile.isBlank() && !l.isEmpty()) {
                Kapitel davor = l.remove(l.size() - 1);
                l.add(new Kapitel(davor.zeit(), (davor.titel() + " " + zeile.trim()).trim()));
            }
        }
        return l;
    }

    /** Der Text des Abschnitts KAPITEL aus seinen Zeilen; Zeilen ohne Zeit und ohne Titel bleiben weg. */
    public static String kapiteltext(List<Kapitel> kapitel) {
        StringBuilder b = new StringBuilder();
        for (Kapitel k : kapitel) {
            if (!k.zeit().isBlank() || !k.titel().isBlank()) {
                b.append(k.zeit().trim()).append("  ").append(k.titel().trim()).append('\n');
            }
        }
        return b.toString().replaceAll("\\s+$", "");
    }

    /**
     * Was an der Textdatei nicht stimmt, bevor die Datenbank gefragt wird – oder {@code null}: keine Kopfzeile,
     * eine Kopfzeile doppelt, ein Kapitel ohne gültige Zeit oder ohne Titel.
     */
    public String fehler() {
        boolean wert = false;
        Set<String> namen = new LinkedHashSet<>();
        for (Kopf k : koepfe) {
            if (k.wert() == null || k.wert().isBlank()) {
                continue;
            }
            wert = true;
            if (!namen.add(k.name())) {
                return "Die Kopfzeile " + k.name() + " steht mehrfach da.";
            }
        }
        if (!wert) {
            return "Die Textdatei braucht Kopfzeilen (NAME: Wert), mindestens den Titel.";
        }
        String kap = teil(KAPITEL);
        if (kap != null) {
            for (String zeile : kap.split("\\r?\\n")) {
                if (zeile.isBlank()) {
                    continue;
                }
                // eine Zeile ohne Zeit setzt das Kapitel davor fort; geprüft wird, was wie eine Zeit beginnt
                String[] worte = zeile.trim().split("\\s+", 2);
                if (!worte[0].matches("[\\d:.,]+")) {
                    continue;
                }
                if (!ZEIT.matcher(worte[0]).matches()) {
                    return "Kapitel „" + zeile.trim() + "“: Die Zeit schreibt sich 0:42 oder 1:02:03.";
                }
                if (worte.length < 2 || worte[1].isBlank()) {
                    return "Kapitel " + worte[0] + " braucht einen Titel.";
                }
            }
        }
        return null;
    }
}
