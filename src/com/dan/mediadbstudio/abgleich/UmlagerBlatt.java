package com.dan.mediadbstudio.abgleich;

import com.dan.fbutton.FButton;
import com.dan.fbutton.FButtonVariant;
import com.dan.fscrollpane.FScrollPane;
import com.dan.ftable.FTable;
import com.dan.mediadbstudio.abgleich.AbgleichDienst.Ergebnis;
import com.dan.mediadbstudio.abgleich.UmlagerDienst.Kandidat;
import com.dan.mediadbstudio.bibliothek.MedienDienst;
import com.dan.mediadbstudio.oberflaeche.Auswahlpille;
import com.dan.mediadbstudio.oberflaeche.Look;
import com.dan.mediadbstudio.oberflaeche.Rueckfrage;
import com.dan.mediadbstudio.oberflaeche.Schalterleiste;
import com.dan.mediadbstudio.oberflaeche.Spaltenbreite;
import com.dan.mediadbstudio.oberflaeche.Umbruchleiste;
import com.dan.mediadbstudio.protokoll.Protokoll;
import com.dan.mediadbstudio.verbindung.Sitzung;
import java.awt.BorderLayout;
import java.awt.Insets;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.swing.AbstractAction;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;

/**
 * Das Blatt „Umlagern“ im Modul Abgleich (Stufe F2): die Fassungen einer Mediatabelle, ein Ziel – einlagern oder
 * auslagern in eine Quelle zum Schreiben – und ein Lauf über die gewählten Fassungen. Jede Fassung ist ihre eigene
 * Transaktion; ein Fehler hält die übrigen nicht auf, und „Abbrechen“ hört nach der laufenden Fassung auf.
 *
 * <p>Gewählt ist anfangs nichts. Was sich in die gewählte Richtung nicht umlagern lässt, ist nicht wählbar, und der
 * Hinweis sagt warum. „Protokoll“ zeigt statt der Fassungen, was die Datenbank über das Umlagern festgehalten hat –
 * auch das, was scheiterte.</p>
 */
final class UmlagerBlatt extends JPanel {

    private static final long serialVersionUID = 1L;
    static final String ALLE = "#ALLE";
    static final String EIN = "#EIN";
    private static final Object[] KOPF = {"Wahl", "Medium", "Fassung", "Speicherart", "Ort", "Größe", "Hinweis"};
    private static final Object[] KOPF_PROTOKOLL = {"Zeit", "Medium", "Fassung", "Weg", "Von", "Nach", "Größe",
        "Ergebnis", "Meldung"};
    private static final int PROTOKOLL_ZEILEN = 500;

    /** Wohin eine Meldung geht. */
    interface Melder {
        void melde(String text, boolean fehler);
    }

    final Schalterleiste arten = new Schalterleiste(true);
    final Auswahlpille zielwahl = new Auswahlpille("Ziel");
    final FButton los = new FButton("Umlagern");
    final FButton alleWaehlen = new FButton("Alle wählen");
    final FButton abbrechen = new FButton("Abbrechen");
    final FButton protokoll = new FButton("Protokoll");
    final FTable tabelle = Spaltenbreite.lesbar();

    private final transient Melder melder;
    private final transient Runnable geaendert;
    private transient Sitzung sitzung;
    private String mediatabelle;
    private List<Kandidat> alle = List.of();
    private List<Kandidat> gezeigt = List.of();
    private List<String> schreibquellen = List.of();
    private List<UmlagerDienst.Eintrag> eintraege = List.of();
    private boolean protokollSicht;
    private final Set<Long> markiert = new HashSet<>();
    private boolean gelesen;
    private boolean laedt;
    private boolean laeuft;
    private boolean stellt;
    private volatile boolean abbruch;
    private int ladungen;
    /** Von außen gewünscht (seit F3): welche Speicherart zu sehen ist, oder das Protokoll; gilt nach dem Lesen. */
    private String artWunsch;
    private boolean protokollWunsch;

    UmlagerBlatt(Melder melder, Runnable geaendert) {
        this.melder = melder;
        this.geaendert = geaendert;
        bauen();
    }

    // ------------------------------------------------------------------ Zustand (auch für die Prüfklassen)

    boolean arbeitet() {
        return laedt || laeuft;
    }

    boolean laeuft() {
        return laeuft;
    }

    int ladungen() {
        return ladungen;
    }

    List<Kandidat> kandidaten() {
        return alle;
    }

    List<Kandidat> gezeigteKandidaten() {
        return gezeigt;
    }

    Set<Long> markiert() {
        return markiert;
    }

    boolean protokollSicht() {
        return protokollSicht;
    }

    List<UmlagerDienst.Eintrag> eintraege() {
        return eintraege;
    }

    boolean einlagern() {
        return EIN.equals(zielwahl.gewaehlt()) || zielwahl.gewaehlt() == null;
    }

    /** Die Quelle, in die ausgelagert wird; {@code null}, wenn eingelagert wird. */
    String zielquelle() {
        return einlagern() ? null : zielwahl.gewaehlt();
    }

    // ------------------------------------------------------------------ lesen

    /** Eine andere Sitzung oder Mediatabelle: Das Blatt vergisst, was es wusste, und liest beim nächsten Zeigen. */
    void setze(Sitzung s, String tabelleName) {
        boolean andere = s != sitzung || tabelleName == null || !tabelleName.equals(mediatabelle);
        sitzung = s;
        mediatabelle = tabelleName;
        if (andere) {
            alle = List.of();
            eintraege = List.of();
            protokollSicht = false;
            markiert.clear();
            gelesen = false;
            laedt = false;
            laeuft = false;
            fuelle();
        }
    }

    /** Was das Blatt zeigt, ist überholt (die Mediatabelle hat sich geändert): beim nächsten Zeigen neu lesen. */
    void veraltet() {
        gelesen = false;
    }

    /**
     * Was nach dem nächsten Lesen zu sehen sein soll: die Fassungen einer Speicherart ({@code null}: alle) oder das
     * Protokoll.
     */
    void wuensche(String speicherart, boolean protokoll) {
        artWunsch = speicherart == null ? ALLE : speicherart;
        protokollWunsch = protokoll;
        protokollSicht = false;
    }

    /** Wird gezeigt: lesen, wenn noch nicht gelesen. */
    void gezeigt() {
        if (!gelesen && !arbeitet()) {
            lies(null);
        }
    }

    void lies(String danach) {
        Sitzung s = sitzung;
        String t = mediatabelle;
        if (s == null || s.geschlossen() || t == null) {
            alle = List.of();
            fuelle();
            return;
        }
        laedt = true;
        schalter();
        s.auftrag("Umlagern: Fassungen von " + t + " lesen", a -> new Object[] {UmlagerDienst.kandidaten(a, t),
            UmlagerDienst.schreibquellen(a)}, e -> {
                laedt = false;
                if (s != sitzung || !t.equals(mediatabelle)) {
                    return;
                }
                @SuppressWarnings("unchecked")
                List<Kandidat> k = (List<Kandidat>) e[0];
                @SuppressWarnings("unchecked")
                List<String> q = (List<String>) e[1];
                alle = k;
                schreibquellen = q;
                Set<Long> da = new HashSet<>();
                for (Kandidat x : k) {
                    da.add(x.fassungId());
                }
                markiert.retainAll(da);
                gelesen = true;
                ladungen++;
                pillen();
                fuelle();
                if (danach != null) {
                    melder.melde(danach, false);
                }
                if (protokollWunsch) {
                    protokollWunsch = false;
                    protokollZeigen(true);
                }
            }, x -> {
                laedt = false;
                if (s != sitzung) {
                    return;
                }
                gelesen = true;
                ladungen++;
                Protokoll.fehler("Umlagern: Lesen gescheitert", x);
                melder.melde("Lesen gescheitert: " + Protokoll.kurz(x), true);
                fuelle();
            });
    }

    private void pillen() {
        stellt = true;
        try {
            int verweise = 0;
            int drinnen = 0;
            int adressen = 0;
            for (Kandidat k : alle) {
                if (UmlagerDienst.BFILE.equals(k.speicherart())) {
                    verweise++;
                } else if (UmlagerDienst.BLOB.equals(k.speicherart())) {
                    drinnen++;
                } else {
                    adressen++;
                }
            }
            String art = artWunsch != null ? artWunsch : arten.gewaehlt();
            artWunsch = null;
            arten.setzen(List.of(new Schalterleiste.Schalter(ALLE, "Alle", null, alle.size()),
                    new Schalterleiste.Schalter(UmlagerDienst.BFILE, "Verweise", Look.primaer(), verweise),
                    new Schalterleiste.Schalter(UmlagerDienst.BLOB, "Eingelagert", Look.ok(), drinnen),
                    new Schalterleiste.Schalter(UmlagerDienst.URL, "Adressen", Look.warnung(), adressen)));
            arten.setzeAn(Set.of(art == null ? ALLE : art));
            String ziel = zielwahl.gewaehlt();
            List<Schalterleiste.Schalter> z = new ArrayList<>();
            z.add(new Schalterleiste.Schalter(EIN, "in die Datenbank einlagern"));
            for (String q : schreibquellen) {
                z.add(new Schalterleiste.Schalter(q, "als Datei nach " + q + " auslagern"));
            }
            zielwahl.setzen(z);
            zielwahl.waehle(ziel != null && (EIN.equals(ziel) || schreibquellen.contains(ziel)) ? ziel : EIN);
        } finally {
            stellt = false;
        }
    }

    // ------------------------------------------------------------------ zeigen

    /** Wechselt zwischen den Fassungen und dem Protokoll der Datenbank. */
    void protokollZeigen(boolean an) {
        Sitzung s = sitzung;
        String t = mediatabelle;
        if (!an || s == null || s.geschlossen() || t == null) {
            protokollSicht = false;
            fuelle();
            return;
        }
        if (arbeitet()) {
            return;
        }
        laedt = true;
        schalter();
        s.auftrag("Umlagern: Protokoll von " + t + " lesen", a -> UmlagerDienst.protokoll(a, t, PROTOKOLL_ZEILEN),
                e -> {
                    laedt = false;
                    if (s != sitzung || !t.equals(mediatabelle)) {
                        return;
                    }
                    eintraege = e;
                    protokollSicht = true;
                    ladungen++;
                    fuelle();
                    melder.melde(e.isEmpty() ? "In " + t + " wurde noch nichts umgelagert." : null, false);
                }, x -> {
                    laedt = false;
                    if (s != sitzung) {
                        return;
                    }
                    ladungen++;
                    Protokoll.fehler("Umlagern: Protokoll lesen gescheitert", x);
                    melder.melde("Protokoll lesen gescheitert: " + Protokoll.kurz(x), true);
                    fuelle();
                });
    }

    private void fuelleProtokoll() {
        gezeigt = List.of();
        Object[][] daten = new Object[eintraege.size()][];
        for (int i = 0; i < eintraege.size(); i++) {
            UmlagerDienst.Eintrag e = eintraege.get(i);
            daten[i] = new Object[] {e.zeit(), e.kennung() == null ? "–" : e.kennung(), e.bezeichnung() == null ? "–"
                : e.bezeichnung(), (e.von() == null ? "?" : art(e.von())) + " → " + art(e.nach()), e.herkunft() == null
                ? "" : e.herkunft(), e.ziel() == null ? "" : e.ziel(), e.bytes() == null ? "–" : MedienDienst.groesse(
                e.bytes()), e.gut() ? "in Ordnung" : "gescheitert", e.meldung() == null ? "" : e.meldung()};
        }
        tabelle.setData(KOPF_PROTOKOLL, daten);
        if (tabelle.getColumnModel().getColumnCount() > 0) {
            // Zeit, Fassung, Weg, Größe und Ergebnis ganz; Medium, Von, Nach und Meldung teilen sich den Rest
            Spaltenbreite.festhalten(tabelle, 0, 2, 3, 6, 7);
            Spaltenbreite.wuenschen(tabelle, 1, 260);
            Spaltenbreite.wuenschen(tabelle, 4, 300);
            Spaltenbreite.wuenschen(tabelle, 5, 300);
            Spaltenbreite.wuenschen(tabelle, 8, 420);
        }
        schalter();
    }

    private void fuelle() {
        if (protokollSicht) {
            fuelleProtokoll();
            return;
        }
        String art = arten.gewaehlt();
        boolean ein = einlagern();
        List<Kandidat> zeige = new ArrayList<>();
        for (Kandidat k : alle) {
            if (art == null || ALLE.equals(art) || art.equals(k.speicherart())) {
                zeige.add(k);
            }
        }
        // was sich in diese Richtung nicht umlagern lässt, ist auch nicht mehr gewählt
        for (Kandidat k : alle) {
            if (k.hindernis(ein) != null) {
                markiert.remove(k.fassungId());
            }
        }
        gezeigt = zeige;
        Object[][] daten = new Object[zeige.size()][];
        for (int i = 0; i < zeige.size(); i++) {
            Kandidat k = zeige.get(i);
            String h = k.hindernis(ein);
            daten[i] = new Object[] {wahl(k, ein), k.kennung() + (k.titel() == null ? "" : " · " + k.titel()),
                k.bezeichnung() + (k.haupt() ? " · Hauptfassung" : ""), art(k.speicherart()), k.ort(), k.bytes() == null
                ? "–" : MedienDienst.groesse(k.bytes()), h == null ? "" : Character.toUpperCase(h.charAt(0))
                + h.substring(1) + "."};
        }
        tabelle.setData(KOPF, daten);
        if (tabelle.getColumnModel().getColumnCount() > 0) {
            // Fassung, Speicherart und Größe ganz; Medium, Ort und Hinweis teilen sich den Rest
            Spaltenbreite.festhalten(tabelle, 2, 3, 5);
            Spaltenbreite.wuenschen(tabelle, 1, 340);
            Spaltenbreite.wuenschen(tabelle, 4, 380);
            Spaltenbreite.wuenschen(tabelle, 6, 420);
            tabelle.getColumnModel().getColumn(0).setMinWidth(60);
            tabelle.getColumnModel().getColumn(0).setMaxWidth(60);
        }
        schalter();
    }

    static String art(String speicherart) {
        return UmlagerDienst.BFILE.equals(speicherart) ? "Verweis" : UmlagerDienst.BLOB.equals(speicherart)
                ? "Eingelagert" : "Adresse";
    }

    private String wahl(Kandidat k, boolean ein) {
        return k.hindernis(ein) != null ? "" : markiert.contains(k.fassungId()) ? AbgleichModul.GEWAEHLT
                : AbgleichModul.WAEHLBAR;
    }

    /** Wählt eine Zeile, die sich umlagern lässt, oder nimmt die Wahl zurück. */
    void kippe(int zeile) {
        if (protokollSicht || zeile < 0 || zeile >= gezeigt.size() || arbeitet()) {
            return;
        }
        Kandidat k = gezeigt.get(zeile);
        if (k.hindernis(einlagern()) != null) {
            return;
        }
        if (!markiert.remove(k.fassungId())) {
            markiert.add(k.fassungId());
        }
        tabelle.getModel().setValueAt(wahl(k, einlagern()), zeile, 0);
        tabelle.repaint();
        schalter();
    }

    /** Wählt alle gezeigten Fassungen, die sich umlagern lassen – oder keine, wenn schon alle gewählt sind. */
    void alleWaehlen() {
        if (arbeitet() || protokollSicht) {
            return;
        }
        List<Long> moeglich = new ArrayList<>();
        for (Kandidat k : gezeigt) {
            if (k.hindernis(einlagern()) == null) {
                moeglich.add(k.fassungId());
            }
        }
        if (!moeglich.isEmpty() && markiert.containsAll(moeglich)) {
            markiert.removeAll(moeglich);
        } else {
            markiert.addAll(moeglich);
        }
        fuelle();
    }

    /** Die gewählten Fassungen, die sich in die gewählte Richtung umlagern lassen. */
    List<Kandidat> gewaehlte() {
        List<Kandidat> l = new ArrayList<>();
        for (Kandidat k : alle) {
            if (markiert.contains(k.fassungId()) && k.hindernis(einlagern()) == null) {
                l.add(k);
            }
        }
        return l;
    }

    void schalter() {
        boolean frei = sitzung != null && !sitzung.geschlossen() && mediatabelle != null && !arbeitet();
        int n = gewaehlte().size();
        los.setEnabled(frei && n > 0 && !protokollSicht);
        los.setText(n > 0 ? (einlagern() ? "Einlagern (" : "Auslagern (") + n + ")" : "Umlagern");
        alleWaehlen.setEnabled(frei && !gezeigt.isEmpty() && !protokollSicht);
        protokoll.setEnabled(frei);
        protokoll.setText(protokollSicht ? "Fassungen" : "Protokoll");
        arten.setEnabled(!protokollSicht);
        abbrechen.setEnabled(laeuft && !abbruch);
        abbrechen.setVisible(laeuft);
        zielwahl.setEnabled(frei && !protokollSicht);
        geaendert.run();
    }

    // ------------------------------------------------------------------ tun

    /** Fragt nach und lagert dann um. */
    void frage() {
        List<Kandidat> wen = gewaehlte();
        if (wen.isEmpty() || arbeitet() || protokollSicht) {
            return;
        }
        long bytes = 0;
        for (Kandidat k : wen) {
            bytes += k.bytes() == null ? 0 : k.bytes();
        }
        if (Rueckfrage.ja(SwingUtilities.getWindowAncestor(this), frage(wen.size(), bytes, zielquelle()), einlagern() ? "Einlagern" : "Auslagern")) {
            umlagern();
        }
    }

    /**
     * Die Rückfrage vor dem Umlagern.
     *
     * @param quelle wohin ausgelagert wird; {@code null}: in die Datenbank einlagern
     */
    static String frage(int fassungen, long bytes, String quelle) {
        boolean eine = fassungen == 1;
        String wie = fassungen + (eine ? " Fassung" : " Fassungen") + (bytes > 0 ? " (" + MedienDienst.groesse(bytes)
                + ")" : "");
        return quelle == null ? wie + " in die Datenbank einlagern?\n\nDie Datenbank liest " + (eine ? "die" : "jede")
                + " Datei und vergleicht sie mit der SHA-256 der Fassung. " + (eine ? "Die Datei bleibt liegen; eine"
                + " Adresse ruft das Studio dafür ab." : "Die Dateien bleiben liegen; Adressen ruft das Studio dafür ab.")
                : wie + " als " + (eine ? "Datei" : "Dateien") + " nach " + quelle + " auslagern?\n\nDie Datenbank schreibt "
                + (eine ? "die" : "jede") + " Datei, liest sie wieder und vergleicht; erst dann leert sie den eingelagerten"
                + " Inhalt. Überschrieben wird nichts.";
    }

    /** Lagert die gewählten Fassungen um, ohne zu fragen. */
    void umlagern() {
        Sitzung s = sitzung;
        String t = mediatabelle;
        List<Kandidat> wen = gewaehlte();
        if (s == null || t == null || wen.isEmpty() || arbeitet()) {
            return;
        }
        boolean ein = einlagern();
        String quelle = zielquelle();
        laeuft = true;
        abbruch = false;
        melder.melde((ein ? "Einlagern" : "Auslagern") + " …", false);
        schalter();
        s.auftrag("Umlagern: " + wen.size() + (ein ? " einlagern" : " auslagern nach " + quelle), a -> UmlagerDienst
                .sammle(a, t, wen, ein, quelle, text -> SwingUtilities.invokeLater(() -> {
                    if (laeuft && s == sitzung) {
                        melder.melde(text, false);
                    }
                }), () -> abbruch), e -> {
                    laeuft = false;
                    if (s != sitzung) {
                        return;
                    }
                    markiert.clear();
                    lies(text(e, ein, quelle));
                }, x -> {
                    laeuft = false;
                    if (s != sitzung) {
                        return;
                    }
                    Protokoll.fehler("Umlagern gescheitert", x);
                    melder.melde("Umlagern gescheitert: " + Protokoll.kurz(x), true);
                    lies(null);
                });
    }

    static String text(Ergebnis e, boolean ein, String quelle) {
        for (String f : e.fehler()) {
            Protokoll.warnung("Umlagern: " + f);
        }
        return e.gut() + (e.gut() == 1 ? " Fassung " : " Fassungen ") + (ein ? "eingelagert" : "ausgelagert nach "
                + quelle) + " · " + e.ms() + " ms" + (e.fehler().isEmpty() ? "" : " · " + e.fehler().size()
                + (e.fehler().size() == 1 ? " nicht: " : " nicht, die erste: ") + e.fehler().get(0));
    }

    void abbrechen() {
        if (laeuft) {
            abbruch = true;
            melder.melde("Abbrechen – die laufende Fassung wird noch fertig …", false);
            schalter();
        }
    }

    // ------------------------------------------------------------------ Aufbau

    private void bauen() {
        setOpaque(false);
        setLayout(new BorderLayout(0, 10));
        JPanel kopf = new JPanel();
        kopf.setOpaque(false);
        kopf.setLayout(new BoxLayout(kopf, BoxLayout.Y_AXIS));
        Umbruchleiste zeile = new Umbruchleiste(8, 6, new Insets(0, 0, 0, 0));
        los.setVariant(FButtonVariant.PRIMARY);
        alleWaehlen.setVariant(FButtonVariant.GHOST);
        abbrechen.setVariant(FButtonVariant.GHOST);
        abbrechen.setVisible(false);
        protokoll.setVariant(FButtonVariant.GHOST);
        zeile.add(zielwahl);
        zeile.add(los);
        zeile.add(alleWaehlen);
        zeile.add(protokoll);
        zeile.add(abbrechen);
        arten.setAlignmentX(JComponent.LEFT_ALIGNMENT);
        zeile.setAlignmentX(JComponent.LEFT_ALIGNMENT);
        kopf.add(arten);
        kopf.add(Box.createVerticalStrut(8));
        kopf.add(zeile);
        add(kopf, BorderLayout.NORTH);
        add(new FScrollPane(tabelle), BorderLayout.CENTER);

        zielwahl.setToolTipText("Wohin die gewählten Fassungen gehen: in die Datenbank oder als Datei in eine Quelle zum"
                + " Schreiben");
        los.setToolTipText("Lagert die gewählten Fassungen um – jede für sich; ein Fehler hält die übrigen nicht auf");
        alleWaehlen.setToolTipText("Wählt alle gezeigten Fassungen, die sich in diese Richtung umlagern lassen");
        tabelle.setToolTipText("Erste Spalte: ● gewählt, ○ nicht gewählt – Klick oder Leertaste wechselt");
        los.addActionListener(e -> frage());
        alleWaehlen.addActionListener(e -> alleWaehlen());
        abbrechen.addActionListener(e -> abbrechen());
        protokoll.setToolTipText("Zeigt statt der Fassungen, was die Datenbank über das Umlagern festgehalten hat –"
                + " auch das, was scheiterte");
        protokoll.addActionListener(e -> protokollZeigen(!protokollSicht));
        arten.beobachten(() -> {
            if (!stellt) {
                fuelle();
            }
        });
        zielwahl.beobachten(() -> {
            if (!stellt) {
                fuelle();
            }
        });
        tabelle.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                int z = tabelle.rowAtPoint(e.getPoint());
                if (SwingUtilities.isLeftMouseButton(e) && z >= 0 && (tabelle.columnAtPoint(e.getPoint()) == 0
                        || e.getClickCount() == 2)) {
                    kippe(z);
                }
            }
        });
        tabelle.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_SPACE, 0), "umlagern.wahl");
        tabelle.getActionMap().put("umlagern.wahl", new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                kippe(tabelle.getSelectedRow());
            }
        });
        stellt = true;
        arten.setzen(List.of(new Schalterleiste.Schalter(ALLE, "Alle")));
        arten.setzeAn(Set.of(ALLE));
        zielwahl.setzen(List.of(new Schalterleiste.Schalter(EIN, "in die Datenbank einlagern")));
        zielwahl.waehle(EIN);
        stellt = false;
    }
}
