package com.dan.mediadbstudio.betrachter;

import com.dan.fbutton.FButton;
import com.dan.fbutton.FButtonVariant;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.mediadbstudio.betrachter.Inhaltsdienst.Darstellung;
import com.dan.mediadbstudio.betrachter.Inhaltsdienst.Inhalt;
import com.dan.mediadbstudio.betrachter.bild.BildAnsicht;
import com.dan.mediadbstudio.betrachter.dokument.DokumentAnsicht;
import com.dan.mediadbstudio.betrachter.wiedergabe.FilmAnsicht;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Fassung;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Medium;
import com.dan.mediadbstudio.bibliothek.MedienDienst;
import com.dan.mediadbstudio.oberflaeche.Auswahlpille;
import com.dan.mediadbstudio.oberflaeche.Look;
import com.dan.mediadbstudio.oberflaeche.Schalterleiste;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Mediatabelle;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.Font;
import java.util.ArrayList;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * Ein Reiter des Betrachters: ein Medium mit der Fassung, die gerade zu sehen ist. Oben Titel und eine Zeile zur
 * Fassung, rechts die Wahl der Fassung und die Schalter „Neu holen“, „Extern öffnen“ und „Speichern unter …“, in der
 * Mitte die Ansicht – Bild, Dokument, Film und Ton oder eine {@link Kennkarte} –, unten die Meldezeile. Geholt und gelesen wird im
 * {@link BetrachterModul}; der Reiter zeigt nur.
 */
public final class Reiter extends JPanel {

    private static final long serialVersionUID = 1L;
    /** Bis zu dieser Größe behält der Reiter den geholten Inhalt für „Speichern unter …“ und „Extern öffnen“. */
    static final int MERKEN_BIS = 16 * 1024 * 1024;

    private final transient Mediatabelle tabelle;
    private transient Medium medium;
    private transient Fassung fassung;
    private transient Inhalt inhalt;
    private transient Fassung inhaltVon;
    private Darstellung darstellung = Darstellung.SONSTIGES;
    private volatile int lauf;
    private Long stelle;
    /** Stand neben dem letzten Film dieses Reiters der gesprochene Text statt der Kapitel? */
    private boolean gesprochenerText;
    private boolean beschaeftigt;
    private boolean still;
    private JComponent ansicht;
    private transient java.awt.image.BufferedImage plakat;
    private long plakatVon = -1;

    private final JLabel titel = new JLabel(" ");
    private final JLabel zeile = new JLabel(" ");
    private final JLabel meldung = new JLabel(" ");
    final Auswahlpille fassungswahl = new Auswahlpille("Fassung");
    final FButton neu = new FButton("Neu holen");
    final FButton extern = new FButton("Extern öffnen");
    final FButton speichern = new FButton("Speichern unter …");
    private final JPanel mitte = new JPanel(new BorderLayout());
    private final transient FTheme.ThemeListener themenBeobachter = t -> faerben();
    private transient Runnable beiFassung = () -> { };

    Reiter(Mediatabelle tabelle, Medium medium, Fassung fassung) {
        super(new BorderLayout());
        this.tabelle = tabelle;
        this.medium = medium;
        this.fassung = fassung;
        setOpaque(true);

        JPanel kopf = new JPanel(new BorderLayout(12, 0));
        kopf.setOpaque(false);
        kopf.setBorder(BorderFactory.createEmptyBorder(10, 14, 8, 10));
        JPanel texte = new JPanel();
        texte.setOpaque(false);
        texte.setLayout(new BoxLayout(texte, BoxLayout.Y_AXIS));
        texte.add(titel);
        texte.add(Box.createVerticalStrut(3));
        texte.add(zeile);
        kopf.add(texte, BorderLayout.CENTER);
        JPanel knoepfe = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 4));
        knoepfe.setOpaque(false);
        fassungswahl.betonen(false);
        for (FButton b : new FButton[] {neu, extern, speichern}) {
            b.setVariant(FButtonVariant.GHOST);
            b.setFocusable(false);
        }
        neu.setToolTipText("Das Medium neu aus der Datenbank lesen und die Fassung neu holen");
        extern.setToolTipText("Den Inhalt in die Zwischenablage des Studios legen und mit dem Programm öffnen, das"
                + " Windows dafür vorsieht");
        speichern.setToolTipText("Den Inhalt der Fassung in eine Datei schreiben (Strg+S)");
        knoepfe.add(fassungswahl);
        knoepfe.add(neu);
        knoepfe.add(extern);
        knoepfe.add(speichern);
        kopf.add(knoepfe, BorderLayout.EAST);
        add(kopf, BorderLayout.NORTH);

        mitte.setOpaque(false);
        add(mitte, BorderLayout.CENTER);
        meldung.setBorder(BorderFactory.createEmptyBorder(6, 14, 8, 14));
        add(meldung, BorderLayout.SOUTH);

        fassungswahl.beobachten(() -> {
            if (!still) {
                Fassung f = fassung(fassungswahl.gewaehlt());
                if (f != null && (this.fassung == null || f.id() != this.fassung.id())) {
                    this.fassung = f;
                    kopfZeigen();
                    beiFassung.run();
                }
            }
        });
        kopfZeigen();
        faerben();
    }

    @Override
    public void addNotify() {
        super.addNotify();
        FTheme.getInstance().addThemeListener(themenBeobachter);
        faerben();
    }

    @Override
    public void removeNotify() {
        FTheme.getInstance().removeThemeListener(themenBeobachter);
        super.removeNotify();
    }

    private void faerben() {
        setBackground(Look.grund());
        titel.setFont(Look.schrift(FFontRole.BODY).deriveFont(Font.BOLD, 17f));
        titel.setForeground(Look.text());
        zeile.setFont(Look.schrift(FFontRole.BODY));
        zeile.setForeground(Look.leise());
        meldung.setFont(Look.schrift(FFontRole.BODY));
        repaint();
    }

    // ------------------------------------------------------------------ Medium und Fassung

    public Mediatabelle tabelle() {
        return tabelle;
    }

    public Medium medium() {
        return medium;
    }

    /** Die Fassung, die der Reiter zeigt; {@code null}, wenn das Medium keine hat. */
    public Fassung fassung() {
        return fassung;
    }

    /** Zeigt der Reiter dieses Medium dieser Mediatabelle? */
    boolean zeigt(String tabellenName, long mediumId) {
        return tabelle.name().equals(tabellenName) && medium.id() == mediumId;
    }

    /**
     * Übernimmt den neuen Stand des Mediums. Die Fassung bleibt, wenn es sie noch gibt; sonst gilt die Hauptfassung.
     *
     * @return hat sich die gezeigte Fassung geändert (eine andere, oder dieselbe mit anderem Inhalt oder Ort)?
     */
    boolean setzeMedium(Medium neuesMedium) {
        Fassung vorher = fassung;
        medium = neuesMedium;
        Fassung jetzt = vorher == null ? null : fassung(String.valueOf(vorher.id()));
        fassung = jetzt != null ? jetzt : haupt(neuesMedium);
        kopfZeigen();
        // neu gelesene Eigenschaften sind kein anderer Inhalt: Dafür wird nichts neu geladen
        return vorher == null ? fassung != null : !ohneEigenschaften(vorher).equals(ohneEigenschaften(fassung));
    }

    private static Fassung ohneEigenschaften(Fassung f) {
        return f == null ? null : new Fassung(f.id(), f.bezeichnung(), f.haupt(), f.speicherart(), f.quelle(),
                f.datei(), f.url(), f.dateiname(), f.mime(), f.bytes(), f.sha256(), f.position(), f.angelegt(),
                f.geaendert());
    }

    /** Wählt eine Fassung des Mediums, wie die Pille es tut. */
    void waehle(Fassung f) {
        if (f != null && fassung(String.valueOf(f.id())) != null) {
            fassung = fassung(String.valueOf(f.id()));
            kopfZeigen();
        }
    }

    void beiFassung(Runnable r) {
        beiFassung = r;
    }

    private Fassung fassung(String id) {
        if (id != null) {
            for (Fassung f : medium.fassungen()) {
                if (String.valueOf(f.id()).equals(id)) {
                    return f;
                }
            }
        }
        return null;
    }

    /** Die Hauptfassung eines Mediums, sonst seine erste; {@code null} ohne Fassungen. */
    static Fassung haupt(Medium m) {
        for (Fassung f : m.fassungen()) {
            if (f.haupt()) {
                return f;
            }
        }
        return m.fassungen().isEmpty() ? null : m.fassungen().get(0);
    }

    /** Die Zeile unter dem Titel: Mediatabelle, Kennung, Fassung, Ort, Typ, Größe und Eigenschaften. */
    String kopfzeile() {
        return zeile.getText();
    }

    private void kopfZeigen() {
        titel.setText(medium.titel() == null || medium.titel().isBlank() ? medium.kennung() : medium.titel());
        Fassung f = fassung;
        StringBuilder z = new StringBuilder(tabelle.name()).append(" · ").append(medium.kennung());
        if (f == null) {
            z.append(" · keine Fassung");
        } else {
            z.append(" · Fassung „").append(f.bezeichnung()).append("“").append(f.haupt() ? " (Hauptfassung)" : "")
                    .append(" · ").append(BibliothekDienst.speicherText(f.speicherart())).append(": ").append(f.ort());
            if (f.mime() != null) {
                z.append(" · ").append(f.mime());
            }
            if (f.bytes() != null) {
                z.append(" · ").append(MedienDienst.groesse(f.bytes()));
            }
            // was ORDX über die Datei herausgefunden hat (seit E3): Maße, Dauer, Format
            String eig = f.eig().kurz();
            if (!eig.isEmpty()) {
                z.append(" · ").append(eig);
            }
        }
        zeile.setText(z.toString());
        zeile.setToolTipText(z.toString());
        List<Schalterleiste.Schalter> werte = new ArrayList<>();
        for (Fassung x : medium.fassungen()) {
            werte.add(new Schalterleiste.Schalter(String.valueOf(x.id()), x.bezeichnung() + " · "
                    + BibliothekDienst.speicherText(x.speicherart())));
        }
        still = true;
        try {
            fassungswahl.setzen(werte);
            if (f != null) {
                fassungswahl.waehle(String.valueOf(f.id()));
            }
        } finally {
            still = false;
        }
        fassungswahl.setVisible(werte.size() > 1);
        schalter();
    }

    private void schalter() {
        boolean da = fassung != null && !beschaeftigt;
        neu.setEnabled(!beschaeftigt);
        extern.setEnabled(da);
        speichern.setEnabled(da);
        fassungswahl.setEnabled(!beschaeftigt);
    }

    // ------------------------------------------------------------------ Ansicht

    /** Beginnt ein neues Holen: Was noch unterwegs ist, gilt nicht mehr. */
    int neuerLauf() {
        inhalt = null;
        inhaltVon = null;
        return ++lauf;
    }

    /** Die Nummer des laufenden Holens; von jedem Faden lesbar. */
    int lauf() {
        return lauf;
    }

    /** Merkt die Stelle, an der die Wiedergabe beginnen soll, sobald sie steht (seit E2); {@code null} vergisst sie. */
    void merkeStelle(Long abMs) {
        stelle = abMs;
    }

    /** Die gemerkte Stelle – einmal; danach ist sie vergessen. */
    Long nimmStelle() {
        Long s = stelle;
        stelle = null;
        return s;
    }

    /** Der Reiter wird geschlossen: Was noch unterwegs ist, gilt nicht mehr, und was spielt, hört auf. */
    void zu() {
        lauf++;
        if (ansicht instanceof FilmAnsicht f) {
            f.schliessen();
        }
    }

    void setzeDarstellung(Darstellung d) {
        darstellung = d;
    }

    public Darstellung darstellung() {
        return darstellung;
    }

    void zeige(JComponent c) {
        if (ansicht instanceof FilmAnsicht f && f != c) {
            if (!f.markenliste().leer()) {
                gesprochenerText = !f.markenliste().zeigtKapitel();
            }
            // die Wiedergabe davor gibt ihren Abspieler frei – und die Verbindung, aus der er liest
            f.schliessen();
        }
        if (c instanceof FilmAnsicht neu && gesprochenerText) {
            // nach einem Wechsel der Fassung steht dieselbe Liste neben dem Bild wie davor (seit 0.14.4)
            neu.markenliste().zeige(false);
        }
        ansicht = c;
        mitte.removeAll();
        mitte.add(c, BorderLayout.CENTER);
        mitte.revalidate();
        mitte.repaint();
    }

    /**
     * Merkt den geholten Inhalt der gezeigten Fassung – „Speichern unter …“ schreibt ihn, ohne neu zu holen. Über
     * {@link #MERKEN_BIS} merkt sich der Reiter nichts: Zwölf Reiter sollen nicht zwölfmal 64 MB halten.
     */
    void setzeInhalt(Inhalt i) {
        inhalt = i != null && i.daten() != null && i.daten().length > MERKEN_BIS ? null : i;
        inhaltVon = fassung;
    }

    /** Der geholte Inhalt der gezeigten Fassung, wenn er im Speicher liegt; sonst {@code null}. */
    Inhalt inhalt() {
        return inhalt != null && inhalt.daten() != null && inhaltVon != null && ohneEigenschaften(inhaltVon).equals(ohneEigenschaften(fassung)) ? inhalt
                : null;
    }

    void setzeBeschaeftigt(boolean ja) {
        beschaeftigt = ja;
        schalter();
    }

    boolean beschaeftigt() {
        return beschaeftigt;
    }

    void melde(String text, boolean fehler) {
        meldung.setText(text == null || text.isEmpty() ? " " : text);
        meldung.setForeground(fehler ? Look.fehler() : Look.leise());
        meldung.setToolTipText(text == null || text.isEmpty() ? null : text);
    }

    /** Meldung einer Ansicht (Zeichensatz, Verweis); {@code null} leert. */
    void melde(String text) {
        melde(text, false);
    }

    // ------------------------------------------------------------------ für Modul und Prüfklassen

    public JComponent ansicht() {
        return ansicht;
    }

    public BildAnsicht bild() {
        return ansicht instanceof BildAnsicht b ? b : null;
    }

    public DokumentAnsicht dokument() {
        return ansicht instanceof DokumentAnsicht d ? d : null;
    }

    /** Merkt das Plakat des Mediums mit der Fassung, aus der es stammt – ein Wechsel der Fassung holt es nicht neu. */
    void setzePlakat(long fassungId, java.awt.image.BufferedImage bild) {
        plakatVon = fassungId;
        plakat = bild;
    }

    /** Das gemerkte Plakat, wenn es aus dieser Fassung stammt; sonst {@code null}. */
    java.awt.image.BufferedImage plakat(long fassungId) {
        return plakatVon == fassungId ? plakat : null;
    }

    /** Film oder Ton, wenn der Reiter gerade einen zeigt; sonst {@code null}. */
    public FilmAnsicht film() {
        return ansicht instanceof FilmAnsicht f ? f : null;
    }

    public Kennkarte karte() {
        return ansicht instanceof Kennkarte k ? k : null;
    }

    /** Worauf die Zoom-Tasten wirken, oder {@code null}. */
    Zoombar zoombar() {
        if (ansicht instanceof BildAnsicht b) {
            return b.zoombar();
        }
        return ansicht instanceof DokumentAnsicht d ? d.zoombar() : null;
    }

    public String titel() {
        return titel.getText();
    }

    public String zeile() {
        return zeile.getText();
    }

    public String meldung() {
        return meldung.getText();
    }

    /** Die Beschriftung des Reiters in der Leiste: die Kennung, lange von hinten gekürzt. */
    String reitertitel() {
        String k = medium.kennung();
        return k.length() > 26 ? "…" + k.substring(k.length() - 25) : k;
    }
}
