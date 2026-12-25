package com.dan.mediadbstudio.bibliothek;

import com.dan.fbutton.FButton;
import com.dan.mediadbstudio.abgleich.UmlagerDienst;
import com.dan.fbutton.FButtonVariant;
import com.dan.ficons.FIcon;
import com.dan.foptionpane.FOptionPane;
import com.dan.fscrollpane.FScrollPane;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ftable.FTable;
import com.dan.mediadbstudio.eigenschaften.Eigenschaften;
import com.dan.mediadbstudio.eigenschaften.EigenschaftenDienst;
import com.dan.mediadbstudio.Version;
import com.dan.mediadbstudio.betrachter.Inhaltsdienst;
import com.dan.mediadbstudio.betrachter.bild.Bildleser;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Eintrag;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Fassung;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Marke;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Medium;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Seite;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Wert;
import com.dan.mediadbstudio.bibliothek.MedienDienst.Quelle;
import com.dan.mediadbstudio.modul.Modul;
import com.dan.mediadbstudio.modul.Modulkatalog;
import com.dan.mediadbstudio.oberflaeche.Abschnitt;
import com.dan.mediadbstudio.oberflaeche.Auswahlpille;
import com.dan.mediadbstudio.oberflaeche.Feldliste;
import com.dan.mediadbstudio.oberflaeche.Feldliste.Feld;
import com.dan.mediadbstudio.oberflaeche.Kurzfeld;
import com.dan.mediadbstudio.oberflaeche.Look;
import com.dan.mediadbstudio.oberflaeche.Rueckfrage;
import com.dan.mediadbstudio.oberflaeche.Schalterleiste;
import com.dan.mediadbstudio.oberflaeche.Stapel;
import com.dan.mediadbstudio.oberflaeche.Suchfeld;
import com.dan.mediadbstudio.oberflaeche.Umbruchleiste;
import com.dan.mediadbstudio.oberflaeche.Textblatt;
import com.dan.mediadbstudio.oberflaeche.Wahlknopf;
import com.dan.mediadbstudio.protokoll.Protokoll;
import com.dan.mediadbstudio.start.Umgebungscheck;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Mediatabelle;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Stand;
import com.dan.mediadbstudio.verbindung.Sitzung;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Frame;
import java.awt.Insets;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

/**
 * Das Modul Bibliothek, Teilstufe C1 (Entscheidungen 1, 3 und 4 zu Stufe C):
 * oben die Wahl der Mediatabelle und die Suche, links die Liste der Medien –
 * seitenweise aus der Datenbank –, rechts das Detailblatt des gewählten
 * Mediums mit den Blättern Kern, Fassungen, Marken und Text.
 *
 * <p>Seit C2 legt das Modul Medien und Fassungen an, ändert und löscht sie –
 * über {@link MedienDienst}, also über das Paket {@code MDB_MEDIEN}. Hat ein
 * Medium eine Textdatei, kommen Kern und eigene Spalten aus ihr; geändert wird
 * dann im {@link Texteditor} (seit C3). Passt die Version des Schemas nicht zu
 * diesem Studio, zeigt das Modul nur an.</p>
 *
 * <p>Seit D1 öffnet „Ansehen“ – auch Enter und Doppelklick in der Liste – das
 * Medium im Modul Betrachter, und das Blatt „Kern“ zeigt ein kleines Bild, wenn
 * das Medium eine Fassung hat, die ein Bild ist.</p>
 *
 * <p>Gelesen wird erst, wenn das Modul zu sehen ist, und neu, sobald es wieder
 * nach vorn kommt – so stimmt die Liste auch nach einem Besuch im Modul
 * Mediatabellen.</p>
 */
public final class BibliothekModul implements Modul {

    private static final Modulkatalog.Eintrag EINTRAG = Modulkatalog.eintrag("bibliothek");
    static final String[] BLAETTER = {"Kern", "Fassungen", "Marken", "Text"};
    private static final Object[] KOPF_LISTE = {"Kennung", "Titel", "Art", "Dauer", "Fassungen"};
    private static final Object[] KOPF_FASSUNGEN = {"#", "Bezeichnung", "Haupt", "Speicherart", "Ort", "Typ", "Größe"};
    /** Spalten darin, die mitwachsen; unter {@code ORT_MINDESTENS} Punkten sagt der Ort nichts mehr. */
    private static final int BEZEICHNUNG = 1;
    private static final int ORT = 4;
    private static final int ORT_MINDESTENS = 180;
    /** Was in einem schmalen Blatt entfällt, in dieser Reihenfolge: Ort, Typ, Nummer, Größe, Haupt. */
    private static final int[] ENTBEHRLICH = {ORT, 5, 0, 6, 2};
    private static final Object[] KOPF_MARKEN = {"Ab", "Art", "Text"};
    /** Bis zu dieser Größe holt die Bibliothek ein Bild als Vorschau. */
    public static final long VORSCHAU_BIS = 16L * 1024 * 1024;

    private final Blatt blatt = new Blatt();
    private final JLabel titel = new JLabel("Bibliothek");
    private final JLabel unterzeile = new JLabel(" ");
    private final JLabel meldung = new JLabel(" ");
    final FButton neu = new FButton("Neu …");
    final FButton aktualisieren = new FButton("Aktualisieren");
    final FButton ansehen = new FButton("Ansehen");
    final FButton aendern = new FButton("Ändern …");
    final FButton loeschen = new FButton("Löschen …");
    final FButton textKnopf = new FButton("Textdatei …");
    final FButton fassungAnsehen = new FButton("Ansehen");
    final FButton fassungDazu = new FButton("Fassung hinzufügen …");
    final FButton fassungName = new FButton("Umbenennen …");
    final FButton fassungHaupt = new FButton("Zur Hauptfassung");
    final FButton fassungWeg = new FButton("Entfernen");
    final FButton eigLesen = new FButton("Eigenschaften lesen");
    final FButton eigAlle = new FButton("Eigenschaften nachlesen …");
    final FButton fassungUmlagern = new FButton("Umlagern …");
    /** Das Menü der Ziele, solange es offen ist (für Prüfklassen). */
    private transient javax.swing.JPopupMenu umlagerMenue;
    final Auswahlpille tabellenwahl = new Auswahlpille("Mediatabelle");
    final Suchfeld suchfeld = new Suchfeld("Kennung, Titel oder Schlagwort");
    private final JLabel bereich = new JLabel(" ");
    final FButton zurueck = new FButton("‹ Zurück");
    final FButton weiter = new FButton("Weiter ›");
    final FTable liste = new FTable();
    private final JLabel kopfName = new JLabel(" ");
    private final JLabel kopfZeile = new JLabel(" ");
    private final Wahlknopf[] reiter = new Wahlknopf[BLAETTER.length];
    private final CardLayout karten = new CardLayout();
    private final JPanel stapel = new JPanel(karten);
    final Feldliste kern = new Feldliste();
    final Feldliste eigene = new Feldliste();
    final Feldliste textdatei = new Feldliste();
    final Feldliste datensatz = new Feldliste();
    final Vorschaubild vorschau = new Vorschaubild();
    final Abschnitt abschnittVorschau = new Abschnitt("Vorschau", vorschau);
    private final Abschnitt abschnittEigene = new Abschnitt("Eigene Spalten", eigene);
    private final Abschnitt abschnittTextdatei = new Abschnitt("Textdatei", textdatei);
    final FTable fassungenTabelle = new FTable();
    final Feldliste fassungFelder = new Feldliste();
    private final JLabel markenZeile = new JLabel(" ");
    final FTable markenTabelle = new FTable();
    final Textblatt text = new Textblatt();
    private final Timer suchTakt = new Timer(280, e -> sucheJetzt());
    private final Timer wahlTakt = new Timer(120, e -> wahlAusListe());

    private transient Sitzung sitzung;
    private transient Stand stand;
    private transient Seite seite;
    private transient Medium medium;
    private String tabelle;
    private String suche = "";
    private int seitenNummer;
    private Long gewaehlt;
    private boolean veraltet = true;
    private boolean laedtKatalog;
    private boolean laedtSeite;
    private boolean laedtMedium;
    private boolean stelltEin;
    private boolean beschaeftigt;
    private Long zeige;
    private int zeileNachLaden = -1;
    private String nachricht;
    private transient List<Quelle> quellen;
    private int seitenLauf;
    private int mediumLauf;
    private int ladungen;
    private int details;
    private String blattVorn = BLAETTER[0];
    private transient Betrachter betrachter;
    private boolean ansehenWunsch;
    private int vorschauLauf;
    private int vorschauOffen;
    private int vorschauen;
    /** Die zuletzt gezeigten Vorschaubilder, nach Mediatabelle, Fassung und Prüfsumme. */
    private final transient Map<String, BufferedImage> vorschauBilder = new LinkedHashMap<>(32, 0.75f, true) {
        private static final long serialVersionUID = 1L;

        @Override
        protected boolean removeEldestEntry(Map.Entry<String, BufferedImage> e) {
            return size() > 48;
        }
    };

    /** Wer ein Medium zeigt: das Modul Betrachter (seit D1). */
    public interface Betrachter {

        /**
         * @param fassung die Fassung, die zu sehen sein soll; {@code null}: die Hauptfassung
         */
        void ansehen(Mediatabelle tabelle, Medium medium, Fassung fassung);
    }

    public BibliothekModul() {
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
        stand = null;
        seite = null;
        medium = null;
        gewaehlt = null;
        seitenNummer = 0;
        veraltet = true;
        // was noch unterwegs ist, gehört zur alten Sitzung
        seitenLauf++;
        mediumLauf++;
        laedtKatalog = false;
        laedtSeite = false;
        laedtMedium = false;
        beschaeftigt = false;
        quellen = null;
        zeige = null;
        ansehenWunsch = false;
        vorschauLauf++;
        vorschauBilder.clear();
        if (s == null || blatt.isShowing()) {
            aktualisieren();
        } else {
            zeigen();
        }
    }

    @Override
    public void gezeigt() {
        if (sitzung != null && !laedtKatalog) {
            aktualisieren();
        }
    }

    // ------------------------------------------------------------------ Zustand (auch für die Prüfklassen)

    Stand stand() {
        return stand;
    }

    Seite seite() {
        return seite;
    }

    Medium medium() {
        return medium;
    }

    String tabelle() {
        return tabelle;
    }

    boolean laedt() {
        return laedtKatalog || laedtSeite || laedtMedium || beschaeftigt || vorschauOffen > 0 || suchTakt.isRunning()
                || wahlTakt.isRunning();
    }

    // ------------------------------------------------------------------ ansehen (seit D1)

    /** Setzt, wer ein Medium zeigt; ohne Betrachter bleiben die Schalter „Ansehen“ aus. */
    public void beiAnsehen(Betrachter b) {
        betrachter = b;
        schalter();
    }

    /**
     * Öffnet das gewählte Medium im Betrachter (Schalter, Enter, Doppelklick). Ist es noch nicht gelesen – der
     * zweite Klick eines Doppelklicks kommt vor der Antwort der Datenbank –, öffnet es, sobald es da ist.
     */
    void ansehen() {
        wahlAusListe();
        if (betrachter == null || sitzung == null) {
            return;
        }
        Medium m = medium;
        if (laedtMedium || m == null || gewaehlt == null || m.id() != gewaehlt) {
            ansehenWunsch = gewaehlt != null;
            return;
        }
        ansehenWunsch = false;
        betrachter.ansehen(mediatabelle(), m, null);
    }

    /** Öffnet eine Fassung des gewählten Mediums im Betrachter. */
    void ansehen(Fassung f) {
        Medium m = medium;
        if (betrachter != null && sitzung != null && m != null && f != null) {
            betrachter.ansehen(mediatabelle(), m, f);
        }
    }

    /**
     * Die Fassung für das Vorschaubild (Entscheidung 3 zu Stufe D): die erste, die ein Bild ist, eingelagert oder
     * verwiesen, bis {@link #VORSCHAU_BIS} – bei den Erklärfolgen das Standbild. Eine Adresse ruft die Bibliothek
     * beim Blättern nicht ab.
     */
    public static Fassung vorschauFassung(Medium m) {
        if (m == null) {
            return null;
        }
        for (Fassung f : m.fassungen()) {
            if (!"URL".equals(f.speicherart()) && f.bytes() != null && f.bytes() > 0 && f.bytes() <= VORSCHAU_BIS
                    && Inhaltsdienst.darstellung(f) == Inhaltsdienst.Darstellung.BILD) {
                return f;
            }
        }
        return null;
    }

    /**
     * Das kleine Vorschaubild eines Mediums (seit E2 auch für die Treffer der Suche); auf dem Faden der Sitzung.
     *
     * @return {@code null}, wenn das Medium keine Fassung hat, die sich als Bild zeigen lässt
     */
    public static BufferedImage vorschauBild(com.dan.mediadbstudio.verbindung.Abfrage a, Mediatabelle tabelle,
            Medium m) throws java.sql.SQLException, java.io.IOException {
        Fassung f = vorschauFassung(m);
        if (f == null || tabelle == null) {
            return null;
        }
        Inhaltsdienst.Inhalt i = Inhaltsdienst.lesen(a, tabelle.name(), f, VORSCHAU_BIS, null);
        if (i == null || i.daten() == null) {
            return null;
        }
        Bildleser.Ergebnis e = Bildleser.lesen(i.daten(), Inhaltsdienst.name(f));
        return e.daten() == null ? null : Vorschaubild.klein(e.daten().erstes().anzeige());
    }

    /**
     * Zeigt ein Medium in seiner Mediatabelle (seit E2, „In der Bibliothek zeigen“): wechselt die Mediatabelle,
     * leert die Suche und blättert auf die Seite, auf der das Medium steht.
     */
    public void zeige(String tabellenname, long mediumId) {
        springe(tabellenname, mediumId);
    }

    /** Zeigt eine Mediatabelle von vorn, ohne Suche – vom Dashboard aus (seit F3). */
    public void zeigeTabelle(String tabellenname) {
        springe(tabellenname, null);
    }

    private void springe(String tabellenname, Long mediumId) {
        if (tabellenname == null || sitzung == null) {
            return;
        }
        tabelle = tabellenname.toUpperCase(java.util.Locale.ROOT);
        suche = "";
        stelltEin = true;
        try {
            suchfeld.setText("");
        } finally {
            stelltEin = false;
        }
        seitenNummer = 0;
        gewaehlt = mediumId;
        medium = null;
        zeige = mediumId;
        aktualisieren();
    }

    private void ladeVorschau() {
        Medium m = medium;
        Fassung f = vorschauFassung(m);
        Sitzung s = sitzung;
        String t = tabelle;
        int lauf = ++vorschauLauf;
        if (f == null || s == null || s.geschlossen() || t == null) {
            vorschau.setze(null, null, null);
            abschnittVorschau.setVisible(false);
            return;
        }
        abschnittVorschau.setVisible(true);
        abschnittVorschau.setzeVermerk("Fassung „" + f.bezeichnung() + "“");
        String schluessel = t + "/" + f.id() + "/" + f.sha256();
        BufferedImage da = vorschauBilder.get(schluessel);
        if (da != null) {
            vorschau.setze(da, f, null);
            return;
        }
        vorschau.setze(null, f, "wird geholt …");
        vorschauOffen++;
        s.auftrag("Bibliothek: Vorschau „" + f.bezeichnung() + "“ von " + m.kennung(), a -> {
            Inhaltsdienst.Inhalt i = Inhaltsdienst.lesen(a, t, f, VORSCHAU_BIS, null);
            if (i == null || i.daten() == null) {
                return null;
            }
            Bildleser.Ergebnis e = Bildleser.lesen(i.daten(), Inhaltsdienst.name(f));
            return e.daten() == null ? null : Vorschaubild.klein(e.daten().erstes().anzeige());
        }, b -> {
            vorschauOffen--;
            if (lauf != vorschauLauf || s != sitzung) {
                return;
            }
            if (b != null) {
                vorschauBilder.put(schluessel, b);
            }
            vorschau.setze(b, f, b == null ? "nicht lesbar" : null);
            vorschauen++;
        }, x -> {
            vorschauOffen--;
            if (lauf != vorschauLauf || s != sitzung) {
                return;
            }
            Protokoll.fehler("Bibliothek: Vorschau von " + m.kennung() + " nicht geholt", x);
            vorschau.setze(null, f, "nicht zu holen – siehe Protokoll");
            vorschauen++;
        });
    }

    /** Zählt jede fertig gelesene Seite – auch eine, die nicht zu lesen war. */
    int ladungen() {
        return ladungen;
    }

    /** Zählt jedes fertig gelesene Medium. */
    int details() {
        return details;
    }

    boolean veraltet() {
        return veraltet;
    }

    String meldung() {
        return meldung.getText();
    }

    String unterzeile() {
        return unterzeile.getText();
    }

    String bereich() {
        return bereich.getText();
    }

    String kopfName() {
        return kopfName.getText();
    }

    String kopfZeile() {
        return kopfZeile.getText();
    }

    String markenZeile() {
        return markenZeile.getText();
    }

    String blattVorn() {
        return blattVorn;
    }

    /** Zählt jedes fertig geholte Vorschaubild – auch eines, das sich nicht holen oder lesen ließ. */
    int vorschauen() {
        return vorschauen;
    }

    /** Passt das Schema nicht zu diesem Studio, ändert das Modul nichts. */
    boolean gesperrt() {
        return sitzung == null || stand == null || !stand.passt();
    }

    private Mediatabelle mediatabelle() {
        return stand == null || tabelle == null ? null : stand.tabelle(tabelle);
    }

    // ------------------------------------------------------------------ lesen

    /** Liest den Katalog und die Seite neu; Mediatabelle, Suche, Seite und Auswahl bleiben, soweit es sie noch gibt. */
    public void aktualisieren() {
        Sitzung s = sitzung;
        veraltet = false;
        if (s == null || s.geschlossen()) {
            stand = null;
            seite = null;
            medium = null;
            zeigen();
            ladungen++;
            return;
        }
        laedtKatalog = true;
        unterzeile.setForeground(Look.leise());
        unterzeile.setText(s.beschreibung() + " · wird gelesen …");
        s.auftrag("Bibliothek: Katalog lesen", BibliothekDienst::katalog, st -> {
            laedtKatalog = false;
            if (s != sitzung) {
                return;
            }
            stand = st;
            tabellenFuellen();
            ladeSeite();
        }, x -> {
            laedtKatalog = false;
            if (s != sitzung) {
                return;
            }
            stand = null;
            seite = null;
            medium = null;
            Protokoll.fehler("Bibliothek: Katalog nicht gelesen", x);
            zeigen();
            melde(Protokoll.kurz(x), true);
            ladungen++;
        });
    }

    private void tabellenFuellen() {
        List<Schalterleiste.Schalter> werte = new ArrayList<>();
        for (Mediatabelle m : stand.tabellen()) {
            if (m.angelegt()) {
                werte.add(new Schalterleiste.Schalter(m.name(), m.name() + " · " + m.titel()));
            }
        }
        stelltEin = true;
        try {
            tabellenwahl.setzen(werte);
            if (tabelle != null) {
                tabellenwahl.waehle(tabelle);
            }
        } finally {
            stelltEin = false;
        }
        String jetzt = tabellenwahl.gewaehlt();
        if (jetzt == null || !jetzt.equals(tabelle)) {
            tabelle = jetzt;
            seitenNummer = 0;
            gewaehlt = null;
        }
    }

    private void ladeSeite() {
        Sitzung s = sitzung;
        String t = tabelle;
        if (s == null || s.geschlossen() || t == null) {
            seite = null;
            medium = null;
            laedtSeite = false;
            zeigen();
            ladungen++;
            return;
        }
        int lauf = ++seitenLauf;
        String wonach = suche;
        int nummer = seitenNummer;
        Long hin = zeige;
        zeige = null;
        laedtSeite = true;
        schalter();
        s.auftrag("Bibliothek: " + t + (wonach.isEmpty() ? "" : " nach „" + wonach + "“"),
                a -> BibliothekDienst.liste(a, t, wonach, nummer, hin), se -> {
                    if (lauf != seitenLauf || s != sitzung) {
                        return;
                    }
                    laedtSeite = false;
                    seite = se;
                    seitenNummer = se.nummer();
                    melde(nachricht, false);
                    nachricht = null;
                    zeigen();
                    ladungen++;
                }, x -> {
                    if (lauf != seitenLauf || s != sitzung) {
                        return;
                    }
                    laedtSeite = false;
                    seite = null;
                    medium = null;
                    Protokoll.fehler("Bibliothek: " + t + " nicht gelesen", x);
                    zeigen();
                    melde(Protokoll.kurz(x), true);
                    ladungen++;
                });
    }

    /** Wählt eine Mediatabelle, wie die Pille es tut; die Suche bleibt. */
    void waehleTabelle(String name) {
        Mediatabelle m = stand == null ? null : stand.tabelle(name);
        if (m == null || !m.angelegt()) {
            return;
        }
        tabelle = m.name();
        stelltEin = true;
        try {
            tabellenwahl.waehle(tabelle);
        } finally {
            stelltEin = false;
        }
        seitenNummer = 0;
        gewaehlt = null;
        medium = null;
        ladeSeite();
    }

    /** Sucht sofort (das Suchfeld wartet nach dem letzten Tastendruck einen Augenblick). */
    void suche(String wonach) {
        suchTakt.stop();
        stelltEin = true;
        try {
            if (!suchfeld.getText().equals(wonach)) {
                suchfeld.setText(wonach);
            }
        } finally {
            stelltEin = false;
        }
        sucheJetzt();
    }

    private void sucheJetzt() {
        suchTakt.stop();
        String neu = suchfeld.getText().trim();
        if (neu.equals(suche) && seite != null) {
            return;
        }
        suche = neu;
        seitenNummer = 0;
        ladeSeite();
    }

    /** Blättert um {@code um} Seiten. */
    void blaettern(int um) {
        if (seite == null) {
            return;
        }
        int ziel = Math.max(0, Math.min(seite.seiten() - 1, seitenNummer + um));
        if (ziel != seitenNummer) {
            seitenNummer = ziel;
            gewaehlt = null;
            ladeSeite();
        }
    }

    /** Wählt ein Medium der Seite und liest es. */
    void waehle(long id) {
        wahlTakt.stop();
        gewaehlt = id;
        if (seite != null) {
            for (int i = 0; i < seite.eintraege().size(); i++) {
                if (seite.eintraege().get(i).id() == id && liste.getSelectedRow() != i) {
                    stelltEin = true;
                    try {
                        liste.getSelectionModel().setSelectionInterval(i, i);
                        liste.scrollRectToVisible(liste.getCellRect(i, 0, true));
                    } finally {
                        stelltEin = false;
                    }
                }
            }
        }
        ladeMedium();
    }

    private void ladeMedium() {
        Sitzung s = sitzung;
        Mediatabelle t = mediatabelle();
        Long id = gewaehlt;
        if (s == null || s.geschlossen() || t == null || id == null) {
            medium = null;
            laedtMedium = false;
            zeigeDetail();
            return;
        }
        int lauf = ++mediumLauf;
        laedtMedium = true;
        s.auftrag("Bibliothek: Medium " + id + " aus " + t.name(), a -> BibliothekDienst.medium(a, t, id), m -> {
            if (lauf != mediumLauf || s != sitzung) {
                return;
            }
            medium = m;
            zeigeDetail();
            // erst jetzt: Wer von außen wartet, sieht das Medium nicht ohne sein Blatt und sein Vorschaubild
            laedtMedium = false;
            if (m == null) {
                melde("Das Medium gibt es nicht mehr – „Aktualisieren“ liest die Liste neu.", true);
            }
            details++;
            if (ansehenWunsch) {
                ansehenWunsch = false;
                if (m != null && betrachter != null) {
                    betrachter.ansehen(t, m, null);
                }
            }
        }, x -> {
            if (lauf != mediumLauf || s != sitzung) {
                return;
            }
            laedtMedium = false;
            medium = null;
            ansehenWunsch = false;
            Protokoll.fehler("Bibliothek: Medium " + id + " nicht gelesen", x);
            zeigeDetail();
            melde(Protokoll.kurz(x), true);
            details++;
        });
    }

    private void wahlAusListe() {
        wahlTakt.stop();
        int i = liste.getSelectedRow();
        if (seite != null && i >= 0 && i < seite.eintraege().size()) {
            long id = seite.eintraege().get(i).id();
            if (gewaehlt == null || gewaehlt != id) {
                gewaehlt = id;
                ladeMedium();
            }
        }
    }

    // ------------------------------------------------------------------ Anzeige

    private void melde(String wie, boolean fehler) {
        meldung.setText(wie == null || wie.isEmpty() ? " " : wie);
        meldung.setForeground(fehler ? Look.fehler() : Look.leise());
        meldung.setToolTipText(fehler ? wie : null);
    }

    private void zeigen() {
        Mediatabelle t = mediatabelle();
        List<Eintrag> eintraege = seite == null ? List.of() : seite.eintraege();
        Object[][] zeilen = new Object[eintraege.size()][];
        for (int i = 0; i < zeilen.length; i++) {
            Eintrag e = eintraege.get(i);
            zeilen[i] = new Object[] {e.kennung(), e.titel(), BibliothekDienst.artText(e.art()),
                BibliothekDienst.dauer(e.dauerMs()), e.fassungen() + (e.speicherarten() == null ? ""
                : " · " + e.speicherarten())};
        }
        stelltEin = true;
        try {
            liste.setData(KOPF_LISTE, zeilen);
            breiten(liste, 172, 213, 80, 72, 155);
            if (stand == null) {
                tabellenwahl.setzen(List.of());
            }
        } finally {
            stelltEin = false;
        }
        bereich.setText(seite == null ? " " : seite.bereich() + (seite.seiten() > 1 ? " · Seite "
                + (seite.nummer() + 1) + " von " + seite.seiten() : ""));

        boolean passt = stand == null || stand.passt();
        if (sitzung == null) {
            unterzeile.setText("Nicht verbunden – Verbinden … (Strg+Umschalt+C)");
        } else if (veraltet) {
            unterzeile.setText(sitzung.beschreibung() + " · noch nicht gelesen");
        } else if (stand == null) {
            unterzeile.setText(sitzung.beschreibung() + " · Katalog nicht lesbar, siehe Protokoll");
        } else if (!passt) {
            unterzeile.setText("Das Schema hat die Version " + stand.schemaVersion() + ", dieses Studio erwartet "
                    + Version.SCHEMA_ERWARTET + " – das Modul zeigt nur an.");
        } else if (t == null) {
            unterzeile.setText(sitzung.beschreibung() + " · noch keine Mediatabelle angelegt – das geht im Modul"
                    + " Mediatabellen (Alt+2)");
        } else {
            unterzeile.setText(sitzung.beschreibung() + " · " + t.name() + " · " + t.titel() + " · " + t.medien()
                    + (t.medien() == 1 ? " Medium" : " Medien"));
        }
        unterzeile.setForeground(passt ? Look.leise() : Look.fehler());

        // die Auswahl halten, sonst das erste Medium der Seite
        Eintrag e = gewaehlt == null || seite == null ? null : seite.eintrag(gewaehlt);
        if (e == null) {
            int zeile = Math.max(0, Math.min(zeileNachLaden, eintraege.size() - 1));
            gewaehlt = eintraege.isEmpty() ? null : eintraege.get(zeile).id();
        }
        zeileNachLaden = -1;
        if (gewaehlt == null) {
            medium = null;
            mediumLauf++;
            laedtMedium = false;
            zeigeDetail();
        } else {
            waehle(gewaehlt);
        }
        schalter();
    }

    private void zeigeDetail() {
        Medium m = medium;
        Eintrag e = gewaehlt == null || seite == null ? null : seite.eintrag(gewaehlt);
        if (m == null) {
            kopfName.setText(e != null ? e.titel() : sitzung == null || tabelle == null ? "Kein Medium gewählt"
                    : seite != null && seite.treffer() == 0 && !seite.suche().isEmpty()
                            ? "Keine Treffer für „" + seite.suche() + "“" : "Kein Medium gewählt");
            kopfZeile.setText(e != null ? e.kennung() : " ");
            kern.setzen(List.of());
            eigene.setzen(List.of());
            textdatei.setzen(List.of());
            datensatz.setzen(List.of());
            abschnittEigene.setVisible(false);
            ladeVorschau();
            fassungenTabelle.setData(KOPF_FASSUNGEN, new Object[0][]);
            fassungFelder.setzen(List.of());
            markenTabelle.setData(KOPF_MARKEN, new Object[0][]);
            markenZeile.setText(" ");
            text.setze("");
            stapel.revalidate();
            schalter();
            return;
        }
        kopfName.setText(m.titel());
        kopfZeile.setText(m.kennung() + " · " + BibliothekDienst.artText(m.art())
                + (m.dauerMs() == null ? "" : " · " + BibliothekDienst.dauer(m.dauerMs())) + " · "
                + m.fassungen().size() + (m.fassungen().size() == 1 ? " Fassung" : " Fassungen") + " · "
                + m.marken().size() + (m.marken().size() == 1 ? " Marke" : " Marken"));

        // Kern
        List<Feld> k = new ArrayList<>();
        k.add(Feld.mono("Kennung", m.kennung()));
        k.add(Feld.text("Titel", m.titel()));
        k.add(Feld.text("Art", BibliothekDienst.artText(m.art())));
        k.add(Feld.text("Dauer", m.dauerMs() == null ? "–" : BibliothekDienst.dauer(m.dauerMs()) + "  ("
                + m.dauerMs() + " ms)"));
        k.add(Feld.text("Sprache", strich(m.sprache())));
        k.add(Feld.text("Schlagworte", strich(m.schlagworte())));
        kern.setzen(k);
        List<Feld> eg = new ArrayList<>();
        for (Wert w : m.eigene()) {
            eg.add(Feld.text(w.titel(), strich(w.text())));
        }
        eigene.setzen(eg);
        abschnittEigene.setVisible(!eg.isEmpty());
        abschnittEigene.setzeVermerk(eg.isEmpty() ? "" : eg.size() + (eg.size() == 1 ? " Spalte" : " Spalten"));
        List<Feld> td = new ArrayList<>();
        if (m.mitTextdatei()) {
            td.add(Feld.text("Quelle", strich(m.textQuelle())));
            td.add(Feld.mono("Datei", m.textDatei()));
            td.add(Feld.text("Geladen am", strich(m.textGeladen())));
            td.add(Feld.text("Zeichen", String.valueOf(m.textZeichen())));
            td.add(Feld.mono("SHA-256", strich(m.textSha256())));
            abschnittTextdatei.setzeVermerk("Quelle der Beschreibung");
        } else {
            td.add(Feld.text("Datei", "keine – die Beschreibung steht nur in der Datenbank"));
            abschnittTextdatei.setzeVermerk("");
        }
        textdatei.setzen(td);
        List<Feld> ds = new ArrayList<>();
        ds.add(Feld.mono("Nummer", String.valueOf(m.id())));
        ds.add(Feld.text("Angelegt am", strich(m.angelegt())));
        ds.add(Feld.text("Geändert am", strich(m.geaendert())));
        datensatz.setzen(ds);

        // Fassungen
        Object[][] fz = new Object[m.fassungen().size()][];
        for (int i = 0; i < fz.length; i++) {
            Fassung f = m.fassungen().get(i);
            fz[i] = new Object[] {f.position(), f.bezeichnung(), f.haupt() ? "ja" : "", f.speicherart() + " · "
                + BibliothekDienst.speicherText(f.speicherart()), f.ort(), strich(f.mime()),
                f.bytes() == null ? "–" : Umgebungscheck.groesse(f.bytes())};
        }
        stelltEin = true;
        try {
            fassungenTabelle.setData(KOPF_FASSUNGEN, fz);
            fassungenAuslegen();
            if (fz.length > 0) {
                fassungenTabelle.getSelectionModel().setSelectionInterval(0, 0);
            }
        } finally {
            stelltEin = false;
        }
        zeigeFassung();

        // Marken
        Object[][] mz = new Object[m.marken().size()][];
        for (int i = 0; i < mz.length; i++) {
            Marke x = m.marken().get(i);
            mz[i] = new Object[] {BibliothekDienst.dauer(x.abMs()), "KAPITEL".equals(x.art()) ? "Kapitel" : "Text",
                x.text()};
        }
        markenTabelle.setData(KOPF_MARKEN, mz);
        breiten(markenTabelle, 60, 70, 760);
        long kapitel = m.kapitel();
        markenZeile.setText(mz.length == 0 ? "Keine Marken – sie kommen aus der Textdatei." : kapitel + " Kapitel · "
                + (mz.length - kapitel) + " Stellen gesprochener Text · aus der Textdatei");

        text.setze(m.text() == null ? "" : m.text());
        ladeVorschau();
        stapel.revalidate();
        stapel.repaint();
        schalter();
    }

    private void zeigeFassung() {
        Medium m = medium;
        int i = fassungenTabelle.getSelectedRow();
        if (m == null || i < 0 || i >= m.fassungen().size()) {
            fassungFelder.setzen(List.of());
            return;
        }
        Fassung f = m.fassungen().get(i);
        List<Feld> l = new ArrayList<>();
        l.add(Feld.text("Fassung", f.bezeichnung() + (f.haupt() ? "  ·  Hauptfassung" : "")));
        switch (f.speicherart() == null ? "" : f.speicherart()) {
            case "BFILE":
                l.add(Feld.text("Quelle", strich(f.quelle())));
                l.add(Feld.mono("Datei", strich(f.datei())));
                break;
            case "URL":
                l.add(Feld.mono("Adresse", strich(f.url())));
                break;
            default:
                l.add(Feld.text("Inhalt", "in der Datenbank eingelagert"));
                break;
        }
        l.add(Feld.text("Dateiname", strich(f.dateiname())));
        l.add(Feld.text("Typ", strich(f.mime())));
        l.add(Feld.text("Größe", f.bytes() == null ? "–" : Umgebungscheck.groesse(f.bytes()) + "  (" + f.bytes()
                + " Byte)"));
        l.add(Feld.mono("SHA-256", strich(f.sha256())));
        l.add(Feld.text("Angelegt am", strich(f.angelegt()) + (f.geaendert() == null ? "" : "  ·  geändert am "
                + f.geaendert())));
        // Eigenschaften (seit E3): was ORDX über die Datei herausgefunden hat
        Eigenschaften e = f.eig();
        if (e.leer()) {
            l.add(Feld.text("Eigenschaften", "noch nicht gelesen – „Eigenschaften lesen“ holt sie"));
        } else {
            for (String[] z : e.zeilen()) {
                l.add(Feld.text(z[0], strich(z[1])));
            }
            l.add(Feld.text("Gelesen", strich(f.gelesen())));
        }
        fassungFelder.setzen(l);
    }

    private static String strich(String s) {
        return s == null || s.isBlank() ? "–" : s;
    }

    private void schalter() {
        boolean da = sitzung != null && seite != null;
        aktualisieren.setEnabled(sitzung != null);
        suchfeld.setEnabled(sitzung != null && tabelle != null);
        zurueck.setEnabled(da && seite.nummer() > 0);
        weiter.setEnabled(da && seite.nummer() < seite.seiten() - 1);
        boolean mehrere = da && seite.seiten() > 1;
        zurueck.setVisible(mehrere);
        weiter.setVisible(mehrere);

        boolean frei = !gesperrt() && !beschaeftigt;
        Medium m = medium;
        Fassung f = gewaehlteFassung();
        // Verweise und Hauptfassung kommen nur dann aus der Textdatei, wenn sie Dateien nennt (seit C3)
        boolean ausDatei = m != null && m.verweiseAusTextdatei();
        boolean verweisAusDatei = ausDatei && f != null && "BFILE".equals(f.speicherart());
        textKnopf.setEnabled(sitzung != null && !beschaeftigt && m != null && stand != null && stand.passt());
        textKnopf.setText(m != null && !m.mitTextdatei() ? "Textdatei anlegen …" : "Textdatei …");
        neu.setEnabled(frei && tabelle != null);
        // ansehen liest nur: auch dann, wenn das Schema nicht zu diesem Studio passt
        ansehen.setEnabled(betrachter != null && sitzung != null && m != null);
        fassungAnsehen.setEnabled(betrachter != null && sitzung != null && f != null);
        aendern.setEnabled(frei && m != null);
        loeschen.setEnabled(frei && m != null);
        fassungDazu.setEnabled(frei && m != null);
        fassungName.setEnabled(frei && f != null && !verweisAusDatei);
        fassungHaupt.setEnabled(frei && f != null && !f.haupt() && !ausDatei);
        fassungWeg.setEnabled(frei && f != null && !verweisAusDatei && !(f.haupt() && m.fassungen().size() > 1));
        eigLesen.setEnabled(frei && f != null);
        eigAlle.setEnabled(frei && tabelle != null);
        // auch ein Verweis aus der Textdatei: Der Lader lässt eine Fassung, die nicht mehr BFILE ist, wie sie ist
        fassungUmlagern.setEnabled(frei && f != null);
    }

    Fassung gewaehlteFassung() {
        Medium m = medium;
        int i = fassungenTabelle.getSelectedRow();
        return m == null || i < 0 || i >= m.fassungen().size() ? null : m.fassungen().get(i);
    }

    // ------------------------------------------------------------------ ändern (nur über MDB_MEDIEN)

    /** Ein Dialog hat geändert: neu lesen und das Medium zeigen; ein neues auch dann, wenn es auf einer anderen Seite steht. */
    void nachAenderung(Long id, String wie, boolean neuesMedium) {
        gewaehlt = id;
        if (neuesMedium) {
            suche = "";
            stelltEin = true;
            try {
                suchfeld.setText("");
            } finally {
                stelltEin = false;
            }
            zeige = id;
        }
        nachricht = wie;
        aktualisieren();
    }

    /** Löscht das gewählte Medium mit seinen Fassungen und Marken. */
    void loesche() {
        Medium m = medium;
        if (m != null) {
            zeileNachLaden = liste.getSelectedRow();
            tue("Medium " + m.kennung() + " aus " + tabelle + " löschen", a -> {
                MedienDienst.loeschen(a, tabelle, m.id());
                return null;
            }, m.kennung() + " gelöscht.");
        }
    }

    void fassungUmbenennen(String bezeichnung) {
        Fassung f = gewaehlteFassung();
        if (f != null) {
            tue("Fassung „" + f.bezeichnung() + "“ umbenennen", a -> {
                MedienDienst.fassungAendern(a, tabelle, f.id(), bezeichnung);
                return null;
            }, "Fassung heißt jetzt „" + bezeichnung + "“.");
        }
    }

    void fassungZurHaupt() {
        Fassung f = gewaehlteFassung();
        if (f != null) {
            tue("Fassung „" + f.bezeichnung() + "“ zur Hauptfassung machen", a -> {
                MedienDienst.fassungHaupt(a, tabelle, f.id());
                return null;
            }, "„" + f.bezeichnung() + "“ ist jetzt die Hauptfassung.");
        }
    }

    void fassungEntfernen() {
        Fassung f = gewaehlteFassung();
        if (f != null) {
            tue("Fassung „" + f.bezeichnung() + "“ entfernen", a -> {
                MedienDienst.fassungEntfernen(a, tabelle, f.id());
                return null;
            }, "Fassung „" + f.bezeichnung() + "“ entfernt.");
        }
    }

    /** Liest die Eigenschaften der gewählten Fassung neu: die Datenbank über ORDX, eine Adresse das Studio. */
    void eigenschaftenLesen() {
        Fassung f = gewaehlteFassung();
        String t = tabelle;
        if (f != null && t != null) {
            tue("Eigenschaften der Fassung „" + f.bezeichnung() + "“ lesen", a -> EigenschaftenDienst.lies(a, t, f.id()),
                    e -> EigenschaftenDienst.GELESEN.equals(e) ? "Eigenschaften der Fassung „" + f.bezeichnung()
                            + "“ gelesen." : e == null ? "Die Fassung gibt es nicht mehr." : "Die Fassung „"
                            + f.bezeichnung() + "“ ließ sich nicht lesen – der Grund steht bei ihren Eigenschaften.");
        }
    }

    // ------------------------------------------------------------------ umlagern (seit F2, nur über MDB_UMLAGERN)

    /** Die Ziele, die es für eine Fassung gibt: Beschriftung und Quelle ({@code null} = in die Datenbank). */
    static List<String[]> umlagerZiele(UmlagerDienst.Kandidat k, List<String> schreibquellen) {
        List<String[]> l = new ArrayList<>();
        if (k.hindernis(true) == null) {
            l.add(new String[] {"In die Datenbank einlagern", null});
        }
        if (k.hindernis(false) == null) {
            for (String q : schreibquellen) {
                l.add(new String[] {"Als Datei nach " + q + " auslagern", q});
            }
        }
        return l;
    }

    /** Liest die Ziele für die gewählte Fassung und klappt das Menü am Schalter auf. */
    void umlagernWaehlen() {
        Fassung f = gewaehlteFassung();
        String t = tabelle;
        Sitzung s = sitzung;
        if (f == null || t == null || s == null || beschaeftigt || gesperrt()) {
            return;
        }
        s.auftrag("Umlagern: Ziele für „" + f.bezeichnung() + "“ lesen", a -> new Object[] {UmlagerDienst.kandidat(a,
                t, f.id()), UmlagerDienst.schreibquellen(a)}, e -> {
                    if (s != sitzung || e[0] == null) {
                        return;
                    }
                    UmlagerDienst.Kandidat k = (UmlagerDienst.Kandidat) e[0];
                    @SuppressWarnings("unchecked")
                    List<String> q = (List<String>) e[1];
                    List<String[]> ziele = umlagerZiele(k, q);
                    if (ziele.isEmpty()) {
                        melde("Zum Auslagern gibt es keine Quelle zum Schreiben.", true);
                        return;
                    }
                    javax.swing.JPopupMenu m = new javax.swing.JPopupMenu();
                    for (String[] z : ziele) {
                        javax.swing.JMenuItem i = new javax.swing.JMenuItem(z[0]);
                        i.addActionListener(x -> frageUmlagern(k, z[1]));
                        m.add(i);
                    }
                    com.dan.steuerhaus.thema.Faerber.faerbe(m);
                    umlagerMenue = m;
                    if (fassungUmlagern.isShowing()) {
                        m.show(fassungUmlagern, 0, fassungUmlagern.getHeight() + 2);
                    }
                }, x -> melde(Protokoll.kurz(x), true));
    }

    /** Das Menü der Ziele, wenn es zuletzt aufgeklappt wurde (für Prüfklassen). */
    javax.swing.JPopupMenu umlagerMenue() {
        return umlagerMenue;
    }

    private void frageUmlagern(UmlagerDienst.Kandidat k, String quelle) {
        String wer = "Die Fassung „" + k.bezeichnung() + "“ von " + k.kennung() + (k.bytes() == null ? "" : " ("
                + MedienDienst.groesse(k.bytes()) + ")");
        if (quelle == null) {
            if (Rueckfrage.ja(fenster(), wer + " in die Datenbank einlagern?\n\n" + ("URL".equals(k.speicherart())
                    ? "Das Studio ruft die Adresse ab und lädt den Inhalt hoch. Die Fassung ist danach keine Adresse"
                    + " mehr." : "Die Datenbank liest die Datei " + k.ort() + " und vergleicht sie mit der SHA-256 der"
                    + " Fassung. Die Datei bleibt liegen."), "Einlagern")) {
                umlagere(k, null, null);
            }
            return;
        }
        // beim Auslagern lässt sich der Dateiname ändern – nötig, wenn dort schon eine andere Datei so heißt
        Kurzfeld name = new Kurzfeld("Dateiname", 320, false);
        name.setze(k.dateiname() == null ? "" : k.dateiname());
        JPanel p = new JPanel(new BorderLayout(0, 10));
        p.setOpaque(false);
        p.add(Rueckfrage.feld(wer + " als Datei nach " + quelle + " auslagern?\n\n" + ("URL".equals(k.speicherart())
                ? "Das Studio ruft die Adresse ab; die Datenbank schreibt den Inhalt als Datei."
                : "Die Datenbank schreibt die Datei, liest sie wieder und vergleicht; erst dann leert sie den"
                + " eingelagerten Inhalt.") + " Überschrieben wird nichts: Liegt dort schon eine andere Datei dieses"
                + " Namens, bricht sie ab – dann hilft ein anderer Dateiname.\n\nDateiname am Ziel:"),
                BorderLayout.CENTER);
        p.add(name, BorderLayout.SOUTH);
        if (FOptionPane.showConfirmDialog(fenster(), p, "Auslagern", FOptionPane.OK_CANCEL_OPTION)
                == FOptionPane.YES_OPTION) {
            String fehler = UmlagerDienst.dateinameFehler(name.getText());
            if (fehler != null) {
                melde(fehler, true);
            } else {
                String n = name.getText().trim();
                umlagere(k, quelle, n.equals(k.dateiname()) ? null : n);
            }
        }
    }

    /**
     * Lagert eine Fassung um, ohne zu fragen: mit {@code quelle} als Datei dorthin, ohne in die Datenbank.
     *
     * @param datei der Dateiname am Ziel; {@code null}: der Dateiname der Fassung
     */
    void umlagere(UmlagerDienst.Kandidat k, String quelle, String datei) {
        String t = tabelle;
        if (t == null) {
            return;
        }
        tue("Fassung „" + k.bezeichnung() + "“ " + (quelle == null ? "einlagern" : "auslagern nach " + quelle), a -> {
            UmlagerDienst.lagere(a, t, k, quelle == null, quelle, datei, null);
            return null;
        }, "Die Fassung „" + k.bezeichnung() + "“ " + (quelle == null ? "ist eingelagert." : "liegt jetzt als Datei in "
                + quelle + (datei == null ? "" : ", unter dem Namen " + datei) + "."));
    }

    /** Holt für die ganze Mediatabelle nach, was fehlt oder nicht lesbar war. */
    void eigenschaftenNachlesen() {
        String t = tabelle;
        if (t != null) {
            tue("Eigenschaften der Mediatabelle " + t + " nachlesen", a -> EigenschaftenDienst.nachlesen(a, t, false,
                    null), e -> t + ": " + ((EigenschaftenDienst.Lauf) e).text());
        }
    }

    private void frageNachlesen() {
        String t = tabelle;
        if (t != null && Rueckfrage.ja(fenster(), "Für alle Fassungen der Mediatabelle " + t + " die Eigenschaften"
                + " nachlesen, die fehlen oder nicht lesbar waren?\n\nEingelagertes und Verwiesenes liest die"
                + " Datenbank über ORDX. Adressen ruft das Studio dafür ab.", "Eigenschaften nachlesen")) {
            eigenschaftenNachlesen();
        }
    }

    /** Nach dem Anlegen einer Fassung: Was die Datenbank nicht lesen konnte (eine Adresse), liest das Studio. */
    private void eigenschaftenErgaenzen(Long mediumId) {
        Sitzung s = sitzung;
        String t = tabelle;
        if (s == null || s.geschlossen() || t == null || mediumId == null || gesperrt()) {
            return;
        }
        s.auftrag("Bibliothek: Eigenschaften ergänzen", a -> EigenschaftenDienst.ergaenze(a, t, mediumId), n -> {
            if (n != null && n > 0 && s == sitzung && !beschaeftigt) {
                aktualisieren();
            }
        }, x -> Protokoll.info("Bibliothek: Eigenschaften nicht ergänzt – " + Protokoll.kurz(x)));
    }

    private void tue(String auftrag, Sitzung.Arbeit<Object> arbeit, String danach) {
        tue(auftrag, arbeit, o -> danach);
    }

    private void tue(String auftrag, Sitzung.Arbeit<Object> arbeit, java.util.function.Function<Object, String> danach) {
        Sitzung s = sitzung;
        if (beschaeftigt || s == null || s.geschlossen()) {
            return;
        }
        if (gesperrt()) {
            melde("Das Schema passt nicht zu diesem Studio – das Modul zeigt nur an.", true);
            return;
        }
        beschaeftigt = true;
        melde(auftrag + " …", false);
        schalter();
        s.auftrag(auftrag, arbeit, o -> {
            beschaeftigt = false;
            nachricht = danach.apply(o);
            aktualisieren();
        }, x -> {
            beschaeftigt = false;
            zeileNachLaden = -1;
            schalter();
            melde(Protokoll.kurz(x), true);
        });
    }

    /** Was die Rückfrage vor dem Löschen sagt: was mitgeht und was bleibt (Entscheidung 9). */
    static String loeschText(Medium m) {
        long eingelagert = m.fassungen().stream().filter(f -> "BLOB".equals(f.speicherart())).count();
        long bytes = m.fassungen().stream().filter(f -> "BLOB".equals(f.speicherart()) && f.bytes() != null)
                .mapToLong(Fassung::bytes).sum();
        StringBuilder b = new StringBuilder("Das Medium " + m.kennung() + " – „" + m.titel() + "“ löschen?\n");
        b.append("Mit ihm gehen ").append(m.fassungen().size()).append(m.fassungen().size() == 1 ? " Fassung" : " Fassungen")
                .append(" und ").append(m.marken().size()).append(m.marken().size() == 1 ? " Marke" : " Marken").append(".");
        if (eingelagert > 0) {
            b.append("\n").append(eingelagert).append(eingelagert == 1 ? " eingelagerter Inhalt ist" : " eingelagerte"
                    + " Inhalte sind").append(" dann endgültig weg (").append(MedienDienst.groesse(bytes)).append(").");
        }
        b.append("\nDateien in den Ordnern bleiben.");
        if (m.mitTextdatei()) {
            b.append(" Auch die Textdatei ").append(m.textDatei()).append(" bleibt; ein Ladelauf legt das Medium"
                    + " wieder an.");
        }
        return b.toString();
    }

    // ------------------------------------------------------------------ Dialoge

    private Frame fenster() {
        java.awt.Window w = SwingUtilities.getWindowAncestor(blatt);
        return w instanceof Frame ? (Frame) w : null;
    }

    /** Liest die Quellen einmal je Sitzung und gibt sie weiter. */
    private void mitQuellen(Consumer<List<Quelle>> dann) {
        Sitzung s = sitzung;
        if (quellen != null || s == null) {
            dann.accept(quellen == null ? List.of() : quellen);
            return;
        }
        s.auftrag("Bibliothek: Quellen lesen", MedienDienst::quellen, q -> {
            if (s == sitzung) {
                quellen = q;
                dann.accept(q);
            }
        }, x -> melde(Protokoll.kurz(x), true));
    }

    private void dialog(Medienmaske.Modus modus) {
        Mediatabelle t = mediatabelle();
        Medium m = medium;
        if (gesperrt() || beschaeftigt || t == null || (modus != Medienmaske.Modus.NEU && m == null)) {
            return;
        }
        if (modus == Medienmaske.Modus.AENDERN && m.mitTextdatei()) {
            // Kern und eigene Spalten kommen aus der Textdatei: dort wird geändert
            texteditor();
            return;
        }
        Sitzung s = sitzung;
        mitQuellen(q -> Medienmaske.zeigen(fenster(), s, t, modus, modus == Medienmaske.Modus.NEU ? null : m, q,
                id -> {
                    nachAenderung(id, modus == Medienmaske.Modus.NEU ? "Medium angelegt." : modus
                            == Medienmaske.Modus.AENDERN ? "Medium gespeichert." : "Fassung hinzugefügt.",
                            modus == Medienmaske.Modus.NEU);
                    if (modus != Medienmaske.Modus.AENDERN) {
                        eigenschaftenErgaenzen(id);
                    }
                }));
    }

    /** Wie der Editor die Textdatei des Mediums öffnet: zum Bearbeiten, nur zum Lesen oder zum Anlegen. */
    static Texteditor.Modus editorModus(Medium m, List<Quelle> quellen) {
        if (!m.mitTextdatei()) {
            return Texteditor.Modus.ANLEGEN;
        }
        for (Quelle q : quellen) {
            if (q.name().equals(m.textQuelle())) {
                return q.schreibbar() ? Texteditor.Modus.BEARBEITEN : Texteditor.Modus.NUR_LESEN;
            }
        }
        return Texteditor.Modus.NUR_LESEN;
    }

    /** Öffnet den Editor für die Textdatei des gewählten Mediums; ohne Textdatei mit einem Vorschlag. */
    private void texteditor() {
        Mediatabelle t = mediatabelle();
        Medium m = medium;
        Sitzung s = sitzung;
        if (gesperrt() || beschaeftigt || t == null || m == null) {
            return;
        }
        Consumer<String> danach = wie -> nachAenderung(m.id(), wie, false);
        mitQuellen(q -> {
            Texteditor.Modus modus = editorModus(m, q);
            if (modus != Texteditor.Modus.ANLEGEN) {
                Texteditor.zeigen(fenster(), s, t.name(), m, modus, m.text(), danach);
                return;
            }
            s.auftrag("Bibliothek: Vorschlag für die Textdatei von " + m.kennung(),
                    a -> MedienDienst.textVorschlag(a, t.name(), m.id()),
                    vorschlag -> Texteditor.zeigen(fenster(), s, t.name(), m, modus, vorschlag, danach),
                    x -> melde(Protokoll.kurz(x), true));
        });
    }

    private void frageLoeschen() {
        Medium m = medium;
        if (m != null && Rueckfrage.ja(fenster(), loeschText(m), "Löschen")) {
            loesche();
        }
    }

    private void frageFassungName() {
        Fassung f = gewaehlteFassung();
        if (f == null) {
            return;
        }
        Kurzfeld n = new Kurzfeld("Bezeichnung", 320, false);
        n.setze(f.bezeichnung());
        JPanel p = new JPanel(new BorderLayout());
        p.setOpaque(false);
        p.add(n, BorderLayout.NORTH);
        p.setPreferredSize(new Dimension(360, 50));
        if (FOptionPane.showConfirmDialog(fenster(), p, "Fassung umbenennen", FOptionPane.OK_CANCEL_OPTION)
                == FOptionPane.YES_OPTION) {
            String neuerName = n.getText().trim();
            if (neuerName.isEmpty() || neuerName.length() > 100) {
                melde("Die Bezeichnung einer Fassung hat 1 bis 100 Zeichen.", true);
            } else if (!neuerName.equals(f.bezeichnung())) {
                fassungUmbenennen(neuerName);
            }
        }
    }

    private void frageFassungWeg() {
        Fassung f = gewaehlteFassung();
        if (f != null && Rueckfrage.ja(fenster(), "Die Fassung „" + f.bezeichnung() + "“ entfernen?\n" + ("BLOB".equals(
                f.speicherart()) ? "Ihr eingelagerter Inhalt ist dann endgültig weg" + (f.bytes() == null ? "" : " ("
                + MedienDienst.groesse(f.bytes()) + ")") + "." : "Die Datei oder Adresse selbst bleibt."),
                "Fassung entfernen")) {
            fassungEntfernen();
        }
    }

    private static void breiten(FTable t, int... breite) {
        for (int i = 0; i < breite.length && i < t.getColumnModel().getColumnCount(); i++) {
            t.getColumnModel().getColumn(i).setPreferredWidth(breite[i]);
        }
    }

    /**
     * Verteilt die Breite der Tabelle „Fassungen“ (seit 0.14.3): Jede Spalte bekommt, was ihr Kopf und ihre Werte
     * brauchen, der Ort den Rest. Ist das Blatt dafür zu schmal, entfallen Spalten, eine nach der anderen, bis die
     * übrigen passen – was fehlt, steht darunter bei der gewählten Fassung. Vorher schrumpften alle sieben Spalten, bis
     * keine mehr zu lesen war.
     */
    private void fassungenAuslegen() {
        FTable t = fassungenTabelle;
        if (t.getModel().getColumnCount() != KOPF_FASSUNGEN.length) {
            return;
        }
        if (t.getColumnCount() != KOPF_FASSUNGEN.length) {
            t.createDefaultColumnsFromModel();
        }
        int breite = t.getParent() == null ? 0 : t.getParent().getWidth();
        if (breite <= 0) {
            breiten(t, 44, 150, 66, 150, 310, 100, 84); // noch nicht ausgelegt: Der Rahmen meldet sich, wenn es so weit ist
            return;
        }
        int[] b = new int[KOPF_FASSUNGEN.length];
        int summe = 0;
        for (int i = 0; i < b.length; i++) {
            b[i] = bedarf(t, i);
            if (i == ORT) {
                b[i] = Math.min(b[i], ORT_MINDESTENS);
            }
            summe += b[i];
        }
        List<Integer> weg = new ArrayList<>();
        for (int i : ENTBEHRLICH) {
            if (summe > breite) {
                weg.add(i);
                summe -= b[i];
            }
        }
        int gibtNach = weg.contains(ORT) ? BEZEICHNUNG : ORT;
        b[gibtNach] = Math.max(40, b[gibtNach] + breite - summe);
        breiten(t, b);
        weg.sort(java.util.Comparator.reverseOrder());
        for (int i : weg) {
            t.removeColumn(t.getColumnModel().getColumn(i));
        }
    }

    /** Was eine Spalte braucht, damit weder ihr Kopf noch einer ihrer Werte gekürzt wird. */
    private static int bedarf(FTable t, int spalte) {
        int b = t.getTableHeader().getDefaultRenderer().getTableCellRendererComponent(t,
                t.getColumnModel().getColumn(spalte).getHeaderValue(), false, false, -1, spalte).getPreferredSize().width;
        for (int z = 0; z < t.getRowCount(); z++) {
            b = Math.max(b, t.prepareRenderer(t.getCellRenderer(z, spalte), z, spalte).getPreferredSize().width);
        }
        return b + 6;
    }

    private void blattZeigen(String name) {
        blattVorn = name;
        karten.show(stapel, name);
        for (int i = 0; i < reiter.length; i++) {
            reiter[i].setzeAktiv(BLAETTER[i].equals(name));
        }
    }

    /** Holt ein Blatt nach vorn, wie der Schalter es tut: Kern, Fassungen, Marken oder Text. */
    void reiter(String name) {
        blattZeigen(name);
    }

    // ------------------------------------------------------------------ Aufbau

    private void bauen() {
        blatt.setLayout(new BorderLayout(0, 14));
        blatt.setBorder(BorderFactory.createEmptyBorder(22, 28, 20, 28));

        JPanel kopf = new JPanel(new BorderLayout(0, 12));
        kopf.setOpaque(false);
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
        neu.setVariant(FButtonVariant.PRIMARY);
        aktualisieren.setVariant(FButtonVariant.GHOST);
        knoepfe.add(neu);
        knoepfe.add(aktualisieren);
        // gilt der ganzen Mediatabelle und steht deshalb hier, nicht im Blatt „Fassungen“ (seit F2)
        eigAlle.setVariant(FButtonVariant.GHOST);
        knoepfe.add(eigAlle);
        oben.add(knoepfe, BorderLayout.EAST);
        kopf.add(oben, BorderLayout.NORTH);

        JPanel leiste = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        leiste.setOpaque(false);
        tabellenwahl.betonen(false);
        suchfeld.setPreferredSize(new Dimension(300, 30));
        zurueck.setVariant(FButtonVariant.GHOST);
        weiter.setVariant(FButtonVariant.GHOST);
        leiste.add(tabellenwahl);
        leiste.add(suchfeld);
        leiste.add(bereich);
        leiste.add(zurueck);
        leiste.add(weiter);
        kopf.add(leiste, BorderLayout.SOUTH);
        blatt.add(kopf, BorderLayout.NORTH);

        FScrollPane links = new FScrollPane(liste);
        links.setPreferredSize(new Dimension(700, 200));
        blatt.add(links, BorderLayout.WEST);

        JPanel rechts = new JPanel(new BorderLayout(0, 10));
        rechts.setOpaque(false);
        rechts.setBorder(BorderFactory.createEmptyBorder(0, 18, 0, 0));
        JPanel detailKopf = new JPanel();
        detailKopf.setOpaque(false);
        detailKopf.setLayout(new BoxLayout(detailKopf, BoxLayout.Y_AXIS));
        // beide Zeilen brechen um, wenn das Fenster schmal ist: Kein Schalter darf abgeschnitten sein
        Umbruchleiste reiterZeile = new Umbruchleiste(6, 6, new Insets(0, 6, 0, 0));
        for (int i = 0; i < BLAETTER.length; i++) {
            String name = BLAETTER[i];
            reiter[i] = new Wahlknopf(name, null);
            reiter[i].addActionListener(e -> blattZeigen(name));
            reiterZeile.add(reiter[i]);
        }
        Umbruchleiste aktionen = new Umbruchleiste(8, 6, new Insets(0, 8, 0, 0));
        ansehen.setVariant(FButtonVariant.PRIMARY);
        ansehen.setToolTipText("Im Betrachter öffnen (Enter oder Doppelklick in der Liste)");
        aendern.setVariant(FButtonVariant.GHOST);
        loeschen.setVariant(FButtonVariant.DANGER);
        textKnopf.setVariant(FButtonVariant.GHOST);
        aktionen.add(ansehen);
        aktionen.add(aendern);
        aktionen.add(textKnopf);
        aktionen.add(loeschen);
        for (JComponent c : new JComponent[] {kopfName, kopfZeile, aktionen, reiterZeile}) {
            c.setAlignmentX(JComponent.LEFT_ALIGNMENT);
        }
        detailKopf.add(kopfName);
        detailKopf.add(Box.createVerticalStrut(3));
        detailKopf.add(kopfZeile);
        detailKopf.add(Box.createVerticalStrut(10));
        detailKopf.add(aktionen);
        detailKopf.add(Box.createVerticalStrut(12));
        detailKopf.add(reiterZeile);
        rechts.add(detailKopf, BorderLayout.NORTH);

        Stapel kernStapel = new Stapel(10, new Insets(10, 14, 14, 14));
        for (Feldliste f : new Feldliste[] {kern, eigene, textdatei, datensatz, fassungFelder}) {
            f.setzeNamenBreite(118);
        }
        abschnittVorschau.setVisible(false);
        vorschau.beiKlick(() -> ansehen(vorschau.fassung()));
        kernStapel.add(abschnittVorschau);
        kernStapel.add(new Abschnitt("Kern", kern));
        kernStapel.add(abschnittEigene);
        kernStapel.add(abschnittTextdatei);
        kernStapel.add(new Abschnitt("Datensatz", datensatz));

        // Blatt „Fassungen“: ein Stapel in einer Rollfläche, wie das Blatt „Kern“. Schalter, Tabelle und Felder
        // stehen untereinander in ihrer eigenen Höhe; reicht die Höhe des Fensters nicht, rollt das Blatt als Ganzes.
        // Vorher lagen sie in einem BorderLayout mit festem Fuß – in einem niedrigen Fenster schob der sich über
        // die Schalter.
        Stapel fassungenStapel = new Stapel(10, new Insets(10, 14, 14, 14));
        Umbruchleiste fassungKnoepfe = new Umbruchleiste(8, 6, new Insets(0, 0, 0, 0));
        fassungAnsehen.setToolTipText("Diese Fassung im Betrachter öffnen (Doppelklick in der Tabelle)");
        eigLesen.setToolTipText("Format, Maße, Dauer und Ton dieser Fassung neu lesen – die Datenbank über ORDX, eine"
                + " Adresse das Studio");
        eigAlle.setToolTipText("Für alle Fassungen dieser Mediatabelle nachholen, was fehlt oder nicht lesbar war");
        // erst, was die gewählte Fassung betrifft, dann Hinzufügen und Lesen: So stehen die sieben Schalter schon
        // bei 640 Punkten Breite in zwei Zeilen statt in dreien
        for (FButton b : new FButton[] {fassungAnsehen, fassungName, fassungHaupt, fassungWeg, fassungDazu, eigLesen,
            fassungUmlagern}) {
            b.setVariant(FButtonVariant.GHOST);
            fassungKnoepfe.add(b);
        }
        // die Tabelle ohne eigene Rollfläche: so hoch wie ihre Zeilen, das Mausrad rollt das Blatt
        JPanel fassungenRahmen = new JPanel(new BorderLayout());
        fassungenRahmen.setOpaque(false);
        fassungenRahmen.add(fassungenTabelle.getTableHeader(), BorderLayout.NORTH);
        fassungenRahmen.add(fassungenTabelle, BorderLayout.CENTER);
        fassungenRahmen.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                fassungenAuslegen();
            }
        });
        fassungenStapel.add(fassungKnoepfe);
        fassungenStapel.add(fassungenRahmen);
        fassungenStapel.add(new Abschnitt("Gewählte Fassung", fassungFelder));
        FScrollPane fassungenBlatt = new FScrollPane(fassungenStapel);

        JPanel markenBlatt = new JPanel(new BorderLayout(0, 8));
        markenBlatt.setOpaque(false);
        markenBlatt.add(markenZeile, BorderLayout.NORTH);
        markenBlatt.add(new FScrollPane(markenTabelle), BorderLayout.CENTER);

        stapel.setOpaque(false);
        stapel.add(new FScrollPane(kernStapel), BLAETTER[0]);
        stapel.add(fassungenBlatt, BLAETTER[1]);
        stapel.add(markenBlatt, BLAETTER[2]);
        stapel.add(new FScrollPane(text), BLAETTER[3]);
        rechts.add(stapel, BorderLayout.CENTER);
        blatt.add(rechts, BorderLayout.CENTER);
        blatt.add(meldung, BorderLayout.SOUTH);

        suchTakt.setRepeats(false);
        wahlTakt.setRepeats(false);
        aktualisieren.addActionListener(e -> aktualisieren());
        neu.addActionListener(e -> dialog(Medienmaske.Modus.NEU));
        ansehen.addActionListener(e -> ansehen());
        fassungAnsehen.addActionListener(e -> ansehen(gewaehlteFassung()));
        liste.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent e) {
                if (e.getClickCount() == 2 && e.getButton() == java.awt.event.MouseEvent.BUTTON1
                        && liste.rowAtPoint(e.getPoint()) >= 0) {
                    ansehen();
                }
            }
        });
        fassungenTabelle.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent e) {
                if (e.getClickCount() == 2 && e.getButton() == java.awt.event.MouseEvent.BUTTON1
                        && fassungenTabelle.rowAtPoint(e.getPoint()) >= 0) {
                    ansehen(gewaehlteFassung());
                }
            }
        });
        // Enter in der Liste öffnet das Medium, statt in die nächste Zeile zu gehen
        liste.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(javax.swing.KeyStroke.getKeyStroke(
                java.awt.event.KeyEvent.VK_ENTER, 0), "bibliothek.ansehen");
        liste.getActionMap().put("bibliothek.ansehen", new javax.swing.AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                ansehen();
            }
        });
        aendern.addActionListener(e -> dialog(Medienmaske.Modus.AENDERN));
        loeschen.addActionListener(e -> frageLoeschen());
        textKnopf.addActionListener(e -> texteditor());
        fassungDazu.addActionListener(e -> dialog(Medienmaske.Modus.FASSUNG));
        fassungName.addActionListener(e -> frageFassungName());
        fassungHaupt.addActionListener(e -> fassungZurHaupt());
        fassungWeg.addActionListener(e -> frageFassungWeg());
        eigLesen.addActionListener(e -> eigenschaftenLesen());
        eigAlle.addActionListener(e -> frageNachlesen());
        fassungUmlagern.setToolTipText("Diese Fassung einlagern oder als Datei in eine Quelle auslagern – dieselbe"
                + " Fassung, eine andere Speicherart");
        fassungUmlagern.addActionListener(e -> umlagernWaehlen());
        zurueck.addActionListener(e -> blaettern(-1));
        weiter.addActionListener(e -> blaettern(1));
        tabellenwahl.beobachten(() -> {
            if (!stelltEin) {
                waehleTabelle(tabellenwahl.gewaehlt());
            }
        });
        suchfeld.beiAenderung(() -> {
            if (!stelltEin) {
                suchTakt.restart();
            }
        });
        suchfeld.addActionListener(e -> sucheJetzt());
        liste.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && !stelltEin) {
                wahlTakt.restart();
            }
        });
        fassungenTabelle.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && !stelltEin) {
                zeigeFassung();
                schalter();
            }
        });
        blattZeigen(BLAETTER[0]);
        faerben();
    }

    private void faerben() {
        blatt.setBackground(Look.grund());
        titel.setFont(Look.schrift(FFontRole.DISPLAY).deriveFont(30f));
        titel.setForeground(Look.text());
        unterzeile.setFont(Look.schrift(FFontRole.BODY));
        bereich.setFont(Look.schrift(FFontRole.BODY));
        bereich.setForeground(Look.leise());
        kopfName.setFont(Look.schrift(FFontRole.BODY).deriveFont(Font.BOLD, 17f));
        kopfName.setForeground(Look.text());
        kopfZeile.setFont(Look.schrift(FFontRole.BODY));
        kopfZeile.setForeground(Look.leise());
        markenZeile.setFont(Look.schrift(FFontRole.BODY));
        markenZeile.setForeground(Look.leise());
        meldung.setFont(Look.schrift(FFontRole.BODY));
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
            // erst lesen, wenn das Modul zu sehen ist
            addHierarchyListener(e -> {
                if ((e.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) != 0 && isShowing() && veraltet
                        && sitzung != null && !laedtKatalog) {
                    aktualisieren();
                }
            });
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
