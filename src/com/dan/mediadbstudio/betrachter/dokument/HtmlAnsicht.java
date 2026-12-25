package com.dan.mediadbstudio.betrachter.dokument;

import com.dan.fscrollpane.FScrollPane;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import javax.swing.BorderFactory;
import javax.swing.JEditorPane;
import javax.swing.JPanel;
import javax.swing.event.HyperlinkEvent;
import javax.swing.text.AttributeSet;
import javax.swing.text.BadLocationException;
import javax.swing.text.DefaultHighlighter;
import javax.swing.text.Document;
import javax.swing.text.Element;
import javax.swing.text.Highlighter;
import javax.swing.text.Position;
import javax.swing.text.StyleConstants;
import javax.swing.text.View;
import javax.swing.text.ViewFactory;
import javax.swing.text.html.HTML;
import javax.swing.text.html.HTMLDocument;
import javax.swing.text.html.HTMLEditorKit;
import javax.swing.text.rtf.RTFEditorKit;

/**
 * HTML und RTF gerendert – wie eine Seite Papier, weiß hinterlegt (nach {@code HtmlAnsicht} aus
 * ORD_Studio). HTML lädt nichts von außen: Stilverweise, {@code <base>}, Skripte, Rahmen und
 * {@code url(…)} in CSS fallen vor dem Rendern weg, Bilder bleiben Platzhalter. Ein Verweis
 * zeigt sein Ziel in der Meldezeile; gefolgt wird ihm nicht.
 */
public class HtmlAnsicht extends JPanel implements Durchsuchbar {

    private static final long serialVersionUID = 1L;
    /** Bilder ohne Größenangabe werden höchstens so breit. */
    public static final int BILD_MAX = 560;

    private static final Pattern[] WEG = {
        Pattern.compile("(?is)<script\\b.*?</script\\s*>"),
        Pattern.compile("(?is)<iframe\\b.*?</iframe\\s*>"),
        Pattern.compile("(?is)<(link|base|frame|frameset|iframe|embed)\\b[^>]*>"),
        Pattern.compile("(?is)</frameset\\s*>"),
        Pattern.compile("(?i)@import[^;]*;")
    };
    private static final Pattern URL = Pattern.compile("(?i)url\\s*\\(");

    private final Dokumentdaten daten;
    private final JEditorPane seite = new JEditorPane();
    private final List<int[]> treffer = new ArrayList<>();
    private final List<Object> marken = new ArrayList<>();
    private int vorn = -1;
    private String fehler;

    /**
     * @param melden Text für die Meldezeile ({@code null} leert)
     */
    public HtmlAnsicht(Dokumentdaten d, Consumer<String> melden) {
        super(new BorderLayout());
        this.daten = d;
        seite.setEditable(false);
        seite.setBorder(BorderFactory.createEmptyBorder(18, 22, 18, 22));
        seite.setBackground(Color.WHITE);
        seite.putClientProperty(JEditorPane.HONOR_DISPLAY_PROPERTIES, Boolean.FALSE);
        try {
            if (d.art() == Dokumentart.RTF) {
                RTFEditorKit kit = new RTFEditorKit();
                seite.setEditorKit(kit);
                Document doc = kit.createDefaultDocument();
                kit.read(new ByteArrayInputStream(d.roh()), doc, 0);
                seite.setDocument(doc);
            } else {
                ArchivKit kit = new ArchivKit(d.bilder());
                seite.setEditorKit(kit);
                HTMLDocument doc = (HTMLDocument) kit.createDefaultDocument();
                doc.putProperty("IgnoreCharsetDirective", Boolean.TRUE);
                doc.getStyleSheet().addRule("body { font-family: SansSerif; font-size: 12pt; color: #1f2a33; }");
                kit.read(new StringReader(saeubern(d.text())), doc, 0);
                seite.setDocument(doc);
            }
        } catch (Exception e) {
            fehler = e.getMessage() == null ? e.toString() : e.getMessage();
            seite.setContentType("text/plain");
            seite.setText("Nicht darstellbar: " + fehler);
        }
        seite.setCaretPosition(0);
        seite.addHyperlinkListener(e -> {
            String ziel = e.getDescription();
            if (e.getEventType() == HyperlinkEvent.EventType.ENTERED) {
                melden.accept("Verweis: " + ziel);
            } else if (e.getEventType() == HyperlinkEvent.EventType.EXITED) {
                melden.accept(null);
            } else if (e.getEventType() == HyperlinkEvent.EventType.ACTIVATED) {
                melden.accept(ziel + " – der Betrachter folgt Verweisen nicht");
            }
        });
        FScrollPane r = new FScrollPane(seite);
        r.setBorder(BorderFactory.createEmptyBorder());
        r.getVerticalScrollBar().setUnitIncrement(18);
        r.getViewport().setBackground(Color.WHITE);
        add(r, BorderLayout.CENTER);
    }

    /** Was vor dem Rendern wegfällt, damit nichts von außen nachlädt. */
    public static String saeubern(String html) {
        String s = html;
        for (Pattern p : WEG) {
            s = p.matcher(s).replaceAll("");
        }
        return URL.matcher(s).replaceAll("x-url(");
    }

    public JEditorPane seite() {
        return seite;
    }

    /** Fehler beim Rendern oder {@code null}. */
    public String fehler() {
        return fehler;
    }

    /** Der gerenderte Text (ohne Auszeichnung). */
    public String text() {
        try {
            return seite.getDocument().getText(0, seite.getDocument().getLength());
        } catch (BadLocationException e) {
            return "";
        }
    }

    /** Wie viele Bilder die Seite aus dem Archiv zeigt. */
    public int bilderGezeigt() {
        return daten.bilder().size();
    }

    // ------------------------------------------------------------------ Suche

    @Override
    public int suchen(Suchmuster muster) {
        Rollen.lasse(seite);
        treffer.clear();
        treffer.addAll(muster.finden(text()));
        vorn = treffer.isEmpty() ? -1 : 0;
        marken();
        return treffer.size();
    }

    @Override
    public void zeigeTreffer(int i) {
        if (treffer.isEmpty()) {
            return;
        }
        vorn = ((i % treffer.size()) + treffer.size()) % treffer.size();
        marken();
        Rollen.halte(seite, treffer.get(vorn)[0], treffer.get(vorn)[1]);
    }

    @Override
    public List<Stelle> stellen() {
        return Durchsuchbar.stellen(text(), treffer);
    }

    /** Die markierten Stellen im gerenderten Text. */
    public List<int[]> treffer() {
        return java.util.Collections.unmodifiableList(treffer);
    }

    private void marken() {
        Highlighter h = seite.getHighlighter();
        for (Object m : marken) {
            h.removeHighlight(m);
        }
        marken.clear();
        Highlighter.HighlightPainter alle = new DefaultHighlighter.DefaultHighlightPainter(new Color(255, 214, 102, 150));
        Highlighter.HighlightPainter aktuell = new DefaultHighlighter.DefaultHighlightPainter(new Color(255, 140, 40, 200));
        for (int i = 0; i < treffer.size(); i++) {
            try {
                marken.add(h.addHighlight(treffer.get(i)[0], treffer.get(i)[1], i == vorn ? aktuell : alle));
            } catch (BadLocationException e) {
                // nichts
            }
        }
    }

    // ------------------------------------------------------------------ HTML ohne Nachladen

    /** HTMLEditorKit, dessen Bilder aus dem Archiv kommen und das Objekte nicht ausführt. */
    private static final class ArchivKit extends HTMLEditorKit {
        private static final long serialVersionUID = 1L;
        private final Map<String, BufferedImage> bilder;

        ArchivKit(Map<String, BufferedImage> bilder) {
            this.bilder = bilder;
        }

        @Override
        public ViewFactory getViewFactory() {
            return new HTMLFactory() {
                @Override
                public View create(Element e) {
                    Object n = e.getAttributes().getAttribute(StyleConstants.NameAttribute);
                    if (n == HTML.Tag.IMG) {
                        Object src = e.getAttributes().getAttribute(HTML.Attribute.SRC);
                        return new Bild(e, src == null ? null : bilder.get(src.toString()), "Bild");
                    }
                    if (n == HTML.Tag.OBJECT || n == HTML.Tag.APPLET || n == HTML.Tag.FRAME) {
                        return new Bild(e, null, "Objekt");
                    }
                    if (n == HTML.Tag.INPUT && "image".equalsIgnoreCase(String.valueOf(e.getAttributes()
                            .getAttribute(HTML.Attribute.TYPE)))) {
                        return new Bild(e, null, "Bild");
                    }
                    return super.create(e);
                }
            };
        }
    }

    /** Ein Bild aus dem Archiv oder ein Platzhalter mit dem Alternativtext. */
    private static final class Bild extends View {
        private final BufferedImage bild;
        private final String art;
        private final int breite;
        private final int hoehe;
        private final String alt;

        Bild(Element e, BufferedImage bild, String art) {
            super(e);
            this.bild = bild;
            this.art = art;
            AttributeSet a = e.getAttributes();
            Object at = a.getAttribute(HTML.Attribute.ALT);
            this.alt = at == null ? "" : at.toString();
            int w = zahl(a.getAttribute(HTML.Attribute.WIDTH));
            int h = zahl(a.getAttribute(HTML.Attribute.HEIGHT));
            if (bild != null) {
                double v = bild.getHeight() / (double) bild.getWidth();
                if (w <= 0 && h <= 0) {
                    w = Math.min(bild.getWidth(), BILD_MAX);
                    h = (int) Math.round(w * v);
                } else if (w <= 0) {
                    w = (int) Math.round(h / v);
                } else if (h <= 0) {
                    h = (int) Math.round(w * v);
                }
            } else {
                w = w <= 0 ? 220 : w;
                h = h <= 0 ? 90 : h;
            }
            this.breite = w;
            this.hoehe = h;
        }

        private static int zahl(Object o) {
            if (o == null) {
                return -1;
            }
            try {
                return Integer.parseInt(o.toString().replace("px", "").trim());
            } catch (NumberFormatException e) {
                return -1;
            }
        }

        @Override
        public float getPreferredSpan(int axis) {
            return axis == View.X_AXIS ? breite + 4 : hoehe + 4;
        }

        @Override
        public float getAlignment(int axis) {
            return axis == View.Y_AXIS ? 1f : 0f;
        }

        @Override
        public void paint(Graphics g, Shape a) {
            Rectangle r = a.getBounds();
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                int x = r.x + 2;
                int y = r.y + 2;
                if (bild != null) {
                    g2.drawImage(bild, x, y, breite, hoehe, null);
                    g2.setColor(new Color(0xCCCCCC));
                    g2.drawRect(x, y, breite - 1, hoehe - 1);
                    return;
                }
                g2.setColor(new Color(0xF1F3F5));
                g2.fillRoundRect(x, y, breite - 1, hoehe - 1, 8, 8);
                g2.setColor(new Color(0x9AA3AF));
                g2.setStroke(new BasicStroke(1f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 1f, new float[] {4, 3}, 0));
                g2.drawRoundRect(x, y, breite - 1, hoehe - 1, 8, 8);
                g2.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
                FontMetrics fm = g2.getFontMetrics();
                String t = art + (alt.isEmpty() ? " – nicht geladen" : ": " + alt);
                while (t.length() > 4 && fm.stringWidth(t) > breite - 12) {
                    t = t.substring(0, t.length() - 2);
                }
                g2.drawString(t, x + 6, y + Math.min(hoehe - 6, 16));
            } finally {
                g2.dispose();
            }
        }

        @Override
        public Shape modelToView(int pos, Shape a, Position.Bias b) {
            Rectangle r = a.getBounds();
            if (pos == getEndOffset()) {
                r.x += r.width;
            }
            r.width = 0;
            return r;
        }

        @Override
        public int viewToModel(float x, float y, Shape a, Position.Bias[] bias) {
            Rectangle r = a.getBounds();
            if (x < r.x + r.width / 2f) {
                bias[0] = Position.Bias.Forward;
                return getStartOffset();
            }
            bias[0] = Position.Bias.Backward;
            return getEndOffset();
        }
    }
}
