package com.dan.mediadbstudio.abgleich;

import com.dan.fbutton.FButton;
import com.dan.fbutton.FButtonVariant;
import com.dan.ficons.FIcon;
import com.dan.fscrollpane.FScrollPane;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ftable.FTable;
import com.dan.mediadbstudio.Version;
import com.dan.mediadbstudio.abgleich.AbgleichDienst.Ergebnis;
import com.dan.mediadbstudio.abgleich.AbgleichDienst.Lauf;
import com.dan.mediadbstudio.abgleich.AbgleichDienst.Quelle;
import com.dan.mediadbstudio.abgleich.AbgleichDienst.Zeile;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst;
import com.dan.mediadbstudio.bibliothek.MedienDienst;
import com.dan.mediadbstudio.modul.Modul;
import com.dan.mediadbstudio.modul.Modulkatalog;
import com.dan.mediadbstudio.oberflaeche.Auswahlpille;
import com.dan.mediadbstudio.oberflaeche.Kippschalter;
import com.dan.mediadbstudio.oberflaeche.Look;
import com.dan.mediadbstudio.oberflaeche.Schalterleiste;
import com.dan.mediadbstudio.oberflaeche.Spaltenbreite;
import com.dan.mediadbstudio.oberflaeche.Umbruchleiste;
import com.dan.mediadbstudio.oberflaeche.Wahlknopf;
import com.dan.mediadbstudio.protokoll.Protokoll;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Mediatabelle;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Stand;
import com.dan.mediadbstudio.verbindung.Sitzung;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.FlowLayout;
import java.awt.Insets;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;

/**
 * Das Modul „Abgleich“ (Stufe F1): der Ordner einer Quelle gegen eine Mediatabelle.
 *
 * <p>Oben die Mediatabelle, ihre Quellen und „Abgleichen“; darunter die Befunde des letzten Abgleichs – was
 * fehlt, was geändert ist, was neu im Ordner liegt. Neue und geänderte Dateien lassen sich wählen (erste Spalte)
 * und laden oder auffrischen. Der Abgleich löscht nichts: Was fehlt, zeigt er nur, mit Sprung in die
 * Bibliothek.</p>
 *
 * <p>Gelesen wird, wenn das Modul gezeigt wird. Beim Lesen ordnet es der Mediatabelle die Quellen zu, die ihre
 * Medien schon benutzen (Entscheidung 5 zu Stufe F).</p>
 */
public final class AbgleichModul implements Modul {

    private static final Modulkatalog.Eintrag EINTRAG = Modulkatalog.eintrag("abgleich");
    static final String ALLE = "#ALLE";
    static final String KEINE = "#KEINE";
    static final String UEBRIGE = "UEBRIGE";
    private static final Object[] KOPF = {"Wahl", "Befund", "Datei", "Was", "Medium", "Größe", "Quelle", "Hinweis"};
    static final String GEWAEHLT = "●";
    static final String WAEHLBAR = "○";

    /** Zeigt ein Medium in der Bibliothek. */
    public interface Zeiger {
        void zeige(String tabelle, long mediumId);
    }

    private final Blatt blatt = new Blatt();
    private final JLabel titel = new JLabel("Abgleich");
    private final JLabel unterzeile = new JLabel(" ");
    private final JLabel meldung = new JLabel(" ");
    private final JLabel gruendlichText = new JLabel("Gründlich");
    final FButton abgleichen = new FButton("Abgleichen");
    final FButton aktualisieren = new FButton("Aktualisieren");
    final FButton adressen = new FButton("Adressen prüfen");
    final FButton laden = new FButton("Neue laden");
    final FButton auffrischen = new FButton("Geänderte auffrischen");
    final FButton inBibliothek = new FButton("In der Bibliothek zeigen");
    final FButton loesen = new FButton("Zuordnung lösen");
    final Auswahlpille tabellenwahl = new Auswahlpille("Mediatabelle");
    final Auswahlpille quellenwahl = new Auswahlpille("Quelle");
    final Auswahlpille zuordnenwahl = new Auswahlpille("Quelle zuordnen");
    final Kippschalter gruendlich = new Kippschalter();
    final Schalterleiste befunde = new Schalterleiste(true);
    final FTable tabelle = Spaltenbreite.lesbar();
    /** Die zwei Blätter des Moduls (seit F2): der Abgleich und das Umlagern zwischen den Speicherarten. */
    static final String ABGLEICH = "ABGLEICH";
    static final String UMLAGERN = "UMLAGERN";
    final Wahlknopf[] blaetter = {new Wahlknopf("Abgleich", "Der Ordner einer Quelle gegen die Mediatabelle"),
        new Wahlknopf("Umlagern", "Fassungen einlagern oder in eine Quelle auslagern")};
    final UmlagerBlatt umlagern = new UmlagerBlatt(this::melde, this::schalter);
    private final CardLayout karten = new CardLayout();
    private final JPanel mitte = new JPanel(karten);
    private String vorn = ABGLEICH;

    private Sitzung sitzung;
    private Zeiger zeiger;
    private Stand katalog;
    private String gewaehlteTabelle;
    private List<Quelle> quellen = List.of();
    private List<Quelle> alleQuellen = List.of();
    private List<Lauf> laeufe = List.of();
    private List<Zeile> alle = List.of();
    private List<Zeile> gezeigt = List.of();
    /** Die gewählten Zeilen – nach Quelle, Datei und Befund, denn jeder Abgleich gibt den Zeilen neue Nummern. */
    private final Set<String> markiert = new HashSet<>();
    private boolean gelesen;
    private boolean laedt;
    private boolean beschaeftigt;
    private boolean stellt;
    private int ladungen;
    private int liesLauf;
    /** Was das Dashboard zeigen möchte; gilt, sobald gelesen ist. */
    private Wunsch wunsch;

    /**
     * Ein Blatt mit seiner Wahl, von außen gewünscht (seit F3).
     *
     * @param quelle      für den Abgleich: die Quelle, {@code null}: alle
     * @param speicherart für das Umlagern: BLOB, BFILE oder URL, {@code null}: alle
     * @param protokoll   für das Umlagern: statt der Fassungen das Protokoll
     */
    private record Wunsch(String blatt, String tabelle, String quelle, String speicherart, boolean protokoll) {
    }

    public AbgleichModul() {
        bauen();
        zeigen();
    }

    // ------------------------------------------------------------------ Modul

    @Override
    public String kennung() {
        return EINTRAG.kennung();
    }

    @Override
    public String titel() {
        return EINTRAG.titel();
    }

    @Override
    public FIcon glyphe() {
        return EINTRAG.glyphe();
    }

    @Override
    public String stufe() {
        return EINTRAG.stufe();
    }

    @Override
    public boolean geplant() {
        return false;
    }

    @Override
    public JComponent ansicht() {
        return blatt;
    }

    @Override
    public void sitzungGeaendert(Sitzung s) {
        sitzung = s;
        katalog = null;
        quellen = List.of();
        alleQuellen = List.of();
        laeufe = List.of();
        alle = List.of();
        markiert.clear();
        gelesen = false;
        laedt = false;
        beschaeftigt = false;
        wunsch = null;
        umlagern.setze(s, null);
        melde(null, false);
        zeigen();
        if (s != null && blatt.isShowing()) {
            aktualisieren();
        }
    }

    @Override
    public void gezeigt() {
        if (sitzung != null && !gelesen && !laedt) {
            aktualisieren();
        }
    }

    /** Setzt, wer ein Medium in der Bibliothek zeigt; ohne bleibt der Schalter aus. */
    public void beiZeigen(Zeiger z) {
        zeiger = z;
        schalter();
    }

    // ------------------------------------------------------------------ von außen (seit F3)

    /** Zeigt das Blatt „Abgleich“ für eine Mediatabelle und eine Quelle; {@code null}: die gewählte, alle. */
    public void zeigeAbgleich(String tabelle, String quelle) {
        wuensche(new Wunsch(ABGLEICH, tabelle, quelle, null, false));
    }

    /** Zeigt das Blatt „Umlagern“ für eine Mediatabelle mit den Fassungen einer Speicherart; {@code null}: alle. */
    public void zeigeUmlagern(String tabelle, String speicherart) {
        wuensche(new Wunsch(UMLAGERN, tabelle, null, speicherart, false));
    }

    /** Zeigt auf dem Blatt „Umlagern“ das Protokoll einer Mediatabelle. */
    public void zeigeUmlagerprotokoll(String tabelle) {
        wuensche(new Wunsch(UMLAGERN, tabelle, null, null, true));
    }

    private void wuensche(Wunsch w) {
        if (sitzung == null || sitzung.geschlossen()) {
            return;
        }
        if (beschaeftigt || umlagern.laeuft()) {
            melde("Hier läuft noch etwas – die Wahl bleibt so lange, wie sie ist.", false);
            return;
        }
        wunsch = w;
        lies(null);
    }

    // ------------------------------------------------------------------ Zustand (auch für die Prüfklassen)

    boolean arbeitet() {
        return laedt || beschaeftigt || umlagern.arbeitet();
    }

    String vorn() {
        return vorn;
    }

    /** Holt ein Blatt nach vorn: {@link #ABGLEICH} oder {@link #UMLAGERN}. */
    void blattZeigen(String name) {
        vorn = UMLAGERN.equals(name) ? UMLAGERN : ABGLEICH;
        karten.show(mitte, vorn);
        blaetter[0].setzeAktiv(ABGLEICH.equals(vorn));
        blaetter[1].setzeAktiv(UMLAGERN.equals(vorn));
        if (UMLAGERN.equals(vorn)) {
            umlagern.gezeigt();
        }
        schalter();
    }

    int ladungen() {
        return ladungen;
    }

    String gewaehlteTabelle() {
        return gewaehlteTabelle;
    }

    List<Quelle> quellen() {
        return quellen;
    }

    List<Lauf> laeufe() {
        return laeufe;
    }

    List<Zeile> zeilen() {
        return alle;
    }

    List<Zeile> gezeigteZeilen() {
        return gezeigt;
    }

    Set<String> markiert() {
        return markiert;
    }

    String meldung() {
        return meldung.getText();
    }

    String unterzeile() {
        return unterzeile.getText();
    }

    boolean gesperrt() {
        return sitzung == null || sitzung.geschlossen() || katalog == null || !katalog.passt()
                || gewaehlteTabelle == null;
    }

    // ------------------------------------------------------------------ lesen

    /** Liest den Katalog, die Quellen der gewählten Mediatabelle und die Befunde ihres letzten Abgleichs. */
    public void aktualisieren() {
        lies(null);
    }

    /**
     * Liest neu; {@code danach} zeigt statt der gewohnten Meldung, was eben geschehen ist.
     */
    private void lies(String danach) {
        Sitzung s = sitzung;
        if (s == null || s.geschlossen()) {
            katalog = null;
            zeigen();
            return;
        }
        laedt = true;
        unterzeile.setForeground(Look.leise());
        unterzeile.setText(s.beschreibung() + " · wird gelesen …");
        schalter();
        int lauf = ++liesLauf;
        String soll = wunsch != null && wunsch.tabelle() != null ? wunsch.tabelle() : gewaehlteTabelle;
        s.auftrag("Abgleich: Katalog, Quellen und Befunde lesen", a -> {
            Stand st = BibliothekDienst.katalog(a);
            String t = null;
            if (st.passt()) {
                for (Mediatabelle m : st.tabellen()) {
                    if (m.angelegt() && (t == null || m.name().equals(soll))) {
                        t = m.name();
                    }
                }
            }
            if (t == null) {
                return new Object[] {st, null, List.of(), List.of(), List.of(), List.of()};
            }
            return new Object[] {st, t, AbgleichDienst.zugeordnet(a, t), AbgleichDienst.quellen(a),
                AbgleichDienst.letzte(a, t), AbgleichDienst.zeilen(a, t)};
        }, e -> {
            if (lauf != liesLauf || s != sitzung) {
                return;
            }
            laedt = false;
            uebernimm(e);
            gelesen = true;
            ladungen++;
            if (danach != null) {
                melde(danach, false);
            }
            zeigen();
        }, x -> {
            if (lauf != liesLauf || s != sitzung) {
                return;
            }
            laedt = false;
            wunsch = null;
            katalog = null;
            gelesen = true;
            ladungen++;
            Protokoll.fehler("Abgleich: Lesen gescheitert", x);
            melde("Lesen gescheitert: " + Protokoll.kurz(x), true);
            zeigen();
        });
    }

    @SuppressWarnings("unchecked")
    private void uebernimm(Object[] e) {
        katalog = (Stand) e[0];
        boolean andere = e[1] == null || !e[1].equals(gewaehlteTabelle);
        gewaehlteTabelle = (String) e[1];
        quellen = (List<Quelle>) e[2];
        alleQuellen = (List<Quelle>) e[3];
        laeufe = (List<Lauf>) e[4];
        List<Zeile> neu = (List<Zeile>) e[5];
        // gewählt bleibt, was gewählt war; neu Gefundenes ist von sich aus gewählt
        Set<String> vorher = new HashSet<>();
        for (Zeile z : alle) {
            vorher.add(schluessel(z));
        }
        Set<String> bleibt = new HashSet<>();
        for (Zeile z : neu) {
            if (z.waehlbar() && (andere || !vorher.contains(schluessel(z)) || markiert.contains(schluessel(z)))) {
                bleibt.add(schluessel(z));
            }
        }
        markiert.clear();
        markiert.addAll(bleibt);
        alle = neu;
        Wunsch w = wunsch;
        wunsch = null;
        pillen(w);
        // das Blatt „Umlagern“ liest neu, sobald es gezeigt wird: Laden und Auffrischen ändern die Fassungen
        umlagern.setze(sitzung, gewaehlteTabelle);
        umlagern.veraltet();
        if (w != null) {
            if (w.tabelle() != null && !w.tabelle().equals(gewaehlteTabelle)) {
                melde("Die Mediatabelle " + w.tabelle() + " gibt es nicht mehr.", true);
            }
            if (UMLAGERN.equals(w.blatt())) {
                umlagern.wuensche(w.speicherart(), w.protokoll());
            }
            blattZeigen(w.blatt());
        } else if (UMLAGERN.equals(vorn)) {
            umlagern.gezeigt();
        }
    }

    /** Füllt die Pillen: Mediatabellen, Quellen der Tabelle, Quellen zum Zuordnen und die Befunde mit Zahlen. */
    private void pillen(Wunsch w) {
        boolean abgleich = w != null && ABGLEICH.equals(w.blatt());
        stellt = true;
        try {
            List<Schalterleiste.Schalter> t = new ArrayList<>();
            if (katalog != null) {
                for (Mediatabelle m : katalog.tabellen()) {
                    if (m.angelegt()) {
                        t.add(new Schalterleiste.Schalter(m.name(), m.name() + " · " + m.titel()));
                    }
                }
            }
            tabellenwahl.setzen(t);
            if (gewaehlteTabelle != null) {
                tabellenwahl.waehle(gewaehlteTabelle);
            }

            String quelle = abgleich ? w.quelle() : quellenwahl.gewaehlt();
            List<Schalterleiste.Schalter> q = new ArrayList<>();
            q.add(new Schalterleiste.Schalter(ALLE, quellen.size() == 1 ? "die eine der Tabelle" : "alle "
                    + quellen.size() + " der Tabelle"));
            Set<String> da = new LinkedHashSet<>();
            for (Quelle x : quellen) {
                q.add(new Schalterleiste.Schalter(x.name(), x.name() + (x.schreibbar() ? " · schreibbar" : "")));
                da.add(x.name());
            }
            quellenwahl.setzen(q);
            quellenwahl.waehle(quelle != null && da.contains(quelle) ? quelle : ALLE);

            List<Schalterleiste.Schalter> z = new ArrayList<>();
            z.add(new Schalterleiste.Schalter(KEINE, "wählen …"));
            for (Quelle x : alleQuellen) {
                if (!da.contains(x.name())) {
                    z.add(new Schalterleiste.Schalter(x.name(), x.name() + " · " + x.titel()));
                }
            }
            zuordnenwahl.setzen(z);
            zuordnenwahl.waehle(KEINE);
            zuordnenwahl.setVisible(z.size() > 1);

            String befund = abgleich ? null : befunde.gewaehlt();
            int[] n = new int[6];
            for (Zeile x : alle) {
                n[gruppe(x.befund())]++;
            }
            List<Schalterleiste.Schalter> b = new ArrayList<>();
            b.add(new Schalterleiste.Schalter(ALLE, "Alle", null, alle.size()));
            b.add(new Schalterleiste.Schalter(AbgleichDienst.FEHLT, "Fehlt", Look.fehler(), n[1]));
            b.add(new Schalterleiste.Schalter(AbgleichDienst.GEAENDERT, "Geändert", Look.warnung(), n[2]));
            b.add(new Schalterleiste.Schalter(AbgleichDienst.NEU, "Neu", Look.primaer(), n[3]));
            b.add(new Schalterleiste.Schalter(AbgleichDienst.HINWEIS, "Hinweise", Look.leise(), n[4]));
            b.add(new Schalterleiste.Schalter(UEBRIGE, "Unverändert", Look.ok(), n[5]));
            befunde.setzen(b);
            befunde.setzeAn(Set.of(befund == null ? ALLE : befund));
        } finally {
            stellt = false;
        }
    }

    /** Die Gruppe eines Befunds: 1 fehlt, 2 geändert, 3 neu (auch was zu einer neuen Textdatei gehört), 4 Hinweis, 5 der Rest. */
    static int gruppe(String befund) {
        switch (befund == null ? "" : befund) {
            case AbgleichDienst.FEHLT:
                return 1;
            case AbgleichDienst.GEAENDERT:
                return 2;
            case AbgleichDienst.NEU:
            case AbgleichDienst.ZU_TEXT:
                return 3;
            case AbgleichDienst.HINWEIS:
                return 4;
            default:
                return 5;
        }
    }

    private static String gruppenname(int g) {
        return g == 1 ? AbgleichDienst.FEHLT : g == 2 ? AbgleichDienst.GEAENDERT : g == 3 ? AbgleichDienst.NEU
                : g == 4 ? AbgleichDienst.HINWEIS : UEBRIGE;
    }

    // ------------------------------------------------------------------ zeigen

    private void zeigen() {
        if (sitzung == null) {
            unterzeile.setText("Nicht verbunden – Verbinden … (Strg+Umschalt+C)");
        } else if (!gelesen) {
            unterzeile.setText(sitzung.beschreibung());
        } else if (katalog == null) {
            unterzeile.setText(sitzung.beschreibung() + " · Katalog nicht lesbar, siehe Protokoll");
        } else if (!katalog.passt()) {
            unterzeile.setText("Das Schema hat die Version " + katalog.schemaVersion() + ", dieses Studio erwartet "
                    + Version.SCHEMA_ERWARTET + " – der Abgleich bleibt aus.");
        } else if (gewaehlteTabelle == null) {
            unterzeile.setText(sitzung.beschreibung() + " · noch keine Mediatabelle angelegt");
        } else {
            StringBuilder b = new StringBuilder(sitzung.beschreibung()).append(" · ").append(gewaehlteTabelle)
                    .append(" · ").append(quellen.size()).append(quellen.size() == 1 ? " Quelle" : " Quellen");
            java.sql.Timestamp zuletzt = null;
            for (Lauf l : laeufe) {
                if (l.ende() != null && (zuletzt == null || l.ende().after(zuletzt))) {
                    zuletzt = l.ende();
                }
            }
            b.append(zuletzt == null ? " · noch nicht abgeglichen" : " · zuletzt abgeglichen "
                    + new java.text.SimpleDateFormat("dd.MM.yyyy HH:mm").format(zuletzt));
            unterzeile.setText(b.toString());
        }
        unterzeile.setForeground(katalog != null && !katalog.passt() ? Look.fehler() : Look.leise());
        fuelle();
        schalter();
    }

    /** Füllt die Tabelle mit den Befunden, die der Filter durchlässt. */
    private void fuelle() {
        String befund = befunde.gewaehlt();
        String quelle = quellenwahl.gewaehlt();
        List<Zeile> zeige = new ArrayList<>();
        for (Zeile z : alle) {
            boolean b = befund == null || ALLE.equals(befund) || gruppenname(gruppe(z.befund())).equals(befund);
            boolean q = quelle == null || ALLE.equals(quelle) || z.quelle() == null || quelle.equals(z.quelle());
            if (b && q) {
                zeige.add(z);
            }
        }
        Zeile vorher = gewaehlteZeile();
        gezeigt = zeige;
        Object[][] daten = new Object[zeige.size()][];
        int wieder = -1;
        for (int i = 0; i < zeige.size(); i++) {
            Zeile z = zeige.get(i);
            daten[i] = new Object[] {wahl(z), befundText(z.befund()), z.name(), wasText(z.was()), medium(z),
                groesse(z), z.quelle() == null ? "" : z.quelle(), z.hinweis() == null ? "" : z.hinweis()};
            if (vorher != null && vorher.id() == z.id()) {
                wieder = i;
            }
        }
        tabelle.setData(KOPF, daten);
        if (tabelle.getColumnModel().getColumnCount() > 0) {
            // Befund, Was, Größe und Quelle ganz; Datei, Medium und Hinweis teilen sich den Rest
            Spaltenbreite.festhalten(tabelle, 1, 3, 5, 6);
            Spaltenbreite.wuenschen(tabelle, 2, 340);
            Spaltenbreite.wuenschen(tabelle, 4, 300);
            Spaltenbreite.wuenschen(tabelle, 7, 420);
            // die Spalte der Wahl bleibt schmal und ganz zu sehen, auch wenn die übrigen sich den Platz teilen
            tabelle.getColumnModel().getColumn(0).setMinWidth(60);
            tabelle.getColumnModel().getColumn(0).setMaxWidth(60);
        }
        if (wieder >= 0) {
            tabelle.getSelectionModel().setSelectionInterval(wieder, wieder);
        }
    }

    private String wahl(Zeile z) {
        return !z.waehlbar() ? "" : markiert.contains(schluessel(z)) ? GEWAEHLT : WAEHLBAR;
    }

    private static String schluessel(Zeile z) {
        return z.quelle() + "/" + z.name() + "#" + z.befund();
    }

    static String befundText(String b) {
        switch (b == null ? "" : b) {
            case AbgleichDienst.NEU:
                return "Neu";
            case AbgleichDienst.GEAENDERT:
                return "Geändert";
            case AbgleichDienst.FEHLT:
                return "Fehlt";
            case AbgleichDienst.UNVERAENDERT:
                return "Unverändert";
            case AbgleichDienst.EINGELAGERT:
                return "Eingelagert";
            case AbgleichDienst.ZU_TEXT:
                return "Zur Textdatei";
            case AbgleichDienst.HINWEIS:
                return "Hinweis";
            default:
                return b == null ? "" : b;
        }
    }

    static String wasText(String w) {
        switch (w == null ? "" : w) {
            case AbgleichDienst.TEXT:
                return "Textdatei";
            case AbgleichDienst.MEDIEN:
                return "Mediendatei";
            case AbgleichDienst.ADRESSE:
                return "Adresse";
            case "ORDNER":
                return "Unterordner";
            default:
                return "Sonstiges";
        }
    }

    private static String medium(Zeile z) {
        if (z.kennung() == null) {
            return "";
        }
        return z.kennung() + (z.bezeichnung() == null || z.bezeichnung().isBlank() ? "" : " · " + z.bezeichnung());
    }

    private static String groesse(Zeile z) {
        if (z.bytesIst() == null) {
            return z.bytesSoll() == null ? "" : MedienDienst.groesse(z.bytesSoll());
        }
        if (z.bytesSoll() != null && !z.bytesSoll().equals(z.bytesIst())) {
            return MedienDienst.groesse(z.bytesIst()) + " statt " + MedienDienst.groesse(z.bytesSoll());
        }
        return MedienDienst.groesse(z.bytesIst());
    }

    Zeile gewaehlteZeile() {
        int i = tabelle.getSelectedRow();
        return i >= 0 && i < gezeigt.size() ? gezeigt.get(i) : null;
    }

    /** Wählt eine wählbare Zeile oder nimmt die Wahl zurück. */
    void kippe(int zeile) {
        if (zeile < 0 || zeile >= gezeigt.size() || arbeitet()) {
            return;
        }
        Zeile z = gezeigt.get(zeile);
        if (!z.waehlbar()) {
            return;
        }
        if (!markiert.remove(schluessel(z))) {
            markiert.add(schluessel(z));
        }
        tabelle.getModel().setValueAt(wahl(z), zeile, 0);
        tabelle.repaint();
        schalter();
    }

    private List<Zeile> gewaehlte(java.util.function.Predicate<Zeile> welche) {
        List<Zeile> l = new ArrayList<>();
        for (Zeile z : alle) {
            if (markiert.contains(schluessel(z)) && welche.test(z)) {
                l.add(z);
            }
        }
        return l;
    }

    private void schalter() {
        boolean frei = !gesperrt() && !arbeitet();
        int neu = gewaehlte(z -> z.neuerText() || z.neueDatei()).size();
        int anders = gewaehlte(z -> z.geaenderterText() || z.geaenderteDatei()).size();
        abgleichen.setEnabled(frei && !quellen.isEmpty() && ABGLEICH.equals(vorn));
        adressen.setEnabled(frei);
        laden.setEnabled(frei && neu > 0);
        laden.setText(neu > 0 ? "Neue laden (" + neu + ")" : "Neue laden");
        auffrischen.setEnabled(frei && anders > 0);
        auffrischen.setText(anders > 0 ? "Geänderte auffrischen (" + anders + ")" : "Geänderte auffrischen");
        Zeile z = gewaehlteZeile();
        inBibliothek.setEnabled(frei && zeiger != null && z != null && z.mediumId() != null);
        String q = quellenwahl.gewaehlt();
        loesen.setEnabled(frei && q != null && !ALLE.equals(q));
        aktualisieren.setEnabled(sitzung != null && !arbeitet());
        tabellenwahl.setEnabled(frei || (sitzung != null && !arbeitet()));
        quellenwahl.setEnabled(frei);
        zuordnenwahl.setEnabled(frei);
        gruendlichText.setForeground(gruendlich.an() ? Look.text() : Look.leise());
    }

    private void melde(String text, boolean fehler) {
        meldung.setText(text == null || text.isEmpty() ? " " : text);
        meldung.setForeground(fehler ? Look.fehler() : Look.leise());
        meldung.setToolTipText(text == null || text.length() < 120 ? null : text);
    }

    // ------------------------------------------------------------------ tun

    /** Ein Auftrag mit Meldungen unterwegs; danach wird neu gelesen und {@code danach} gezeigt. */
    private <T> void tue(String titel, com.dan.mediadbstudio.verbindung.Sitzung.Arbeit<T> arbeit,
            java.util.function.Function<T, String> danach) {
        Sitzung s = sitzung;
        if (gesperrt() || arbeitet()) {
            return;
        }
        beschaeftigt = true;
        melde(titel + " …", false);
        schalter();
        s.auftrag("Abgleich: " + titel, arbeit, e -> {
            beschaeftigt = false;
            if (s != sitzung) {
                return;
            }
            lies(danach.apply(e));
        }, x -> {
            beschaeftigt = false;
            if (s != sitzung) {
                return;
            }
            Protokoll.fehler("Abgleich: " + titel + " gescheitert", x);
            melde(titel + " gescheitert: " + Protokoll.kurz(x), true);
            lies(null);
        });
    }

    /** Meldungen aus dem Faden der Sitzung in die Meldungszeile. */
    private Consumer<String> melder() {
        Sitzung s = sitzung;
        return text -> SwingUtilities.invokeLater(() -> {
            if (s == sitzung && beschaeftigt) {
                melde(text, false);
            }
        });
    }

    /** Die Quellen, um die es geht: die gewählte oder alle der Tabelle. */
    private List<Quelle> gemeinte() {
        String q = quellenwahl.gewaehlt();
        List<Quelle> l = new ArrayList<>();
        for (Quelle x : quellen) {
            if (q == null || ALLE.equals(q) || x.name().equals(q)) {
                l.add(x);
            }
        }
        return l;
    }

    /** Gleicht die gewählte Quelle – oder alle der Mediatabelle – ab. */
    void abgleichen() {
        String t = gewaehlteTabelle;
        List<Quelle> wen = gemeinte();
        if (wen.isEmpty()) {
            return;
        }
        boolean gr = gruendlich.an();
        Consumer<String> m = melder();
        tue("Abgleichen", a -> {
            List<Lauf> l = new ArrayList<>();
            for (Quelle q : wen) {
                l.add(AbgleichDienst.abgleichen(a, t, q, gr, m));
            }
            return l;
        }, l -> {
            if (l.size() == 1) {
                return l.get(0).text();
            }
            int neu = 0;
            int anders = 0;
            int fehlt = 0;
            long ms = 0;
            for (Lauf x : l) {
                neu += x.neu();
                anders += x.geaendert();
                fehlt += x.fehlt();
                ms += x.ms();
            }
            return l.size() + " Quellen abgeglichen – " + (neu + anders + fehlt == 0 ? "alles unverändert" : neu
                    + " neu, " + anders + " geändert, " + fehlt + (fehlt == 1 ? " fehlt" : " fehlen")) + (gr
                    ? " · gründlich" : "") + " · " + ms + " ms";
        });
    }

    /** Fragt die Adressen der Mediatabelle ab. */
    void adressenPruefen() {
        String t = gewaehlteTabelle;
        boolean gr = gruendlich.an();
        Consumer<String> m = melder();
        tue("Adressen prüfen", a -> AbgleichDienst.adressen(a, t, gr, m), l -> l.verweise() == 0
                ? t + " hat keine Adressen." : l.text());
    }

    /** Lädt die gewählten neuen Textdateien und legt zu den gewählten neuen Mediendateien Medien an. */
    void neueLaden() {
        folge("Neue laden", gewaehlte(Zeile::neuerText), gewaehlte(Zeile::neueDatei), true);
    }

    /** Lädt die gewählten geänderten Textdateien neu und frischt die gewählten geänderten Verweise auf. */
    void geaenderteAuffrischen() {
        folge("Geänderte auffrischen", gewaehlte(Zeile::geaenderterText), gewaehlte(Zeile::geaenderteDatei), false);
    }

    private void folge(String titel, List<Zeile> texte, List<Zeile> dateien, boolean neu) {
        if (texte.isEmpty() && dateien.isEmpty()) {
            return;
        }
        String t = gewaehlteTabelle;
        Consumer<String> m = melder();
        // danach sind die Befunde überholt: die betroffenen Quellen gleich noch einmal abgleichen
        Set<String> betroffen = new LinkedHashSet<>();
        for (Zeile z : texte) {
            betroffen.add(z.quelle());
        }
        for (Zeile z : dateien) {
            betroffen.add(z.quelle());
        }
        List<Quelle> wieder = new ArrayList<>();
        for (Quelle q : quellen) {
            if (betroffen.contains(q.name())) {
                wieder.add(q);
            }
        }
        tue(titel, a -> {
            Ergebnis et = texte.isEmpty() ? null : AbgleichDienst.ladeTexte(a, t, texte, m);
            Ergebnis ed = dateien.isEmpty() ? null : neu ? AbgleichDienst.legeAn(a, t, dateien, m)
                    : AbgleichDienst.frischeAuf(a, t, dateien, m);
            for (Quelle q : wieder) {
                AbgleichDienst.abgleichen(a, t, q, false, m);
            }
            return new Ergebnis[] {et, ed};
        }, e -> {
            List<String> teile = new ArrayList<>();
            List<String> fehler = new ArrayList<>();
            if (e[0] != null) {
                teile.add(e[0].gut() + (e[0].gut() == 1 ? " Textdatei " : " Textdateien ") + (neu ? "geladen"
                        : "neu geladen"));
                fehler.addAll(e[0].fehler());
            }
            if (e[1] != null) {
                teile.add(neu ? e[1].gut() + (e[1].gut() == 1 ? " Medium angelegt" : " Medien angelegt") : e[1].gut()
                        + (e[1].gut() == 1 ? " Verweis aufgefrischt" : " Verweise aufgefrischt"));
                fehler.addAll(e[1].fehler());
            }
            for (String f : fehler) {
                Protokoll.warnung("Abgleich, " + titel + ": " + f);
            }
            return String.join(", ", teile) + (fehler.isEmpty() ? "." : " · " + fehler.size() + (fehler.size() == 1
                    ? " Fehler: " : " Fehler, der erste: ") + fehler.get(0));
        });
    }

    /** Ordnet der Mediatabelle eine weitere Quelle zu. */
    void zuordnen(String quelle) {
        String t = gewaehlteTabelle;
        tue("Quelle " + quelle + " zuordnen", a -> {
            AbgleichDienst.zuordnen(a, t, quelle);
            return quelle;
        }, q -> "Die Quelle " + q + " gehört jetzt zu " + t + " – „Abgleichen“ sichtet ihren Ordner.");
    }

    /** Löst die Zuordnung der gewählten Quelle; die Datenbank weigert sich, solange Medien sie benutzen. */
    void zuordnungLoesen() {
        String t = gewaehlteTabelle;
        String q = quellenwahl.gewaehlt();
        if (q == null || ALLE.equals(q)) {
            return;
        }
        tue("Zuordnung von " + q + " lösen", a -> {
            AbgleichDienst.loesen(a, t, q);
            return q;
        }, x -> "Die Quelle " + x + " gehört nicht mehr zu " + t + ".");
    }

    /** Zeigt das Medium der gewählten Zeile in der Bibliothek. */
    void zeigeInBibliothek() {
        Zeile z = gewaehlteZeile();
        if (zeiger != null && z != null && z.mediumId() != null && gewaehlteTabelle != null) {
            zeiger.zeige(gewaehlteTabelle, z.mediumId());
        }
    }

    // ------------------------------------------------------------------ Aufbau

    private void bauen() {
        blatt.setLayout(new BorderLayout(0, 12));
        blatt.setBorder(BorderFactory.createEmptyBorder(22, 28, 20, 28));

        JPanel kopf = new JPanel();
        kopf.setOpaque(false);
        kopf.setLayout(new BoxLayout(kopf, BoxLayout.Y_AXIS));
        JPanel oben = new JPanel(new BorderLayout());
        oben.setOpaque(false);
        JPanel texte = new JPanel();
        texte.setOpaque(false);
        texte.setLayout(new BoxLayout(texte, BoxLayout.Y_AXIS));
        texte.add(titel);
        texte.add(Box.createVerticalStrut(4));
        texte.add(unterzeile);
        oben.add(texte, BorderLayout.CENTER);
        JPanel knoepfe = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        knoepfe.setOpaque(false);
        abgleichen.setVariant(FButtonVariant.PRIMARY);
        aktualisieren.setVariant(FButtonVariant.GHOST);
        knoepfe.add(abgleichen);
        knoepfe.add(aktualisieren);
        oben.add(knoepfe, BorderLayout.EAST);

        // alle Zeilen brechen um: Im Fenster von 1426 × 640 muss jeder Schalter zu erreichen sein
        Umbruchleiste oberste = new Umbruchleiste(10, 6, new Insets(0, 0, 0, 0));
        tabellenwahl.betonen(false);
        oberste.add(tabellenwahl);
        oberste.add(blaetter[0]);
        oberste.add(blaetter[1]);
        Umbruchleiste wahl = new Umbruchleiste(10, 6, new Insets(0, 0, 0, 0));
        JPanel gr = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        gr.setOpaque(false);
        gr.add(gruendlich);
        gr.add(gruendlichText);
        wahl.add(quellenwahl);
        wahl.add(gr);
        wahl.add(zuordnenwahl);
        Umbruchleiste aktionen = new Umbruchleiste(8, 6, new Insets(0, 0, 0, 0));
        for (FButton b : new FButton[] {laden, auffrischen, inBibliothek, adressen, loesen}) {
            b.setVariant(FButtonVariant.GHOST);
            aktionen.add(b);
        }
        abgleichen.setToolTipText("Sichtet den Ordner der gewählten Quelle – oder aller Quellen der Mediatabelle – und"
                + " prüft die Verweise der Datenbank");
        gruendlichText.setToolTipText("Vergleicht auch Mediendateien mit SHA-256 statt nur an der Größe – liest jede"
                + " Datei ganz");
        gruendlich.setToolTipText(gruendlichText.getToolTipText());
        laden.setToolTipText("Lädt die gewählten neuen Textdateien und legt zu den gewählten neuen Mediendateien je ein"
                + " Medium mit einem Verweis an");
        auffrischen.setToolTipText("Lädt gewählte geänderte Textdateien neu; liest bei gewählten geänderten"
                + " Mediendateien Größe, SHA-256 und Eigenschaften neu");
        adressen.setToolTipText("Fragt jede Adresse der Mediatabelle ab: Antwortet sie, stimmt die Größe?");
        loesen.setToolTipText("Nimmt die gewählte Quelle von der Mediatabelle – geht nur, wenn keines ihrer Medien dort"
                + " liegt");
        zuordnenwahl.setToolTipText("Eine weitere Quelle, deren Ordner zu dieser Mediatabelle gehören soll");
        tabelle.setToolTipText("Erste Spalte: ● gewählt, ○ nicht gewählt – Klick oder Leertaste wechselt");

        for (JComponent c : new JComponent[] {oben, oberste, wahl, befunde, aktionen}) {
            c.setAlignmentX(JComponent.LEFT_ALIGNMENT);
        }
        kopf.add(oben);
        kopf.add(Box.createVerticalStrut(12));
        kopf.add(oberste);
        blatt.add(kopf, BorderLayout.NORTH);

        JPanel abgleichBlatt = new JPanel(new BorderLayout(0, 10));
        abgleichBlatt.setOpaque(false);
        JPanel abgleichKopf = new JPanel();
        abgleichKopf.setOpaque(false);
        abgleichKopf.setLayout(new BoxLayout(abgleichKopf, BoxLayout.Y_AXIS));
        abgleichKopf.add(wahl);
        abgleichKopf.add(Box.createVerticalStrut(8));
        abgleichKopf.add(befunde);
        abgleichKopf.add(Box.createVerticalStrut(8));
        abgleichKopf.add(aktionen);
        abgleichBlatt.add(abgleichKopf, BorderLayout.NORTH);
        abgleichBlatt.add(new FScrollPane(tabelle), BorderLayout.CENTER);
        mitte.setOpaque(false);
        mitte.add(abgleichBlatt, ABGLEICH);
        mitte.add(umlagern, UMLAGERN);
        blatt.add(mitte, BorderLayout.CENTER);
        blatt.add(meldung, BorderLayout.SOUTH);
        blaetter[0].addActionListener(e -> blattZeigen(ABGLEICH));
        blaetter[1].addActionListener(e -> blattZeigen(UMLAGERN));
        blaetter[0].setzeAktiv(true);

        abgleichen.addActionListener(e -> abgleichen());
        aktualisieren.addActionListener(e -> aktualisieren());
        adressen.addActionListener(e -> adressenPruefen());
        laden.addActionListener(e -> neueLaden());
        auffrischen.addActionListener(e -> geaenderteAuffrischen());
        inBibliothek.addActionListener(e -> zeigeInBibliothek());
        loesen.addActionListener(e -> zuordnungLoesen());
        gruendlich.beiWechsel(this::schalter);
        tabellenwahl.beobachten(() -> {
            String t = tabellenwahl.gewaehlt();
            if (!stellt && t != null && !t.equals(gewaehlteTabelle) && !arbeitet()) {
                gewaehlteTabelle = t;
                markiert.clear();
                alle = List.of();
                melde(null, false); // was unten steht, galt der vorigen Mediatabelle
                lies(null);
            }
        });
        quellenwahl.beobachten(() -> {
            if (!stellt) {
                fuelle();
                schalter();
            }
        });
        zuordnenwahl.beobachten(() -> {
            String q = zuordnenwahl.gewaehlt();
            if (!stellt && q != null && !KEINE.equals(q)) {
                zuordnen(q);
            }
        });
        befunde.beobachten(() -> {
            if (!stellt) {
                fuelle();
                schalter();
            }
        });
        tabelle.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                schalter();
            }
        });
        tabelle.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                int zeile = tabelle.rowAtPoint(e.getPoint());
                if (SwingUtilities.isLeftMouseButton(e) && zeile >= 0 && (tabelle.columnAtPoint(e.getPoint()) == 0
                        || e.getClickCount() == 2)) {
                    kippe(zeile);
                }
            }
        });
        tabelle.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_SPACE, 0), "abgleich.wahl");
        tabelle.getActionMap().put("abgleich.wahl", new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                kippe(tabelle.getSelectedRow());
            }
        });
        befunde.setzen(List.of(new Schalterleiste.Schalter(ALLE, "Alle")));
        befunde.setzeAn(Set.of(ALLE));
        faerben();
    }

    private void faerben() {
        blatt.setBackground(Look.grund());
        titel.setFont(Look.schrift(FFontRole.DISPLAY).deriveFont(30f));
        titel.setForeground(Look.text());
        unterzeile.setFont(Look.schrift(FFontRole.BODY));
        meldung.setFont(Look.schrift(FFontRole.BODY));
        gruendlichText.setFont(Look.schrift(FFontRole.BODY));
        gruendlichText.setForeground(gruendlich.an() ? Look.text() : Look.leise());
    }

    /** Das Blatt des Moduls; folgt dem Thema. */
    private final class Blatt extends JPanel {

        private static final long serialVersionUID = 1L;
        private final transient FTheme.ThemeListener themaBeobachter = t -> {
            faerben();
            repaint();
        };

        Blatt() {
            setOpaque(true);
        }

        @Override
        public void addNotify() {
            super.addNotify();
            FTheme.getInstance().addThemeListener(themaBeobachter);
        }

        @Override
        public void removeNotify() {
            FTheme.getInstance().removeThemeListener(themaBeobachter);
            super.removeNotify();
        }
    }
}
