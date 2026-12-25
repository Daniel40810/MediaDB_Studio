package com.dan.mediadbstudio.dashboard;

import com.dan.mediadbstudio.dashboard.DashboardDienst.Abgleichstand;
import com.dan.mediadbstudio.dashboard.DashboardDienst.Fassung;
import com.dan.mediadbstudio.dashboard.DashboardDienst.Quelle;
import com.dan.mediadbstudio.dashboard.DashboardDienst.Stand;
import com.dan.mediadbstudio.dashboard.DashboardDienst.Tabelle;
import com.dan.mediadbstudio.dashboard.DashboardDienst.Tablespace;
import com.dan.mediadbstudio.oberflaeche.Glyphe;
import com.dan.mediadbstudio.oberflaeche.Kennzahl;
import com.dan.mediadbstudio.oberflaeche.Look;
import java.util.ArrayList;
import java.util.List;
import java.util.function.ToLongFunction;
import javax.swing.BorderFactory;

/**
 * Reiter „Speicher“: wie viel das Schema belegt und wofür, wie viel in den Ordnern der Quellen liegt, die größten
 * Fassungen und die Inhalte, die mehrfach daliegen. Was in einem Ordner sonst noch liegt, weiß die Datenbank nur vom
 * letzten Abgleich.
 */
final class SpeicherAnsicht extends Blatt {

    private static final long serialVersionUID = 1L;
    static final List<String> TEILE = List.of("INHALT", "TEXT", "SUCHE", "ZEILEN", "KATALOG", "UEBRIGE");

    private final Kennzahl belegt = new Kennzahl(Glyphe.DASHBOARD, "Belegt");
    private final Kennzahl drinnen = new Kennzahl(Glyphe.LADEN, "Eingelagert");
    private final Kennzahl draussen = new Kennzahl(Glyphe.BAUM, "In Ordnern");
    private final Kennzahl volltext = new Kennzahl(Glyphe.SUCHE, "Volltext");
    private final Kennzahl doppelt = new Kennzahl(Glyphe.DETAIL, "Doppelt");
    private final Querbalken teile = new Querbalken();
    private final Textzeile teileSatz = satz(" ");
    private final Querbalken jeTabelle = new Querbalken();
    private final Textzeile jeTabelleTitel = satz("Je Mediatabelle:");
    private final Querbalken ordner = new Querbalken();
    private final Textzeile ordnerSatz = satz(" ");
    private final Tafel<Fassung> groesste;
    private final Tafel<Fassung> doppelte;
    private final Abteil doppeltAbteil;
    private transient Stand stand;

    SpeicherAnsicht(DashboardModul.Ziele ziele) {
        karte(belegt, null, null);
        karte(drinnen, "Abgleich › Umlagern: eingelagerte Fassungen", () -> ziele.umlagern(tabelleMit(
                DashboardDienst.BLOB), DashboardDienst.BLOB));
        karte(draussen, "Abgleich › Umlagern: Verweise", () -> ziele.umlagern(tabelleMit(DashboardDienst.BFILE),
                DashboardDienst.BFILE));
        karte(volltext, "Die Suche öffnen – dort steht der Stand der Indizes", () -> ziele.modul("suche"));
        karte(doppelt, null, null);

        teile.mitPunkt(true);
        teile.leertext("Nicht gelesen");
        jeTabelle.mitPunkt(true);
        jeTabelle.beiKlick(z -> ziele.bibliothek(z.schluessel(), null));
        jeTabelleTitel.setBorder(BorderFactory.createEmptyBorder(8, 0, 2, 0));
        Saeule links = new Saeule(2, teileSatz, teile, jeTabelleTitel, jeTabelle);
        ordner.leertext("Keine Quellen");
        ordner.beiKlick(z -> ziele.abgleich(tabelleZu(z.schluessel()), z.schluessel()));
        Saeule rechts = new Saeule(2, ordnerSatz, ordner);
        zeile(new Paar(abteil("Platz in der Datenbank", links), abteil("Platz in den Ordnern", rechts), 0.5));

        groesste = tafel(false);
        groesste.setToolTipText("Doppelklick: das Medium in der Bibliothek zeigen");
        groesste.beiDoppelklick(f -> ziele.bibliothek(f.tabelle(), f.mediumId()));
        zeile(abteil("Die größten Fassungen", groesste));
        doppelte = tafel(true);
        doppelte.setToolTipText("Fassungen mit gleicher SHA-256 an verschiedenen Stellen. Doppelklick: das Medium in der"
                + " Bibliothek zeigen");
        doppelte.beiDoppelklick(f -> ziele.bibliothek(f.tabelle(), f.mediumId()));
        doppeltAbteil = abteil("Inhalte, die mehrfach daliegen", doppelte);
        zeile(doppeltAbteil);
        leeren();
    }

    private Tafel<Fassung> tafel(boolean mitSha) {
        List<Tafel.Spalte<Fassung>> s = new ArrayList<>(List.of(
                new Tafel.Spalte<Fassung>("Mediatabelle", 130, Fassung::tabelle),
                new Tafel.Spalte<Fassung>("Medium", 260, f -> f.kennung() + " · " + f.titel()),
                new Tafel.Spalte<Fassung>("Fassung", 110, Fassung::bezeichnung),
                new Tafel.Spalte<Fassung>("Speicherart", 110, f -> DashboardDienst.speicherEine(f.speicherart())).punkt(
                        f -> Farben.speicherart(f.speicherart())),
                new Tafel.Spalte<Fassung>("Ort", 280, Fassung::ort),
                new Tafel.Spalte<Fassung>("Größe", 90, f -> Zahlen.groesse(f.bytes())).zahl(Fassung::bytes)));
        s.add(mitSha ? new Tafel.Spalte<Fassung>("SHA-256", 110, f -> f.sha256().substring(0, Math.min(12, f.sha256()
                .length()))).mono() : new Tafel.Spalte<Fassung>("Anteil", 80, f -> Zahlen.anteil(f.bytes(), stand == null
                        ? 0 : stand.bytes())).zahl(Fassung::bytes));
        return new Tafel<>(s);
    }

    private String tabelleMit(String speicherart) {
        return beste(t -> stand.speicherarten().stream().filter(s -> s.tabelle().equals(t.name()) && s.speicherart()
                .equals(speicherart)).mapToLong(DashboardDienst.Speicherzahl::bytes).sum());
    }

    /** Eine Mediatabelle, der diese Quelle zugeordnet ist; die mit den meisten Verweisen dort. */
    private String tabelleZu(String quelle) {
        return beste(t -> stand.abgleiche().stream().filter(a -> a.tabelle().equals(t.name()) && a.quelle().equals(
                quelle)).mapToLong(a -> 1 + a.verweise()).sum());
    }

    private String beste(ToLongFunction<Tabelle> zahl) {
        String b = null;
        long meiste = 0;
        for (Tabelle t : stand == null ? List.<Tabelle>of() : stand.angelegte()) {
            long n = zahl.applyAsLong(t);
            if (n > meiste) {
                meiste = n;
                b = t.name();
            }
        }
        return b;
    }

    @Override
    void faerben() {
        super.faerben();
        belegt.setzeAkzent(Look.gold());
        drinnen.setzeAkzent(Farben.speicherart(DashboardDienst.BLOB));
        draussen.setzeAkzent(Farben.speicherart(DashboardDienst.BFILE));
        volltext.setzeAkzent(Farben.teil("SUCHE"));
        doppelt.setzeAkzent(Look.primaer());
        if (stand != null) {
            balken();
        }
    }

    void leeren() {
        stand = null;
        for (Kennzahl k : kennzahlen()) {
            k.setzeText("–");
            k.setzeUntertitel(" ");
        }
        teile.setzen(List.of());
        jeTabelle.setzen(List.of());
        ordner.setzen(List.of());
        teileSatz.setText(" ");
        ordnerSatz.setText(" ");
        groesste.setzen(List.of());
        hoehe(groesste, 1, 10);
        doppelte.setzen(List.of());
        doppeltAbteil.setVisible(false);
    }

    void setzen(Stand s) {
        stand = s;
        belegt.setzeText(s.problem("tablespaces") == null ? Zahlen.groesse(s.belegt()) : "–");
        belegt.setzeUntertitel(s.problem("tablespaces") == null ? tablespaces(s.tablespaces()) : "nicht gelesen");
        drinnen.setzeText(Zahlen.groesse(s.bytes(DashboardDienst.BLOB)));
        drinnen.setzeUntertitel(Zahlen.mit(s.fassungen(DashboardDienst.BLOB), "Fassung", "Fassungen")
                + " in der Datenbank");
        long dateien = s.quellen().stream().mapToLong(Quelle::dateien).sum();
        draussen.setzeText(Zahlen.groesse(s.quellen().stream().mapToLong(Quelle::bytes).sum()));
        draussen.setzeUntertitel(Zahlen.mit(dateien, "Datei", "Dateien") + ", auf die verwiesen wird");
        volltext.setzeText(Zahlen.groesse(s.platz(null, "SUCHE")));
        volltext.setzeUntertitel("Text-Indizes, " + Zahlen.prozent(s.platz(null, "SUCHE"), s.belegt()) + " des Belegten");
        doppelt.setzeWert(s.doppelteStellen());
        doppelt.setzeUntertitel(s.doppelteStellen() == 0 ? "jeder Inhalt einmal" : Zahlen.groesse(s.doppelteBytes())
                + " mehrfach" + (s.doppelte().size() >= DashboardDienst.DOPPELTE ? " – mindestens" : ""));
        balken();
        groesste.setzen(s.groesste());
        hoehe(groesste, s.groesste().size(), 10);
        doppelte.setzen(s.doppelte());
        hoehe(doppelte, s.doppelte().size(), 8);
        doppeltAbteil.setVisible(!s.doppelte().isEmpty());
        neuOrdnen();
    }

    private void balken() {
        Stand s = stand;
        List<Querbalken.Zeile> l = new ArrayList<>();
        for (String t : TEILE) {
            long b = s.platz(null, t);
            if (b == 0) {
                continue;
            }
            boolean inhalt = "INHALT".equals(t);
            long netto = Math.min(b, s.bytes(DashboardDienst.BLOB));
            l.add(new Querbalken.Zeile(t, DashboardDienst.teilText(t), null, inhalt ? netto : b, inhalt ? b : 0, inhalt
                    ? Zahlen.groesse(s.bytes(DashboardDienst.BLOB)) + " von " + Zahlen.groesse(b) : Zahlen.groesse(b),
                    Farben.teil(t), inhalt ? "Kräftig: die Bytes der eingelagerten Fassungen. Hell: der Platz, den Oracle"
                            + " dafür belegt." : Zahlen.prozent(b, s.belegt()) + " des Belegten"));
        }
        teile.setzen(l);
        teileSatz.setText(s.problem("platz") != null ? "Nicht gelesen: " + s.problem("platz")
                : "Belegt sind " + Zahlen.groesse(s.belegt()) + " in " + Zahlen.zahl(s.platz().stream().mapToLong(
                        DashboardDienst.Platz::segmente).sum()) + " Segmenten.");
        List<Querbalken.Zeile> j = new ArrayList<>();
        for (Tabelle t : s.angelegte()) {
            long b = s.platz(t.name(), null);
            if (b > 0) {
                j.add(new Querbalken.Zeile(t.name(), t.name(), null, b, 0, Zahlen.groesse(b), Farben.tabelle(s.stelle(
                        t.name())), Zahlen.prozent(b, s.belegt()) + " des Belegten · Klick: in der Bibliothek zeigen"));
            }
        }
        jeTabelle.setzen(j);
        // eine Mediatabelle allein ist die Summe darüber
        jeTabelle.setVisible(j.size() > 1);
        jeTabelleTitel.setVisible(j.size() > 1);

        List<Querbalken.Zeile> o = new ArrayList<>();
        boolean gesichtet = false;
        for (Quelle q : s.quellen()) {
            Long imOrdner = null;
            for (Abgleichstand a : s.abgleiche()) {
                if (a.quelle().equals(q.name()) && a.ordnerBytes() != null && (imOrdner == null || a.ordnerBytes()
                        > imOrdner)) {
                    imOrdner = a.ordnerBytes();
                }
            }
            gesichtet |= imOrdner != null;
            long hell = imOrdner == null ? 0 : Math.max(imOrdner, q.bytes());
            o.add(new Querbalken.Zeile(q.name(), q.name(), null, q.bytes(), hell, (q.dateien() == 0 ? "nichts verwiesen"
                    : Zahlen.groesse(q.bytes()) + " · " + Zahlen.mit(q.dateien(), "Datei", "Dateien")) + (imOrdner == null
                            ? "" : " von " + Zahlen.groesse(imOrdner)), Farben.speicherart(DashboardDienst.BFILE),
                    "<html><b>" + q.titel() + "</b><br>" + (q.pfad() == null ? "Verzeichnisobjekt fehlt" : q.pfad())
                            + "<br>" + Zahlen.mit(q.verweise(), "Verweis", "Verweise") + " auf " + Zahlen.mit(q.dateien(),
                                    "Datei", "Dateien") + ", dazu " + Zahlen.mit(q.texte(), "Textdatei", "Textdateien")
                            + "<br>Klick: Abgleich mit dieser Quelle</html>"));
        }
        ordner.setzen(o);
        ordnerSatz.setText(s.problem("quellen") != null ? "Nicht gelesen: " + s.problem("quellen")
                : gesichtet ? "Kräftig: Dateien mit Verweis. Hell: der Ordner beim letzten Abgleich."
                        : "Dateien, auf die Fassungen verweisen.");
        neuOrdnen();
    }

    /** Tablespaces mit Kontingent in einem Satz. */
    static String tablespaces(List<Tablespace> l) {
        if (l.isEmpty()) {
            return "keine Segmente";
        }
        List<String> t = new ArrayList<>();
        for (Tablespace x : l) {
            t.add(x.name() + (x.kontingent() == null ? "" : x.kontingent() < 0 ? " · Kontingent unbegrenzt" : " · "
                    + Zahlen.prozent(x.bytes(), x.kontingent()) + " von " + Zahlen.groesse(x.kontingent())));
        }
        return String.join(", ", t);
    }

    // ------------------------------------------------------------------ Prüfklassen

    Kennzahl kennzahl(String ueberschrift) {
        return kennzahlen().stream().filter(k -> k.ueberschrift().equals(ueberschrift)).findFirst().orElse(null);
    }

    Querbalken teile() {
        return teile;
    }

    Querbalken jeTabelle() {
        return jeTabelle;
    }

    Querbalken ordner() {
        return ordner;
    }

    String teileText() {
        return teileSatz.getText();
    }

    String ordnerText() {
        return ordnerSatz.getText();
    }

    Tafel<Fassung> groesste() {
        return groesste;
    }

    Tafel<Fassung> doppelte() {
        return doppelte;
    }

    boolean mitDoppelten() {
        return doppeltAbteil.isVisible();
    }
}
