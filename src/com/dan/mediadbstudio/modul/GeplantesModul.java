package com.dan.mediadbstudio.modul;

import com.dan.ficons.FIcon;
import com.dan.fstyle.FColors;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.mediadbstudio.oberflaeche.Look;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.geom.RoundRectangle2D;
import javax.swing.JComponent;
import javax.swing.JPanel;

/**
 * Platzhalter für ein Modul, das noch kommt (nach {@code PlannedModule} aus
 * CTX_Studio): Titel, Stufe, Einleitung und der geplante Umfang.
 */
public final class GeplantesModul implements Modul {

    private final Modulkatalog.Eintrag eintrag;
    private final JPanel ansicht = new JPanel(new BorderLayout());

    public GeplantesModul(Modulkatalog.Eintrag eintrag) {
        this.eintrag = eintrag;
        ansicht.setOpaque(true);
        ansicht.add(new Blatt(), BorderLayout.CENTER);
    }

    @Override
    public String kennung() {
        return eintrag.kennung();
    }

    @Override
    public String titel() {
        return eintrag.titel();
    }

    @Override
    public FIcon glyphe() {
        return eintrag.glyphe();
    }

    @Override
    public String stufe() {
        return eintrag.stufe();
    }

    @Override
    public boolean geplant() {
        return true;
    }

    @Override
    public JComponent ansicht() {
        return ansicht;
    }

    /** Die Zeile unter dem Titel, z. B. „Stufe C · geplant“. */
    public String stufenzeile() {
        return "Stufe " + eintrag.stufe() + (eintrag.teilZwei() ? " · mit Schema-Stufe " + eintrag.dbStufe() : "")
                + " · geplant";
    }

    /** Das gemalte Blatt; folgt dem Thema. */
    private final class Blatt extends JComponent {
        private static final long serialVersionUID = 1L;
        private final transient FTheme.ThemeListener themaBeobachter = t -> repaint();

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

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(600, 160 + 30 * eintrag.umfang().size() + 80);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                Look.glatt(g2);
                g2.setColor(Look.grund());
                g2.fillRect(0, 0, getWidth(), getHeight());
                int x = 32;
                Graphics2D gi = (Graphics2D) g2.create();
                gi.translate(x, 30);
                eintrag.glyphe().paintGlyph(gi, 40);
                gi.dispose();
                g2.setFont(Look.schrift(FFontRole.DISPLAY).deriveFont(28f));
                g2.setColor(Look.text());
                g2.drawString(eintrag.titel(), x + 56, 62);
                g2.setFont(Look.schrift(FFontRole.BODY).deriveFont(Font.BOLD));
                g2.setColor(Look.gold());
                g2.drawString(stufenzeile(), x + 56, 86);
                g2.setFont(Look.schrift(FFontRole.BODY));
                g2.setColor(Look.leise());
                g2.drawString(eintrag.einleitung(), x, 124);

                int kb = Math.min(getWidth() - 2 * x, 760);
                int kh = 56 + 30 * eintrag.umfang().size();
                RoundRectangle2D karte = new RoundRectangle2D.Float(x, 144, kb, kh, 16, 16);
                g2.setColor(FColors.blend(Look.flaeche(), Look.primaer(), 0.05f));
                g2.fill(karte);
                g2.setColor(FColors.withAlpha(Look.rand(), 70));
                g2.draw(karte);
                g2.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(Font.BOLD));
                g2.setColor(Look.leise());
                g2.drawString("GEPLANTER UMFANG", x + 20, 172);
                g2.setFont(Look.schrift(FFontRole.BODY));
                FontMetrics fm = g2.getFontMetrics();
                int y = 204;
                for (String u : eintrag.umfang()) {
                    g2.setColor(Look.primaer());
                    g2.fillOval(x + 22, y - fm.getAscent() / 2 - 3, 7, 7);
                    g2.setColor(Look.text());
                    g2.drawString(u, x + 40, y);
                    y += 30;
                }
            } finally {
                g2.dispose();
            }
        }
    }
}
