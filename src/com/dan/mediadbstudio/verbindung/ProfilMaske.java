package com.dan.mediadbstudio.verbindung;

import com.dan.fcheckbox.FCheckBox;
import com.dan.fcombobox.FComboBox;
import com.dan.flabel.FLabel;
import com.dan.fstyle.FColors;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ftextfield.FPasswordfield;
import com.dan.ftextfield.FTextfield;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import javax.swing.JComponent;
import javax.swing.JPanel;

/**
 * Eingabemaske für ein Verbindungsprofil, ohne Dialograhmen, damit sie prüfbar
 * bleibt (nach {@code ConnectionForm} aus Oracle_Developer, ohne Anmelderolle).
 */
public class ProfilMaske extends JPanel {

    private static final long serialVersionUID = 1L;

    private final FTextfield name = feld("Name");
    private final FTextfield host = feld("Host");
    private final FTextfield port = feld("Port");
    private final FTextfield dienst = feld("Dienst / SID");
    private final FComboBox art = new FComboBox(new Object[] {"Dienst", "SID"});
    private final FTextfield benutzer = feld("Benutzer");
    private final FPasswordfield passwort = new FPasswordfield();
    private final FCheckBox merken = new FCheckBox("Passwort merken");
    private final Farbwahl farbwahl = new Farbwahl();
    private final FLabel status = new FLabel(" ");

    private String kennung;

    public ProfilMaske() {
        super(new GridBagLayout());
        setOpaque(false);
        passwort.setLabelText("Passwort");
        status.setFont(FTheme.getInstance().getFont(FFontRole.CAPTION));

        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(6, 6, 6, 6);
        c.fill = GridBagConstraints.HORIZONTAL;
        c.weightx = 1;

        c.gridy = 0;
        c.gridx = 0;
        c.gridwidth = 2;
        add(name, c);
        c.gridwidth = 1;

        c.gridy = 1;
        c.gridx = 0;
        c.weightx = 1;
        add(host, c);
        c.gridx = 1;
        c.weightx = 0.4;
        add(port, c);

        c.gridy = 2;
        c.gridx = 0;
        c.weightx = 1;
        add(dienst, c);
        c.gridx = 1;
        c.weightx = 0.4;
        add(art, c);

        c.gridy = 3;
        c.gridx = 0;
        c.gridwidth = 2;
        c.weightx = 1;
        add(benutzer, c);
        c.gridwidth = 1;

        c.gridy = 4;
        c.gridx = 0;
        c.weightx = 1;
        add(passwort, c);
        c.gridx = 1;
        c.weightx = 0.4;
        add(merken, c);

        c.gridy = 5;
        c.gridx = 0;
        c.gridwidth = 2;
        c.weightx = 1;
        add(farbwahl, c);

        c.gridy = 6;
        add(status, c);

        c.gridy = 7;
        c.weighty = 1;
        c.fill = GridBagConstraints.BOTH;
        JPanel fueller = new JPanel();
        fueller.setOpaque(false);
        add(fueller, c);

        setzeProfil(Profil.vorschlag());
    }

    private static FTextfield feld(String text) {
        FTextfield f = new FTextfield();
        f.setLabelText(text);
        return f;
    }

    /** Füllt die Maske; das Passwortfeld bleibt leer. */
    public void setzeProfil(Profil p) {
        kennung = p.kennung();
        name.setText(p.name());
        host.setText(p.host());
        port.setText(Integer.toString(p.port()));
        dienst.setText(p.dienst());
        art.setSelectedIndex(p.sid() ? 1 : 0);
        benutzer.setText(p.benutzer());
        merken.setSelected(p.passwortMerken());
        farbwahl.setzen(p.farbe());
        passwort.setText("");
        setzeStatus(" ", null);
    }

    /**
     * Liest die Maske in ein Profil.
     *
     * @throws IllegalArgumentException mit lesbarer Meldung, wenn etwas fehlt
     */
    public Profil lesen() {
        Profil p = new Profil(kennung);
        p.name(name.getText());
        p.host(host.getText());
        try {
            p.port(Integer.parseInt(port.getText().trim()));
        } catch (NumberFormatException x) {
            throw new IllegalArgumentException("Port muss eine Zahl sein");
        }
        p.dienst(dienst.getText());
        p.sid(art.getSelectedIndex() == 1);
        p.benutzer(benutzer.getText());
        p.passwortMerken(merken.isSelected());
        p.farbe(farbwahl.gewaehlt());
        String problem = p.pruefen();
        if (problem != null) {
            throw new IllegalArgumentException(problem);
        }
        return p;
    }

    /** Eingegebenes Passwort; ein leeres Feld ergibt {@code null}. */
    public char[] passwort() {
        char[] pw = passwort.getPassword();
        return pw == null || pw.length == 0 ? null : pw;
    }

    public void setzePasswortText(String text) {
        passwort.setText(text);
    }

    public void setzeStatus(String text, Color farbe) {
        status.setText(text == null || text.isEmpty() ? " " : text);
        status.setForeground(farbe == null ? FTheme.getInstance().getTextMuted() : farbe);
    }

    public String statusText() {
        return status.getText();
    }

    public FTextfield nameFeld() {
        return name;
    }

    /** Reihe runder Farbmarken; die gewählte trägt einen Ring. */
    private static final class Farbwahl extends JComponent {
        private static final long serialVersionUID = 1L;
        private static final int D = 22;
        private static final int SCHRITT = 34;
        private static final int TEXT_B = 96;

        private String gewaehlt = Profil.FARBEN[0];

        Farbwahl() {
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    int i = (e.getX() - TEXT_B + (SCHRITT - D) / 2) / SCHRITT;
                    if (e.getX() >= TEXT_B - 6 && i >= 0 && i < Profil.FARBEN.length) {
                        gewaehlt = Profil.FARBEN[i];
                        repaint();
                    }
                }
            });
        }

        String gewaehlt() {
            return gewaehlt;
        }

        void setzen(String hex) {
            gewaehlt = hex == null ? Profil.FARBEN[0] : hex;
            repaint();
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(TEXT_B + Profil.FARBEN.length * SCHRITT, 36);
        }

        @Override
        public Dimension getMinimumSize() {
            return getPreferredSize();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                FTheme t = FTheme.getInstance();
                g2.setFont(t.getFont(FFontRole.CAPTION));
                g2.setColor(t.getTextMuted());
                int basis = (getHeight() + g2.getFontMetrics().getAscent() - g2.getFontMetrics().getDescent()) / 2;
                g2.drawString("Farbmarke", 4, basis);
                int y = (getHeight() - D) / 2;
                for (int i = 0; i < Profil.FARBEN.length; i++) {
                    int x = TEXT_B + i * SCHRITT;
                    g2.setColor(FColors.hex(Profil.FARBEN[i]));
                    g2.fillOval(x, y, D, D);
                    if (Profil.FARBEN[i].equalsIgnoreCase(gewaehlt)) {
                        g2.setStroke(new BasicStroke(2f));
                        g2.setColor(t.getText());
                        g2.drawOval(x - 4, y - 4, D + 8, D + 8);
                    }
                }
            } finally {
                g2.dispose();
            }
        }
    }
}
