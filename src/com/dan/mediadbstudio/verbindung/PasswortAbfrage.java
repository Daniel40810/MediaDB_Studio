package com.dan.mediadbstudio.verbindung;

import com.dan.fDialog.FDialog;
import com.dan.fbutton.FButton;
import com.dan.fbutton.FButtonVariant;
import com.dan.fcheckbox.FCheckBox;
import com.dan.ficons.FIconType;
import com.dan.flabel.FLabel;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ftextfield.FPasswordfield;
import com.dan.mediadbstudio.oberflaeche.Look;
import com.dan.steuerhaus.thema.Faerber;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.Window;
import javax.swing.BorderFactory;
import javax.swing.JPanel;

/**
 * Fragt das Passwort für ein Profil ab, wenn keines gemerkt ist (nach {@code PasswordPrompt}).
 *
 * <p>Seit 1.0.2 bietet der Dialog an, das Passwort zu merken: Bis dahin ging das nur über „Bearbeiten …“ in den
 * Verbindungsprofilen, und wer dort kein Häkchen gesetzt hatte, wurde bei jedem Verbinden gefragt. Gemerkt wird erst,
 * wenn die Anmeldung geglückt ist – das besorgt, wer fragt.</p>
 *
 * <p>Prüfklassen setzen mit {@link #fragerSetzen(Frager)} einen Stellvertreter ein und sehen so, wonach gefragt wird,
 * ohne dass ein Fenster aufgeht.</p>
 */
public final class PasswortAbfrage {

    /**
     * Wie gefragt wird.
     *
     * @param merkenAnbieten das Häkchen „Passwort merken“ zeigen
     * @param merkenVorgabe  ist es gesetzt?
     * @param dauerhaft      überdauert das Gemerkte den Programmlauf (DPAPI)? Sonst heißt das Häkchen anders
     * @param hinweis        ein Satz über dem Feld, etwa dass das gemerkte Passwort abgelehnt wurde, oder {@code null}
     */
    public record Frage(boolean merkenAnbieten, boolean merkenVorgabe, boolean dauerhaft, String hinweis) {

        /** Ohne Häkchen und ohne Hinweis – wie bis 1.0.1. */
        public static final Frage SCHLICHT = new Frage(false, false, false, null);
    }

    /** Das eingegebene Passwort und ob es gemerkt werden soll. */
    public record Antwort(char[] passwort, boolean merken) {
    }

    /** Wer die Frage beantwortet – der Dialog oder, in Prüfklassen, ein Stellvertreter. */
    @FunctionalInterface
    public interface Frager {

        /** Die Antwort oder {@code null}, wenn abgebrochen wurde. */
        Antwort frage(Window besitzer, Profil profil, Frage frage);
    }

    /** Text des Häkchens, wenn der Tresor dauerhaft ist. */
    public static final String MERKEN = "Passwort merken";
    /** Text des Häkchens ohne DPAPI: Der Tresor lebt nur, solange das Programm läuft. */
    public static final String MERKEN_LAUF = "Für diesen Programmlauf merken";

    private static volatile Frager frager;

    private PasswortAbfrage() {
    }

    /** Setzt einen Stellvertreter für den Dialog; {@code null} stellt den Dialog wieder ein. */
    public static void fragerSetzen(Frager f) {
        frager = f;
    }

    /** @return das Passwort oder {@code null} bei Abbruch */
    public static char[] fragen(Window besitzer, Profil profil) {
        Antwort a = fragen(besitzer, profil, Frage.SCHLICHT);
        return a == null ? null : a.passwort();
    }

    /** @return Passwort und Wunsch zum Merken oder {@code null} bei Abbruch */
    public static Antwort fragen(Window besitzer, Profil profil, Frage frage) {
        Frager f = frager;
        return f != null ? f.frage(besitzer, profil, frage) : dialog(besitzer, profil, frage);
    }

    private static Antwort dialog(Window besitzer, Profil profil, Frage frage) {
        FTheme thema = FTheme.getInstance();
        FDialog dialog = new FDialog(besitzer, "Passwort", true);
        dialog.setLogoType(FIconType.DATABASE);
        FPasswordfield feld = new FPasswordfield();
        feld.setLabelText("Passwort für " + profil.kurz());
        Antwort[] aus = new Antwort[1];

        FLabel ziel = new FLabel(profil.name() + "  ·  " + profil.host() + ":" + profil.port() + "/" + profil.dienst());
        ziel.setFont(thema.getFont(FFontRole.CAPTION));
        ziel.setForeground(thema.getTextMuted());
        JPanel kopf = new JPanel(new GridLayout(0, 1, 0, 4));
        kopf.setOpaque(false);
        kopf.add(ziel);
        if (frage.hinweis() != null && !frage.hinweis().isBlank()) {
            FLabel hinweis = new FLabel(frage.hinweis());
            hinweis.setFont(thema.getFont(FFontRole.CAPTION));
            hinweis.setForeground(Look.warnung());
            kopf.add(hinweis);
        }

        FCheckBox merken = new FCheckBox(frage.dauerhaft() ? MERKEN : MERKEN_LAUF);
        merken.setSelected(frage.merkenVorgabe());
        FLabel wo = new FLabel(frage.dauerhaft() ? "verschlüsselt mit dem Windows-Konto (DPAPI), nie im Klartext"
                : "ohne Windows-DPAPI nur, solange das Studio läuft");
        wo.setFont(thema.getFont(FFontRole.CAPTION));
        wo.setForeground(thema.getTextMuted());
        wo.setHorizontalAlignment(javax.swing.SwingConstants.LEFT);
        wo.setBorder(BorderFactory.createEmptyBorder(0, 34, 0, 0));
        JPanel wahl = new JPanel(new GridLayout(0, 1, 0, 2));
        wahl.setOpaque(false);
        wahl.add(merken);
        wahl.add(wo);

        FButton ok = new FButton("Verbinden");
        ok.setVariant(FButtonVariant.PRIMARY);
        FButton abbrechen = new FButton("Abbrechen");
        abbrechen.setVariant(FButtonVariant.GHOST);
        ok.addActionListener(e -> {
            char[] pw = feld.getPassword();
            if (pw != null && pw.length > 0) {
                aus[0] = new Antwort(pw, frage.merkenAnbieten() && merken.isSelected());
                dialog.dispose();
            }
        });
        abbrechen.addActionListener(e -> dialog.dispose());

        JPanel knoepfe = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        knoepfe.setOpaque(false);
        knoepfe.add(abbrechen);
        knoepfe.add(ok);

        JPanel mitte = new JPanel(new BorderLayout(0, 10));
        mitte.setOpaque(false);
        mitte.add(feld, BorderLayout.CENTER);
        if (frage.merkenAnbieten()) {
            mitte.add(wahl, BorderLayout.SOUTH);
        }

        JPanel inhalt = dialog.getComponentPane();
        inhalt.setLayout(new BorderLayout(0, 12));
        inhalt.setBorder(BorderFactory.createEmptyBorder(16, 18, 16, 18));
        inhalt.add(kopf, BorderLayout.NORTH);
        inhalt.add(mitte, BorderLayout.CENTER);
        inhalt.add(knoepfe, BorderLayout.SOUTH);
        dialog.setComponentPaneColor(thema.getBackground());
        int hoehe = 230 + (frage.merkenAnbieten() ? 62 : 0) + (kopf.getComponentCount() > 1 ? 22 : 0);
        dialog.setPreferredDialogSize(new Dimension(540, hoehe));
        dialog.getRootPane().setDefaultButton(ok);
        Faerber.faerbe(dialog.getRootPane());
        dialog.setLocationRelativeTo(besitzer);
        dialog.setVisible(true);
        return aus[0];
    }
}
