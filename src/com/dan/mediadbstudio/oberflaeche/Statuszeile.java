package com.dan.mediadbstudio.oberflaeche;

import com.dan.fstyle.FColors;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import javax.swing.JComponent;
import javax.swing.Timer;

/**
 * Statuszeile (nach {@code StatusBar} aus Oracle_Developer): links die letzte
 * Meldung, rechts der Ausführungsfaden, das Schema, die Sitzung in der
 * Farbe ihres Profils und das Thema.
 */
public class Statuszeile extends JComponent {

    private static final long serialVersionUID = 1L;

    private final transient FTheme.ThemeListener themaBeobachter = t -> repaint();
    private final Timer puls = new Timer(60, e -> weiter());

    private String meldung = "Bereit";
    private String sitzung = "";
    private Color sitzungsfarbe;
    private String schema = "";
    private Ampel schemaAmpel = Ampel.OFFEN;
    private String thema = "";
    private String hinweis = "";
    private String auftrag = "";
    private boolean beschaeftigt;
    private float phase;

    public Statuszeile() {
        setOpaque(true);
    }

    private void weiter() {
        phase = (phase + 0.12f) % (float) (Math.PI * 2);
        repaint();
    }

    @Override
    public void addNotify() {
        super.addNotify();
        FTheme.getInstance().addThemeListener(themaBeobachter);
    }

    @Override
    public void removeNotify() {
        FTheme.getInstance().removeThemeListener(themaBeobachter);
        puls.stop();
        super.removeNotify();
    }

    public void setzeMeldung(String m) {
        meldung = m == null ? "" : m;
        repaint();
    }

    public String meldung() {
        return meldung;
    }

    /** Die Sitzung; {@code null} heißt „nicht verbunden“. */
    public void setzeSitzung(String text, Color farbe) {
        sitzung = text == null ? "" : text;
        sitzungsfarbe = text == null ? null : farbe;
        repaint();
    }

    public String sitzung() {
        return sitzung;
    }

    /** Version und Stand des Schemas, z. B. „MEDIADB 0.3.0 (A3-1)“, mit Bewertung. */
    public void setzeSchema(String text, Ampel ampel) {
        schema = text == null ? "" : text;
        schemaAmpel = ampel == null ? Ampel.OFFEN : ampel;
        repaint();
    }

    public String schema() {
        return schema;
    }

    public String thema() {
        return thema;
    }

    /** Ein Hinweis in Gold vor den Pillen, etwa „Archiv geändert – F5“; {@code null} entfernt ihn. */
    public void setzeHinweis(String h) {
        hinweis = h == null ? "" : h;
        repaint();
    }

    public String hinweis() {
        return hinweis;
    }

    public void setzeThema(String t) {
        thema = t == null ? "" : t;
        repaint();
    }

    /** Zeigt, ob der Ausführungsfaden arbeitet und woran. */
    public void setzeBeschaeftigt(boolean ja, String titel) {
        beschaeftigt = ja;
        auftrag = ja && titel != null ? titel : "";
        if (ja) {
            puls.start();
        } else {
            puls.stop();
        }
        repaint();
    }

    public boolean beschaeftigt() {
        return beschaeftigt;
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(400, 28);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            Look.glatt(g2);
            int w = getWidth();
            int h = getHeight();
            g2.setColor(Look.flaeche());
            g2.fillRect(0, 0, w, h);
            g2.setColor(Look.haarlinie());
            g2.drawLine(0, 0, w, 0);
            g2.setFont(Look.schrift(FFontRole.CAPTION));
            FontMetrics fm = g2.getFontMetrics();
            int basis = (h + fm.getAscent() - fm.getDescent()) / 2;

            int rechts = w - 12;
            if (!thema.isEmpty()) {
                rechts -= fm.stringWidth(thema);
                g2.setColor(Look.leise());
                g2.drawString(thema, rechts, basis);
                rechts -= 18;
            }
            rechts = chip(g2, fm, rechts, h, basis, sitzung.isEmpty() ? "Nicht verbunden" : sitzung,
                    sitzungsfarbe, sitzungsfarbe != null);
            if (!schema.isEmpty()) {
                rechts = chip(g2, fm, rechts - 8, h, basis, schema, schemaAmpel.farbe(), true);
            }
            if (!hinweis.isEmpty()) {
                rechts = chip(g2, fm, rechts - 8, h, basis, hinweis, Look.gold(), true);
            }
            int grenze = rechts - 16;
            if (beschaeftigt) {
                String t = auftrag.isEmpty() ? "arbeitet …" : auftrag + " …";
                int tw = fm.stringWidth(t);
                int x = rechts - 16 - tw;
                g2.setColor(Look.leise());
                g2.drawString(t, x, basis);
                float a = 0.5f + 0.5f * (float) Math.sin(phase);
                g2.setColor(FColors.withAlpha(Look.primaer(), (int) (90 + 160 * a)));
                g2.fillOval(x - 16, h / 2 - 5, 10, 10);
                grenze = x - 30;
            }
            g2.setColor(Look.leise());
            g2.setClip(0, 0, Math.max(0, grenze), h);
            g2.drawString(meldung, 12, basis);
        } finally {
            g2.dispose();
        }
    }

    /** Malt eine Pille mit Punkt und Text rechtsbündig vor {@code rechts}; liefert die linke Kante. */
    private static int chip(Graphics2D g2, FontMetrics fm, int rechts, int h, int basis, String text, Color punkt,
            boolean aktiv) {
        int tw = fm.stringWidth(text);
        int b = tw + 30;
        int x = rechts - b;
        Color p = punkt == null ? Look.leise() : punkt;
        g2.setColor(FColors.withAlpha(p, aktiv ? 48 : 24));
        g2.fillRoundRect(x, 4, b, h - 8, h - 8, h - 8);
        g2.setColor(p);
        g2.fillOval(x + 8, h / 2 - 4, 8, 8);
        g2.setColor(aktiv ? Look.text() : Look.leise());
        g2.drawString(text, x + 22, basis);
        return x;
    }
}
