package com.dan.mediadbstudio.verbindung;

import com.dan.fDialog.FDialog;
import com.dan.fbutton.FButton;
import com.dan.fbutton.FButtonVariant;
import com.dan.ficons.FIconType;
import com.dan.fstyle.FTheme;
import com.dan.mediadbstudio.oberflaeche.Look;
import com.dan.mediadbstudio.protokoll.Protokoll;
import com.dan.steuerhaus.thema.Faerber;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Window;
import java.util.Arrays;
import javax.swing.BorderFactory;
import javax.swing.JPanel;
import javax.swing.SwingWorker;

/**
 * Dialog zum Anlegen und Bearbeiten eines Verbindungsprofils, mit
 * Verbindungstest (nach {@code ConnectionDialog} aus Oracle_Developer).
 */
public final class ProfilDialog {

    /** Ergebnis: das Profil und, falls eingegeben, das Passwort. */
    public record Ergebnis(Profil profil, char[] passwort) {
    }

    private final FDialog dialog;
    private final ProfilMaske maske = new ProfilMaske();
    private final FButton testen = new FButton("Testen");
    private final ProfilAblage ablage;
    private final Verbindungen verbindungen;
    private Ergebnis ergebnis;

    public ProfilDialog(Window besitzer, String titel, Profil profil, ProfilAblage ablage, Verbindungen verbindungen) {
        this.ablage = ablage;
        this.verbindungen = verbindungen;
        dialog = new FDialog(besitzer, titel, true);
        dialog.setLogoType(FIconType.DATABASE);
        maske.setzeProfil(profil);

        FButton speichern = new FButton("Speichern");
        speichern.setVariant(FButtonVariant.PRIMARY);
        FButton abbrechen = new FButton("Abbrechen");
        abbrechen.setVariant(FButtonVariant.GHOST);
        testen.setVariant(FButtonVariant.GHOST);
        testen.addActionListener(e -> testen());
        speichern.addActionListener(e -> speichern());
        abbrechen.addActionListener(e -> dialog.dispose());

        JPanel knoepfe = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        knoepfe.setOpaque(false);
        knoepfe.add(testen);
        knoepfe.add(abbrechen);
        knoepfe.add(speichern);

        JPanel inhalt = dialog.getComponentPane();
        inhalt.setLayout(new BorderLayout(0, 8));
        inhalt.setBorder(BorderFactory.createEmptyBorder(14, 18, 16, 18));
        inhalt.add(maske, BorderLayout.CENTER);
        inhalt.add(knoepfe, BorderLayout.SOUTH);
        dialog.setComponentPaneColor(FTheme.getInstance().getBackground());
        dialog.setPreferredDialogSize(new Dimension(560, 520));
        dialog.getRootPane().setDefaultButton(speichern);
        Faerber.faerbe(dialog.getRootPane());
    }

    /** Zeigt den Dialog modal; {@code null} bei Abbruch. */
    public Ergebnis zeigen() {
        dialog.setLocationRelativeTo(dialog.getOwner());
        dialog.setVisible(true);
        return ergebnis;
    }

    public FDialog dialog() {
        return dialog;
    }

    public ProfilMaske maske() {
        return maske;
    }

    /** Für Prüfklassen: wie ein Klick auf „Speichern“. */
    public void speichern() {
        try {
            Profil p = maske.lesen();
            if (ablage != null && ablage.nameVergeben(p.name(), p.kennung())) {
                maske.setzeStatus("Name schon vergeben: " + p.name(), Look.fehler());
                return;
            }
            ergebnis = new Ergebnis(p, maske.passwort());
            dialog.dispose();
        } catch (IllegalArgumentException x) {
            maske.setzeStatus(x.getMessage(), Look.fehler());
        }
    }

    private void testen() {
        Profil p;
        try {
            p = maske.lesen();
        } catch (IllegalArgumentException x) {
            maske.setzeStatus(x.getMessage(), Look.fehler());
            return;
        }
        char[] pw = maske.passwort();
        if (pw == null) {
            maske.setzeStatus("Zum Testen bitte das Passwort eingeben", Look.fehler());
            return;
        }
        testen.setEnabled(false);
        maske.setzeStatus("Teste Verbindung …", null);
        new SwingWorker<String, Void>() {
            @Override
            protected String doInBackground() throws Exception {
                try {
                    return verbindungen.testen(p, pw);
                } finally {
                    Arrays.fill(pw, '\0');
                }
            }

            @Override
            protected void done() {
                testen.setEnabled(true);
                try {
                    maske.setzeStatus("Verbindung steht: " + get(), Look.ok());
                } catch (Exception x) {
                    Throwable u = x.getCause() != null ? x.getCause() : x;
                    maske.setzeStatus(Protokoll.kurz(u), Look.fehler());
                }
            }
        }.execute();
    }
}
