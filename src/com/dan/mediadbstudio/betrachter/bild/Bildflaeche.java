package com.dan.mediadbstudio.betrachter.bild;

import com.dan.fstyle.FTheme;
import com.dan.mediadbstudio.oberflaeche.Look;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import javax.swing.JComponent;

/**
 * Die Bildfläche (Entscheidung C1-2 A): Einpassen oder 1/32 bis 32×, Zoom per Mausrad um
 * die Mausposition, Verschieben mit gedrückter Maus. Ab 100 % scharfe Pixel, ab 8× ein
 * Raster, ein Schachbrett unter Durchscheinendem. Zum Verkleinern hält sie halbierte
 * Stufen bereit, damit das Bild nicht flimmert.
 */
public class Bildflaeche extends JComponent implements com.dan.mediadbstudio.betrachter.Zoombar {

    private static final long serialVersionUID = 1L;
    public static final double MIN = 1.0 / 32;
    public static final double MAX = 32;
    /** Ab dieser Vergrößerung das Pixelraster. */
    public static final double RASTER = 8;
    private static final double SCHRITT = Math.pow(2, 0.25);

    private final List<BufferedImage> stufen = new ArrayList<>();
    private final FTheme.ThemeListener themenBeobachter = t -> repaint();
    private BufferedImage bild;
    private boolean transparent;
    private boolean einpassen = true;
    private double zoom = 1;
    private double mx;
    private double my;
    private Point ziehen;
    private boolean gezogen;
    private Consumer<Point> beiPixel = p -> { };
    private Consumer<Point> beiProbe = p -> { };
    private Runnable beiZoom = () -> { };

    public Bildflaeche() {
        setOpaque(true);
        setFocusable(true);
        setCursor(Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR));
        MouseAdapter maus = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                requestFocusInWindow();
                ziehen = e.getPoint();
                gezogen = false;
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                if (ziehen == null || bild == null) {
                    return;
                }
                int dx = e.getX() - ziehen.x;
                int dy = e.getY() - ziehen.y;
                if (!gezogen && Math.abs(dx) + Math.abs(dy) < 3) {
                    return;
                }
                gezogen = true;
                setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
                einpassen = false;
                mx -= dx / zoom;
                my -= dy / zoom;
                ziehen = e.getPoint();
                repaint();
                beiPixel.accept(bildpunkt(e.getX(), e.getY()));
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                setCursor(Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR));
                if (!gezogen && bild != null && e.getButton() == MouseEvent.BUTTON1) {
                    Point p = bildpunkt(e.getX(), e.getY());
                    if (p != null) {
                        beiProbe.accept(p);
                    }
                }
                ziehen = null;
            }

            @Override
            public void mouseMoved(MouseEvent e) {
                beiPixel.accept(bildpunkt(e.getX(), e.getY()));
            }

            @Override
            public void mouseExited(MouseEvent e) {
                beiPixel.accept(null);
            }

            @Override
            public void mouseWheelMoved(MouseWheelEvent e) {
                // eine Rastung ist eine Stufe; feine Räder und Touchpads melden Bruchteile und zoomen anteilig
                zoomUm(e.getX(), e.getY(), Math.pow(SCHRITT, -e.getPreciseWheelRotation()));
            }
        };
        addMouseListener(maus);
        addMouseMotionListener(maus);
        addMouseWheelListener(maus);
        addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                if (einpassen) {
                    einpassen();
                }
            }
        });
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

    public void beiPixel(Consumer<Point> c) {
        beiPixel = c;
    }

    public void beiProbe(Consumer<Point> c) {
        beiProbe = c;
    }

    public void beiZoom(Runnable r) {
        beiZoom = r;
    }

    /**
     * Setzt das Bild; {@code behalten} lässt Zoom und Lage stehen (anderer Kanal, anderes
     * Einzelbild gleicher Größe), sonst wird eingepasst.
     */
    public void setzeBild(BufferedImage b, boolean transparent, boolean behalten) {
        boolean gleicheGroesse = bild != null && b != null && b.getWidth() == bild.getWidth()
                && b.getHeight() == bild.getHeight();
        bild = b;
        this.transparent = transparent;
        stufen.clear();
        if (b != null) {
            stufen.add(b);
        }
        if (!behalten || !gleicheGroesse) {
            einpassen();
        }
        repaint();
    }

    public BufferedImage bild() {
        return bild;
    }

    @Override
    public double zoom() {
        return zoom;
    }

    public boolean eingepasst() {
        return einpassen;
    }

    /** Bildmitte im Fenster in Bildkoordinaten. */
    public double mitteX() {
        return mx;
    }

    public double mitteY() {
        return my;
    }

    /** Passt das ganze Bild ein (vergrößert höchstens 8×). */
    @Override
    public void einpassen() {
        einpassen = true;
        if (bild == null) {
            return;
        }
        int w = Math.max(1, getWidth() - 16);
        int h = Math.max(1, getHeight() - 16);
        zoom = Math.max(MIN, Math.min(Math.min((double) w / bild.getWidth(), (double) h / bild.getHeight()), 8));
        mx = bild.getWidth() / 2.0;
        my = bild.getHeight() / 2.0;
        repaint();
        beiZoom.run();
    }

    /** Setzt den Zoom um die Mitte des Fensters. */
    @Override
    public void setzeZoom(double z) {
        zoomUm(getWidth() / 2, getHeight() / 2, z / zoom);
    }

    /** Ändert den Zoom so, dass der Bildpunkt unter (x, y) stehen bleibt. */
    public void zoomUm(int x, int y, double faktor) {
        if (bild == null) {
            return;
        }
        double neu = Math.max(MIN, Math.min(MAX, zoom * faktor));
        if (Math.abs(neu - 1) < 1e-3) {
            neu = 1;
        }
        double bx = mx + (x - getWidth() / 2.0) / zoom;
        double by = my + (y - getHeight() / 2.0) / zoom;
        zoom = neu;
        mx = bx - (x - getWidth() / 2.0) / zoom;
        my = by - (y - getHeight() / 2.0) / zoom;
        einpassen = false;
        repaint();
        beiZoom.run();
    }

    @Override
    public void groesser() {
        setzeZoom(naechsteStufe(zoom, true));
    }

    @Override
    public void kleiner() {
        setzeZoom(naechsteStufe(zoom, false));
    }

    /** Die nächste Viertelstufe (2^(k/4)) über oder unter {@code z}. */
    static double naechsteStufe(double z, boolean hoch) {
        double k = Math.log(z) / Math.log(SCHRITT);
        double r = hoch ? Math.floor(k + 1e-6) + 1 : Math.ceil(k - 1e-6) - 1;
        return Math.max(MIN, Math.min(MAX, Math.pow(SCHRITT, r)));
    }

    /** Der Bildpunkt unter (x, y) im Fenster oder {@code null} außerhalb des Bildes. */
    public Point bildpunkt(int x, int y) {
        if (bild == null) {
            return null;
        }
        double bx = mx + (x - getWidth() / 2.0) / zoom;
        double by = my + (y - getHeight() / 2.0) / zoom;
        int px = (int) Math.floor(bx);
        int py = (int) Math.floor(by);
        if (px < 0 || py < 0 || px >= bild.getWidth() || py >= bild.getHeight()) {
            return null;
        }
        return new Point(px, py);
    }

    /** Wo das Bild im Fenster liegt. */
    public Rectangle bildRechteck() {
        if (bild == null) {
            return new Rectangle();
        }
        double x0 = getWidth() / 2.0 - mx * zoom;
        double y0 = getHeight() / 2.0 - my * zoom;
        return new Rectangle((int) Math.round(x0), (int) Math.round(y0), (int) Math.round(bild.getWidth() * zoom),
                (int) Math.round(bild.getHeight() * zoom));
    }

    /** Die Stufe, aus der beim aktuellen Zoom gezeichnet wird (0 = volle Größe). */
    public int stufe() {
        if (zoom >= 0.5 || bild == null) {
            return 0;
        }
        int k = (int) Math.floor(-Math.log(zoom) / Math.log(2));
        return Math.max(0, Math.min(k, 6));
    }

    private BufferedImage stufenbild(int k) {
        while (stufen.size() <= k) {
            BufferedImage v = stufen.get(stufen.size() - 1);
            int w = Math.max(1, v.getWidth() / 2);
            int h = Math.max(1, v.getHeight() / 2);
            if (w == v.getWidth() && h == v.getHeight()) {
                return v;
            }
            BufferedImage n = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = n.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(v, 0, 0, w, h, null);
            g.dispose();
            stufen.add(n);
        }
        return stufen.get(k);
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(640, 480);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setColor(Look.grund());
            g2.fillRect(0, 0, getWidth(), getHeight());
            if (bild == null) {
                return;
            }
            Rectangle r = bildRechteck();
            Rectangle sicht = r.intersection(new Rectangle(0, 0, getWidth(), getHeight()));
            if (sicht.isEmpty()) {
                return;
            }
            if (transparent) {
                schachbrett(g2, sicht);
            }
            int k = stufe();
            BufferedImage q = stufenbild(k);
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, zoom >= 1
                    ? RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR : RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            Shape alt = g2.getClip();
            g2.clip(sicht);
            g2.drawImage(q, r.x, r.y, r.width, r.height, null);
            if (zoom >= RASTER) {
                raster(g2, r, sicht);
            }
            g2.setClip(alt);
            g2.setColor(Look.haarlinie());
            g2.drawRect(r.x - 1, r.y - 1, r.width + 1, r.height + 1);
        } finally {
            g2.dispose();
        }
    }

    private void schachbrett(Graphics2D g2, Rectangle s) {
        int f = 8;
        Color a = new Color(0x3A3F47);
        Color b = new Color(0x2B2F36);
        for (int y = s.y - s.y % f; y < s.y + s.height; y += f) {
            for (int x = s.x - s.x % f; x < s.x + s.width; x += f) {
                g2.setColor(((x / f + y / f) & 1) == 0 ? a : b);
                g2.fillRect(x, y, f, f);
            }
        }
    }

    private void raster(Graphics2D g2, Rectangle r, Rectangle s) {
        g2.setColor(new Color(0, 0, 0, 70));
        int x0 = (int) Math.floor((s.x - r.x) / zoom);
        int x1 = (int) Math.ceil((s.x + s.width - r.x) / zoom);
        for (int i = x0; i <= x1; i++) {
            int x = r.x + (int) Math.round(i * zoom);
            g2.drawLine(x, s.y, x, s.y + s.height);
        }
        int y0 = (int) Math.floor((s.y - r.y) / zoom);
        int y1 = (int) Math.ceil((s.y + s.height - r.y) / zoom);
        for (int i = y0; i <= y1; i++) {
            int y = r.y + (int) Math.round(i * zoom);
            g2.drawLine(s.x, y, s.x + s.width, y);
        }
    }
}
