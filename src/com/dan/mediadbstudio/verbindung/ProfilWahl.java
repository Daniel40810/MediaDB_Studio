package com.dan.mediadbstudio.verbindung;

import com.dan.fDialog.FDialog;
import com.dan.fbutton.FButton;
import com.dan.fbutton.FButtonVariant;
import com.dan.ficons.FIconType;
import com.dan.flabel.FLabel;
import com.dan.flistbox.FListBox;
import com.dan.fscrollpane.FScrollPane;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.mediadbstudio.oberflaeche.Look;
import com.dan.mediadbstudio.oberflaeche.Rueckfrage;
import com.dan.mediadbstudio.protokoll.Protokoll;
import com.dan.steuerhaus.thema.Faerber;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Window;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JPanel;
import javax.swing.ListSelectionModel;

/**
 * Auswahl und Pflege der Verbindungsprofile: Verbinden, Neu, Bearbeiten, Löschen.
 */
public final class ProfilWahl {

    private final FDialog dialog;
    private final DefaultListModel<Profil> modell = new DefaultListModel<>();
    private final FListBox<Profil> liste = new FListBox<>(modell);
    private final FLabel status = new FLabel(" ");
    private final ProfilAblage ablage;
    private final Tresor tresor;
    private final Verbindungen verbindungen;
    private Profil gewaehlt;

    public ProfilWahl(Window besitzer, ProfilAblage ablage, Tresor tresor, Verbindungen verbindungen) {
        this.ablage = ablage;
        this.tresor = tresor;
        this.verbindungen = verbindungen;
        dialog = new FDialog(besitzer, "Verbindungsprofile", true);
        dialog.setLogoType(FIconType.DATABASE);
        liste.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        liste.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) {
                    verbinden();
                }
            }
        });
        status.setFont(FTheme.getInstance().getFont(FFontRole.CAPTION));
        status.setForeground(FTheme.getInstance().getTextMuted());
        liste.addListSelectionListener(e -> zeigeStatus());

        FButton verbinden = knopf("Verbinden", FButtonVariant.PRIMARY);
        FButton neu = knopf("Neu …", FButtonVariant.GHOST);
        FButton bearbeiten = knopf("Bearbeiten …", FButtonVariant.GHOST);
        FButton loeschen = knopf("Löschen", FButtonVariant.DANGER);
        FButton schliessen = knopf("Schließen", FButtonVariant.GHOST);
        verbinden.addActionListener(e -> verbinden());
        neu.addActionListener(e -> neu());
        bearbeiten.addActionListener(e -> bearbeiten());
        loeschen.addActionListener(e -> loeschen());
        schliessen.addActionListener(e -> dialog.dispose());

        JPanel links = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        links.setOpaque(false);
        links.add(neu);
        links.add(bearbeiten);
        links.add(loeschen);
        JPanel rechts = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        rechts.setOpaque(false);
        rechts.add(schliessen);
        rechts.add(verbinden);
        JPanel unten = new JPanel(new BorderLayout());
        unten.setOpaque(false);
        unten.add(status, BorderLayout.NORTH);
        unten.add(links, BorderLayout.WEST);
        unten.add(rechts, BorderLayout.EAST);

        FScrollPane rollen = new FScrollPane(liste);
        rollen.setBorder(null);
        JPanel inhalt = dialog.getComponentPane();
        inhalt.setLayout(new BorderLayout(0, 10));
        inhalt.setBorder(BorderFactory.createEmptyBorder(14, 18, 16, 18));
        inhalt.add(rollen, BorderLayout.CENTER);
        inhalt.add(unten, BorderLayout.SOUTH);
        dialog.setComponentPaneColor(FTheme.getInstance().getBackground());
        dialog.setPreferredDialogSize(new Dimension(620, 420));
        dialog.getRootPane().setDefaultButton(verbinden);
        Faerber.faerbe(dialog.getRootPane());
        neuLaden(null);
    }

    private static FButton knopf(String text, FButtonVariant art) {
        FButton b = new FButton(text);
        b.setVariant(art);
        return b;
    }

    /** Zeigt den Dialog modal; liefert das Profil, mit dem verbunden werden soll, oder {@code null}. */
    public Profil zeigen() {
        dialog.setLocationRelativeTo(dialog.getOwner());
        dialog.setVisible(true);
        return gewaehlt;
    }

    public FDialog dialog() {
        return dialog;
    }

    /** Die angezeigten Profile (für Prüfklassen). */
    public List<Profil> angezeigt() {
        return java.util.Collections.list(modell.elements());
    }

    private void neuLaden(String markieren) {
        modell.clear();
        int wahl = 0;
        List<Profil> alle = ablage.liste();
        for (int i = 0; i < alle.size(); i++) {
            modell.addElement(alle.get(i));
            if (alle.get(i).kennung().equals(markieren)) {
                wahl = i;
            }
        }
        if (!alle.isEmpty()) {
            liste.setSelectedIndex(wahl);
        }
        zeigeStatus();
    }

    /** Unter der Liste: zum gewählten Profil die Verbindung und ob sein Passwort gemerkt ist (seit 1.0.2). */
    private void zeigeStatus() {
        status.setForeground(FTheme.getInstance().getTextMuted());
        status.setText(statusText(liste.getSelectedValue(), modell.size(), tresor.dauerhaft()));
    }

    /** Der Satz unter der Liste (für Prüfklassen). */
    public String statusText() {
        return status.getText();
    }

    /** Der Satz zu einem gewählten Profil. */
    public static String statusText(Profil p, int anzahl, boolean dauerhaft) {
        if (anzahl == 0) {
            return "Noch kein Profil – „Neu …“ legt eines an";
        }
        if (p == null) {
            return anzahl + (anzahl == 1 ? " Profil" : " Profile");
        }
        return p.kurz() + " · " + p.host() + ":" + p.port() + " · " + (!p.passwortMerken()
                ? "das Passwort wird beim Verbinden erfragt" : dauerhaft ? "Passwort gemerkt (Windows-DPAPI)"
                        : "Passwort für diesen Programmlauf gemerkt");
    }

    private void verbinden() {
        Profil p = liste.getSelectedValue();
        if (p != null) {
            gewaehlt = p;
            dialog.dispose();
        }
    }

    private void neu() {
        ProfilDialog d = new ProfilDialog(dialog, "Neues Profil", neuesProfil(), ablage, verbindungen);
        ProfilDialog.Ergebnis e = d.zeigen();
        if (e != null) {
            uebernehmen(e);
        }
    }

    private Profil neuesProfil() {
        Profil p = Profil.vorschlag();
        int n = 1;
        while (ablage.nameVergeben(p.name(), p.kennung())) {
            p.name("MediaDB " + (++n));
        }
        return p;
    }

    private void bearbeiten() {
        Profil p = liste.getSelectedValue();
        if (p == null) {
            return;
        }
        ProfilDialog d = new ProfilDialog(dialog, "Profil bearbeiten", p, ablage, verbindungen);
        ProfilDialog.Ergebnis e = d.zeigen();
        if (e != null) {
            uebernehmen(e);
        }
    }

    private void loeschen() {
        Profil p = liste.getSelectedValue();
        if (p == null) {
            return;
        }
        if (!Rueckfrage.ja(dialog, "Profil „" + p.name() + "“ löschen? Ein gemerktes Passwort geht mit.", "Profil löschen")) {
            return;
        }
        try {
            ablage.loeschen(p.kennung());
            tresor.entfernen(p.kennung());
            Protokoll.info("Profil gelöscht: " + p.name());
        } catch (Exception x) {
            status.setForeground(Look.fehler());
            status.setText(Protokoll.kurz(x));
        }
        neuLaden(null);
    }

    /** Speichert das Ergebnis des Profildialogs samt Passwort-Wahl. */
    public void uebernehmen(ProfilDialog.Ergebnis e) {
        try {
            ablegen(ablage, tresor, e);
            neuLaden(e.profil().kennung());
        } catch (IOException | RuntimeException x) {
            status.setForeground(Look.fehler());
            status.setText(Protokoll.kurz(x));
        }
    }

    /**
     * Speichert ein Profil; mit „Passwort merken“ und eingegebenem Passwort kommt es
     * in den Tresor, ohne „merken“ wird ein altes entfernt.
     */
    public static void ablegen(ProfilAblage ablage, Tresor tresor, ProfilDialog.Ergebnis e) throws IOException {
        ablage.speichern(e.profil());
        char[] pw = e.passwort();
        try {
            if (e.profil().passwortMerken() && pw != null) {
                tresor.ablegen(e.profil().kennung(), pw);
            } else if (!e.profil().passwortMerken()) {
                tresor.entfernen(e.profil().kennung());
            }
        } catch (Exception x) {
            Protokoll.warnung("Passwort nicht im Tresor abgelegt: " + Protokoll.kurz(x));
        } finally {
            if (pw != null) {
                Arrays.fill(pw, '\0');
            }
        }
        Protokoll.info("Profil gespeichert: " + e.profil().name() + " (" + e.profil().kurz() + ")");
    }
}
