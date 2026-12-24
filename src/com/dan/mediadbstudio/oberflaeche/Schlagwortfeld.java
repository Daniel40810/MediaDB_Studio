package com.dan.mediadbstudio.oberflaeche;

import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.ActionEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

/**
 * Mehrere kurze Texte in einem Feld (Stufe H3: Schlagworte, Urheber): jeder ein Plättchen mit ×, dahinter das Eingabefeld.
 * Enter oder ein Trennzeichen legt ab, Rücktaste im leeren Feld holt den letzten zurück, Doppelklick auf ein Plättchen
 * bearbeitet es. Was noch im Eingabefeld steht, zählt mit – sonst ginge es beim Speichern verloren.
 */
public class Schlagwortfeld extends JComponent implements Breitenhoehe {

    private static final long serialVersionUID = 1L;
    private static final int HOEHE = 22;
    private static final int LUECKE = 5;
    private static final int RAND = 5;
    private static final int EINGABE = 96;

    private final List<String> worte = new ArrayList<>();
    private final List<Rectangle> lagen = new ArrayList<>();
    private final JTextField eingabe = new JTextField();
    private final String trenner;
    private final String platzhalter;
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();
    private Runnable beiAenderung = () -> { };
    private transient Predicate<String> markiert = w -> false;
    private boolean still;
    private int ueber = -1;

    /** @param trenner Zeichen, die einen Eintrag abschließen, z. B. {@code ",;"} */
    public Schlagwortfeld(String platzhalter, String trenner) {
        this.platzhalter = platzhalter == null ? "" : platzhalter;
        this.trenner = trenner;
        setLayout(null);
        eingabe.setOpaque(false);
        eingabe.setBorder(BorderFactory.createEmptyBorder(0, 3, 0, 3));
        add(eingabe);
        eingabe.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "wort.ablegen");
        eingabe.getActionMap().put("wort.ablegen", new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                ablegen();
            }
        });
        eingabe.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_BACK_SPACE && eingabe.getText().isEmpty() && !worte.isEmpty()) {
                    zurueckholen(worte.size() - 1);
                    e.consume();
                }
            }
        });
        eingabe.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                getippt();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                getippt();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                getippt();
            }
        });
        eingabe.addFocusListener(new FocusAdapter() {
            @Override
            public void focusGained(FocusEvent e) {
                repaint();
            }

            @Override
            public void focusLost(FocusEvent e) {
                if (!e.isTemporary()) {
                    ablegen();
                }
                repaint();
            }
        });
        MouseAdapter maus = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                if (!isEnabled()) {
                    return;
                }
                int i = plaettchen(e);
                if (i >= 0 && kreuz(lagen.get(i)).contains(e.getPoint())) {
                    worte.remove(i);
                    ueber = -1;
                    geaendert();
                } else if (i >= 0 && e.getClickCount() == 2) {
                    zurueckholen(i);
                }
                eingabe.requestFocusInWindow();
            }

            @Override
            public void mouseMoved(MouseEvent e) {
                int i = isEnabled() ? plaettchen(e) : -1;
                setCursor(Cursor.getPredefinedCursor(i >= 0 ? Cursor.HAND_CURSOR : isEnabled() ? Cursor.TEXT_CURSOR
                        : Cursor.DEFAULT_CURSOR));
                if (i != ueber) {
                    ueber = i;
                    repaint();
                }
            }

            @Override
            public void mouseExited(MouseEvent e) {
                ueber = -1;
                repaint();
            }
        };
        addMouseListener(maus);
        addMouseMotionListener(maus);
        faerben();
    }

    // ------------------------------------------------------------------ Werte

    /** Alle Einträge, der noch nicht abgelegte eingeschlossen. */
    public List<String> werte() {
        List<String> l = new ArrayList<>(worte);
        for (String t : teile(eingabe.getText())) {
            if (!l.contains(t)) {
                l.add(t);
            }
        }
        return l;
    }

    /** Setzt die Einträge, ohne {@link #beiAenderung} zu rufen. */
    public void setze(List<String> neu) {
        if (neu.equals(werte())) {
            return;
        }
        still = true;
        try {
            worte.clear();
            neu.stream().distinct().forEach(worte::add);
            eingabe.setText("");
        } finally {
            still = false;
        }
        neuAuslegen();
    }

    /** Jede Änderung von Hand. */
    public void beiAenderung(Runnable r) {
        beiAenderung = r == null ? () -> { } : r;
    }

    /** Welche Einträge hervorgehoben sind (Fundworte der Suche). */
    public void markiere(Predicate<String> p) {
        markiert = p == null ? w -> false : p;
        repaint();
    }

    /** Das Eingabefeld hinter den Plättchen. */
    public JTextField eingabe() {
        return eingabe;
    }

    private List<String> teile(String t) {
        List<String> l = new ArrayList<>();
        StringBuilder b = new StringBuilder();
        for (char c : (t + '\n').toCharArray()) {
            if (c == '\n' || trenner.indexOf(c) >= 0) {
                String s = b.toString().strip();
                if (!s.isEmpty() && !l.contains(s)) {
                    l.add(s);
                }
                b.setLength(0);
            } else {
                b.append(c);
            }
        }
        return l;
    }

    private void getippt() {
        if (still) {
            return;
        }
        String t = eingabe.getText();
        if (t.chars().anyMatch(c -> trenner.indexOf(c) >= 0)) {
            // das Dokument darf sich nicht in seiner eigenen Meldung ändern
            javax.swing.SwingUtilities.invokeLater(this::ablegen);
        }
        beiAenderung.run();
        repaint();
    }

    /** Macht aus dem Eingabefeld Plättchen. */
    public void ablegen() {
        List<String> l = teile(eingabe.getText());
        if (eingabe.getText().isEmpty()) {
            return;
        }
        List<String> vorher = werte();
        still = true;
        try {
            l.stream().filter(w -> !worte.contains(w)).forEach(worte::add);
            eingabe.setText("");
        } finally {
            still = false;
        }
        neuAuslegen();
        if (!vorher.equals(werte())) {
            beiAenderung.run();
        }
    }

    private void zurueckholen(int i) {
        ablegen();
        String w = worte.remove(i);
        still = true;
        try {
            eingabe.setText(w);
        } finally {
            still = false;
        }
        neuAuslegen();
        // der Eintrag steht jetzt am Ende: das ist eine Änderung der Folge
        beiAenderung.run();
    }

    private void geaendert() {
        neuAuslegen();
        beiAenderung.run();
    }

    private void neuAuslegen() {
        revalidate();
        doLayout();
        repaint();
    }

    // ------------------------------------------------------------------ Auslegen

    @Override
    public void setEnabled(boolean ja) {
        super.setEnabled(ja);
        eingabe.setEnabled(ja);
        eingabe.setVisible(ja);
        repaint();
    }

    private FontMetrics masse() {
        return Look.masse(this, getFont());
    }

    private int auslegen(int breite, List<Rectangle> l, Rectangle feld) {
        FontMetrics fm = masse();
        int x = RAND;
        int y = RAND;
        int kreuz = isEnabled() ? 18 : 8;
        for (String w : worte) {
            int b = Math.min(breite - 2 * RAND, 10 + fm.stringWidth(w) + kreuz);
            if (x > RAND && x + b > breite - RAND) {
                x = RAND;
                y += HOEHE + LUECKE;
            }
            l.add(new Rectangle(x, y, b, HOEHE));
            x += b + LUECKE;
        }
        if (isEnabled()) {
            if (x > RAND && x + EINGABE > breite - RAND) {
                x = RAND;
                y += HOEHE + LUECKE;
            }
            feld.setBounds(x, y, Math.max(20, breite - RAND - x), HOEHE);
        }
        return y + HOEHE + RAND;
    }

    @Override
    public void doLayout() {
        lagen.clear();
        Rectangle f = new Rectangle();
        auslegen(getWidth(), lagen, f);
        eingabe.setBounds(f);
    }

    /** Die Plättchen in der Folge der Worte (für Prüfklassen). */
    public List<Rectangle> plaettchen() {
        return List.copyOf(lagen);
    }

    @Override
    public int hoeheBei(int breite) {
        return auslegen(breite, new ArrayList<>(), new Rectangle());
    }

    @Override
    public Dimension getPreferredSize() {
        int w = getWidth() > 0 ? getWidth() : 240;
        return new Dimension(w, hoeheBei(w));
    }

    private int plaettchen(MouseEvent e) {
        for (int i = 0; i < lagen.size(); i++) {
            if (lagen.get(i).contains(e.getPoint())) {
                return i;
            }
        }
        return -1;
    }

    private static Rectangle kreuz(Rectangle r) {
        return new Rectangle(r.x + r.width - 19, r.y, 19, r.height);
    }

    // ------------------------------------------------------------------ Malen

    @Override
    public void addNotify() {
        super.addNotify();
        FTheme.getInstance().addThemeListener(themenBeobachter);
        faerben();
    }

    @Override
    public void removeNotify() {
        FTheme.getInstance().removeThemeListener(themenBeobachter);
        super.removeNotify();
    }

    private void faerben() {
        setFont(Look.schrift(FFontRole.BODY).deriveFont(12.5f));
        eingabe.setFont(getFont());
        eingabe.setForeground(Look.text());
        eingabe.setCaretColor(Look.primaer());
        eingabe.setSelectionColor(Look.alpha(Look.primaer(), 110));
        eingabe.setSelectedTextColor(Look.text());
        neuAuslegen();
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            Look.glatt(g2);
            boolean fokus = eingabe.hasFocus();
            g2.setColor(isEnabled() ? Look.flaeche() : Look.alpha(Look.flaeche(), 120));
            g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 14, 14);
            g2.setStroke(new BasicStroke(fokus ? 1.5f : 1f));
            g2.setColor(fokus ? Look.alpha(Look.primaer(), 210) : Look.haarlinie());
            g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 14, 14);
            g2.setFont(getFont());
            FontMetrics fm = g2.getFontMetrics();
            int grund = (HOEHE + fm.getAscent() - fm.getDescent()) / 2;
            g2.setStroke(new BasicStroke(1.2f));
            for (int i = 0; i < lagen.size() && i < worte.size(); i++) {
                Rectangle r = lagen.get(i);
                boolean fund = markiert.test(worte.get(i));
                Color ton = Look.primaer();
                g2.setColor(Look.alpha(ton, fund ? 150 : i == ueber ? 90 : 52));
                g2.fillRoundRect(r.x, r.y, r.width - 1, r.height - 1, 12, 12);
                g2.setColor(Look.alpha(ton, fund ? 255 : 150));
                g2.drawRoundRect(r.x, r.y, r.width - 1, r.height - 1, 12, 12);
                g2.setColor(isEnabled() ? Look.text() : Look.leise());
                int platz = r.width - 9 - (isEnabled() ? 18 : 6);
                String w = worte.get(i);
                while (w.length() > 1 && fm.stringWidth(w) > platz) {
                    w = w.substring(0, w.length() - 2) + "…";
                }
                g2.drawString(w, r.x + 8, r.y + grund);
                if (isEnabled()) {
                    g2.setColor(i == ueber ? Look.text() : Look.leise());
                    int mx = r.x + r.width - 11;
                    int my = r.y + r.height / 2;
                    g2.drawLine(mx - 3, my - 3, mx + 3, my + 3);
                    g2.drawLine(mx - 3, my + 3, mx + 3, my - 3);
                }
            }
            if (worte.isEmpty() && eingabe.getText().isEmpty()) {
                g2.setColor(Look.alpha(Look.leise(), 170));
                g2.drawString(isEnabled() ? platzhalter : "–", RAND + 4, RAND + grund);
            }
        } finally {
            g2.dispose();
        }
    }
}
