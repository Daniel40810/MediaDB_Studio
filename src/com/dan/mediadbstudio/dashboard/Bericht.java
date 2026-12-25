package com.dan.mediadbstudio.dashboard;

import com.dan.mediadbstudio.dashboard.DashboardDienst.Abgleichstand;
import com.dan.mediadbstudio.dashboard.DashboardDienst.Bereich;
import com.dan.mediadbstudio.dashboard.DashboardDienst.Fassung;
import com.dan.mediadbstudio.dashboard.DashboardDienst.Formatzahl;
import com.dan.mediadbstudio.dashboard.DashboardDienst.Lauf;
import com.dan.mediadbstudio.dashboard.DashboardDienst.Offen;
import com.dan.mediadbstudio.dashboard.DashboardDienst.Quelle;
import com.dan.mediadbstudio.dashboard.DashboardDienst.Stand;
import com.dan.mediadbstudio.dashboard.DashboardDienst.Tabelle;
import com.dan.mediadbstudio.eigenschaften.Eigenschaften;
import java.util.List;
import java.util.Map;

/**
 * Der Bericht „Stand des Bestands“ (Entscheidung 21 zu Stufe F): was das Dashboard zeigt, als Markdown – zum Ablegen
 * neben den Protokollen oder zum Weitergeben. Er enthält nur, was gelesen wurde; was fehlt, nennt er.
 */
final class Bericht {

    /** So viele Läufe und offene Zeilen nennt der Bericht. */
    static final int LAEUFE = 10;
    static final int OFFENE = 50;

    private Bericht() {
    }

    /**
     * @param wer    die Verbindung, etwa {@code MEDIADB@PDBORCL · 21.3.0.0.0}
     * @param studio die Version des Studios
     */
    static String text(String wer, String studio, Stand s) {
        StringBuilder t = new StringBuilder();
        t.append("# Stand des Bestands\n\n");
        t.append(wer).append(" · gelesen am ").append(s.gelesenUm().format(Zahlen.TAG)).append(" um ").append(
                s.gelesenUm().format(Zahlen.UHR)).append(" · MediaDB_Studio ").append(studio).append(" · Schema ").append(
                        s.schemaVersion()).append(" (").append(s.schemaStand()).append(")").append(s.ordx() == null
                                ? " · ohne ORDX" : " · ORDX " + s.ordx()).append("\n\n");
        bestand(t, s);
        speicher(t, s);
        laeufe(t, s);
        zustand(t, s);
        if (!s.probleme().isEmpty()) {
            t.append("## Nicht gelesen\n\n");
            for (Map.Entry<String, String> e : s.probleme().entrySet()) {
                t.append("- `mdb_dashboard.").append(e.getKey()).append("`: ").append(z(e.getValue())).append('\n');
            }
            t.append('\n');
        }
        return t.toString();
    }

    private static void bestand(StringBuilder t, Stand s) {
        t.append("## Bestand\n\n");
        t.append(Zahlen.mit(s.medien(), "Medium", "Medien")).append(" (").append(BestandAnsicht.artenText(s)).append(
                ") mit ").append(Zahlen.mit(s.fassungen(), "Fassung", "Fassungen")).append(" und ").append(Zahlen.mit(
                        s.marken(), "Marke", "Marken")).append(". Größe aller Fassungen: ").append(Zahlen.groesse(
                                s.bytes())).append(s.laufzeitMs() == 0 ? "" : "; Laufzeit: " + Zahlen.laufzeit(s
                                        .laufzeitMs())).append(".\n\n");
        t.append("| Mediatabelle | Titel | Medien | mit Textdatei | Fassungen | Marken | Größe | zuletzt angelegt |\n"
                + "|---|---|---:|---:|---:|---:|---:|---|\n");
        for (Tabelle x : s.tabellen()) {
            t.append("| ").append(x.name()).append(" | ").append(z(x.titel())).append(" | ");
            if (x.angelegt()) {
                t.append(Zahlen.zahl(x.medien())).append(" | ").append(Zahlen.zahl(x.mitText())).append(" | ").append(
                        Zahlen.zahl(x.fassungen())).append(" | ").append(Zahlen.zahl(x.marken())).append(" | ").append(
                                Zahlen.groesse(x.bytes())).append(" | ").append(Zahlen.zeit(x.zuletzt())).append(" |\n");
            } else {
                t.append("Entwurf | | | | | |\n");
            }
        }
        t.append("\n| Speicherart | Fassungen | Größe |\n|---|---:|---:|\n");
        for (String a : DashboardDienst.SPEICHERARTEN) {
            t.append("| ").append(DashboardDienst.speicherText(a)).append(" (").append(a).append(") | ").append(
                    Zahlen.zahl(s.fassungen(a))).append(" | ").append(s.bytes(a) == 0 ? "–" : Zahlen.groesse(s.bytes(a)))
                    .append(" |\n");
        }
        if (!s.formate().isEmpty()) {
            t.append("\n| Mediatabelle | Art | Format | Fassungen | Größe |\n|---|---|---|---:|---:|\n");
            for (Formatzahl f : s.formate()) {
                t.append("| ").append(f.tabelle()).append(" | ").append(f.art() == null ? "" : Eigenschaften.artText(f
                        .art())).append(" | ").append(f.format() == null ? "nicht gelesen" : z(f.format())).append(" | ")
                        .append(Zahlen.zahl(f.fassungen())).append(" | ").append(f.bytes() == 0 ? "–" : Zahlen.groesse(f
                                .bytes())).append(" |\n");
            }
        }
        t.append('\n');
    }

    private static void speicher(StringBuilder t, Stand s) {
        t.append("## Speicher\n\n");
        t.append("Das Schema belegt ").append(Zahlen.groesse(s.belegt())).append(" (").append(SpeicherAnsicht.tablespaces(
                s.tablespaces())).append(").\n\n");
        t.append("| Teil | belegt | Anteil |\n|---|---:|---:|\n");
        for (String teil : SpeicherAnsicht.TEILE) {
            long b = s.platz(null, teil);
            if (b > 0) {
                t.append("| ").append(DashboardDienst.teilText(teil)).append(" | ").append(Zahlen.groesse(b)).append(" | ")
                        .append(Zahlen.prozent(b, s.belegt())).append(" |\n");
            }
        }
        t.append("\nEingelagert sind ").append(Zahlen.mit(s.fassungen(DashboardDienst.BLOB), "Fassung", "Fassungen"))
                .append(" mit ").append(Zahlen.groesse(s.bytes(DashboardDienst.BLOB))).append(".\n\n");
        t.append("| Quelle | Art | Verweise | Dateien | Größe | Textdateien | Ordner | erreichbar |\n"
                + "|---|---|---:|---:|---:|---:|---|---|\n");
        for (Quelle q : s.quellen()) {
            t.append("| ").append(q.name()).append(" | ").append("SCHREIBEN".equals(q.art()) ? "schreiben" : "lesen")
                    .append(" | ").append(Zahlen.zahl(q.verweise())).append(" | ").append(Zahlen.zahl(q.dateien())).append(
                            " | ").append(q.bytes() == 0 ? "–" : Zahlen.groesse(q.bytes())).append(" | ").append(Zahlen
                                    .zahl(q.texte())).append(" | ").append(q.pfad() == null ? "–" : "`" + q.pfad() + "`")
                    .append(" | ").append(q.ok() ? "ja" : "nein").append(" |\n");
        }
        fassungen(t, "Die größten Fassungen", s.groesste(), s.groesste().size());
        if (!s.doppelte().isEmpty()) {
            t.append("\nMehrfach da: ").append(Zahlen.mit(s.doppelteStellen(), "Stelle", "Stellen")).append(
                    " über den ersten hinaus, ").append(Zahlen.groesse(s.doppelteBytes())).append(".\n");
            fassungen(t, "Inhalte, die mehrfach daliegen", s.doppelte(), OFFENE);
        }
        t.append('\n');
    }

    private static void fassungen(StringBuilder t, String titel, List<Fassung> l, int hoechstens) {
        if (l.isEmpty()) {
            return;
        }
        t.append("\n").append(titel).append(":\n\n| Mediatabelle | Medium | Titel | Fassung | Speicherart | Ort | Größe |\n"
                + "|---|---|---|---|---|---|---:|\n");
        for (Fassung f : l.subList(0, Math.min(hoechstens, l.size()))) {
            t.append("| ").append(f.tabelle()).append(" | ").append(z(f.kennung())).append(" | ").append(z(f.titel()))
                    .append(" | ").append(z(f.bezeichnung())).append(" | ").append(DashboardDienst.speicherEine(f
                            .speicherart())).append(" | ").append(z(f.ort())).append(" | ").append(Zahlen.groesse(f
                                    .bytes())).append(" |\n");
        }
        if (l.size() > hoechstens) {
            t.append("\n… und ").append(l.size() - hoechstens).append(" weitere.\n");
        }
    }

    private static void laeufe(StringBuilder t, Stand s) {
        t.append("## Läufe\n\n");
        if (s.laeufe().isEmpty()) {
            t.append("Noch kein Lauf.\n\n");
            return;
        }
        t.append(Zahlen.mit(s.laeufeAlle(), "Lauf", "Läufe")).append(" in den Protokollen, ").append(s.laeufe(
                Lauf::mitFehler)).append(" mit Fehlern").append(s.laeufeAlle() > s.laeufe().size() ? " unter den letzten "
                        + s.laeufe().size() : "").append(".");
        if (s.laeufe().size() > LAEUFE) {
            t.append(" Die letzten zehn:");
        }
        t.append("\n\n| wann | Lauf | Mediatabelle | Was | Dauer | Ergebnis |\n|---|---|---|---|---:|---|\n");
        for (Lauf l : s.laeufe().subList(0, Math.min(LAEUFE, s.laeufe().size()))) {
            t.append("| ").append(Zahlen.zeit(l.beginn())).append(" | ").append(DashboardDienst.laufText(l.was())).append(
                    " | ").append(l.tabelle()).append(" | ").append(z(LaeufeAnsicht.gegenstand(l))).append(" | ").append(
                            Zahlen.dauer(l.dauerMs())).append(" | ").append(LaeufeAnsicht.ergebnis(l)).append(" |\n");
        }
        t.append('\n');
    }

    private static void zustand(StringBuilder t, Stand s) {
        t.append("## Zustand\n\n");
        t.append("| Bereich | in Ordnung | von | zuletzt | was es ist |\n|---|---:|---:|---|---|\n");
        for (Bereich b : Bereich.values()) {
            if (s.gesamt(b) > 0) {
                t.append("| ").append(b.titel()).append(" | ").append(Zahlen.zahl(s.gut(b))).append(" | ").append(Zahlen
                        .zahl(s.gesamt(b))).append(" | ").append(s.zuletzt(b) == null ? "" : Zahlen.zeit(s.zuletzt(b)))
                        .append(" | ").append(b.inhalt()).append(" |\n");
            }
        }
        if (!s.abgleiche().isEmpty()) {
            t.append("\n| Mediatabelle | Quelle | letzter Abgleich | Dateien im Ordner | Befund |\n|---|---|---|---:|---|\n");
            for (Abgleichstand a : s.abgleiche()) {
                t.append("| ").append(a.tabelle()).append(" | ").append(a.quelle()).append(" | ").append(a.id() == null
                        ? "noch keiner" : Zahlen.zeit(a.ende())).append(" | ").append(a.dateien() == null ? "–" : Zahlen
                                .zahl(a.dateien())).append(" | ").append(a.id() == null ? "" : DashboardDienst.befunde(a
                                        .neu(), a.geaendert(), a.fehlt())).append(" |\n");
            }
        }
        if (s.offen().isEmpty()) {
            t.append(s.problem("offen") == null ? "\nNichts ist offen.\n\n" : "\n");
            return;
        }
        t.append("\nOffen (").append(Zahlen.zahl(s.offenAlle())).append("):\n\n| Bereich | Mediatabelle | Was | Warum |\n"
                + "|---|---|---|---|\n");
        for (Offen o : s.offen().subList(0, Math.min(OFFENE, s.offen().size()))) {
            t.append("| ").append(o.bereich().titel()).append(" | ").append(z(o.tabelle())).append(" | ").append(z(o
                    .gegenstand())).append(" | ").append(z(o.text())).append(" |\n");
        }
        if (s.offenAlle() > OFFENE) {
            t.append("\n… und ").append(Zahlen.zahl(s.offenAlle() - OFFENE)).append(" weitere.\n");
        }
        t.append('\n');
    }

    /** Ein Wert für eine Tabellenzelle: ohne Zeilenwechsel, der senkrechte Strich maskiert. */
    static String z(String s) {
        return s == null ? "" : s.replace("\r", " ").replace("\n", " ").replace("|", "\\|");
    }
}
