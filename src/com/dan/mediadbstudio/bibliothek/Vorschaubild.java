package com.dan.mediadbstudio.bibliothek;

import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Fassung;
import com.dan.mediadbstudio.oberflaeche.Breitenhoehe;
import com.dan.mediadbstudio.oberflaeche.Look;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import javax.swing.JComponent;

/**
 * Das kleine Bild im Blatt „Kern“ der Bibliothek (Entscheidung 3 zu Stufe D): die Fassung eines Mediums, die ein
 * Bild ist – bei den Erklärfolgen das Standbild. Ein Klick öffnet diese Fassung im Betrachter.
 */
final class Vorschaubild extends JComponent implements Breitenhoehe {

    private static final long serialVersionUID = 1L;
    /** Höchstmaße der Anzeige. */
    static final int BREITE = 320;
    static final int HOEHE = 180;

    private transient BufferedImage bild;
    private transient Fassung fassung;
    private String hinweis;
    private transient Runnable beiKlick = () -> { };
    private final transient FTheme.ThemeListener themenBeobachter = t -> repaint();

    Vorschaubild() {
        setOpaque(false);
        addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (fassung != null && e.getButton() == MouseEvent.BUTTON1 && e.getX() <= rahmen().width) {
                    beiKlick.run();
                }
            }
        });
    }

    /** Verkleinert ein Bild für die Vorschau: höchstens doppelt so groß wie die Anzeige, damit es scharf bleibt. */
    static BufferedImage klein(BufferedImage b) {
        double f = Math.min(1, Math.min(2.0 * BREITE / b.getWidth(), 2.0 * HOEHE / b.getHeight()));
        int w = Math.max(1, (int) Math.round(b.getWidth() * f));
        int h = Math.max(1, (int) Math.round(b.getHeight() * f));
        BufferedImage k = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = k.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(b, 0, 0, w, h, null);
        g.dispose();
        return k;
    }

    /**
     * @param hinweis steht statt des Bildes da („wird geholt …“, „nicht lesbar“); {@code null} mit Bild
     */
    void setze(BufferedImage b, Fassung f, String hinweis) {
        this.bild = b;
        this.fassung = f;
        this.hinweis = hinweis;
        setCursor(f == null ? Cursor.getDefaultCursor() : Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setToolTipText(f == null ? null : "Fassung „" + f.bezeichnung() + "“ im Betrachter öffnen");
        revalidate();
        repaint();
    }

    void beiKlick(Runnable r) {
        beiKlick = r;
    }

    BufferedImage bild() {
        return bild;
    }

    Fassung fassung() {
        return fassung;
    }

    String hinweis() {
        return hinweis;
    }

    @Override
    public void addNotify() {
        super.addNotify();
        FTheme.getInstance().addThemeListener(themenBeobachter);
    }

    @Override
    public void removeNotify() {
        FTheme.getInstance().removeThemeListener(themenBeobachter);
        super.removeNotify();
    }

    /** Die Fläche, die das Bild einnimmt; ohne Bild die eines Bildes 16:9. */
    private Dimension rahmen() {
        if (bild == null) {
            return new Dimension(BREITE, HOEHE);
        }
        double f = Math.min((double) BREITE / bild.getWidth(), (double) HOEHE / bild.getHeight());
        return new Dimension(Math.max(1, (int) Math.round(bild.getWidth() * f)), Math.max(1, (int) Math.round(
                bild.getHeight() * f)));
    }

    @Override
    public int hoeheBei(int breite) {
        return rahmen().height + 4;
    }

    @Override
    public Dimension getPreferredSize() {
        Dimension r = rahmen();
        return new Dimension(r.width, r.height + 4);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            Look.glatt(g2);
            Dimension r = rahmen();
            if (bild != null) {
                g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g2.drawImage(bild, 0, 2, r.width, r.height, null);
            } else {
                g2.setColor(Look.alpha(Look.leise(), 28));
                g2.fillRect(0, 2, r.width, r.height);
                if (hinweis != null) {
                    g2.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(12f));
                    g2.setColor(Look.leise());
                    g2.drawString(hinweis, (r.width - g2.getFontMetrics().stringWidth(hinweis)) / 2, 2 + r.height / 2 + 4);
                }
            }
            g2.setColor(Look.haarlinie());
            g2.drawRect(0, 2, r.width - 1, r.height - 1);
        } finally {
            g2.dispose();
        }
    }
}
