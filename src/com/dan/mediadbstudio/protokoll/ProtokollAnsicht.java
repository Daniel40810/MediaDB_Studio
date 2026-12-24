package com.dan.mediadbstudio.protokoll;

import com.dan.fbutton.FButton;
import com.dan.fbutton.FButtonVariant;
import com.dan.fscrollpane.FScrollPane;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.mediadbstudio.oberflaeche.Dateiwahl;
import com.dan.mediadbstudio.oberflaeche.Look;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextPane;
import javax.swing.SwingUtilities;
import javax.swing.text.BadLocationException;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;
import javax.swing.text.StyledDocument;

/**
 * Die Protokollansicht (unten im Dock): jeder Eintrag aus dem {@link Protokoll}
 * farbig nach Stufe; Knöpfe zum Leeren und zum Speichern als SQL-Skript.
 */
public class ProtokollAnsicht extends JPanel {

    private static final long serialVersionUID = 1L;

    private final JTextPane text = new JTextPane();
    private final JLabel zaehler = new JLabel();
    private final SimpleDateFormat uhr = new SimpleDateFormat("HH:mm:ss", Locale.GERMANY);
    private final JPanel kopf = new JPanel(new BorderLayout());
    private int sql;
    private int fehler;

    private final transient Protokoll.Beobachter beobachter = e -> SwingUtilities.invokeLater(() -> anhaengen(e));
    private final transient FTheme.ThemeListener themaBeobachter = t -> neuAufbauen();

    public ProtokollAnsicht() {
        super(new BorderLayout());
        text.setEditable(false);
        text.setBorder(BorderFactory.createEmptyBorder(6, 12, 6, 12));
        FScrollPane rollen = new FScrollPane(text);
        rollen.setBorder(null);

        FButton leeren = new FButton("Leeren");
        leeren.setVariant(FButtonVariant.GHOST);
        leeren.addActionListener(e -> {
            Protokoll.leeren();
            neuAufbauen();
        });
        FButton skript = new FButton("Als SQL-Skript …");
        skript.setVariant(FButtonVariant.GHOST);
        skript.addActionListener(e -> skriptSpeichern(this));
        JPanel knoepfe = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 2));
        knoepfe.setOpaque(false);
        knoepfe.add(leeren);
        knoepfe.add(skript);
        kopf.setOpaque(true);
        kopf.setBorder(BorderFactory.createEmptyBorder(2, 12, 2, 6));
        // in der Mitte statt links: dort bekommt der Text allen Platz bis zu den Knöpfen und wird nicht beschnitten
        kopf.add(zaehler, BorderLayout.CENTER);
        kopf.add(knoepfe, BorderLayout.EAST);

        add(kopf, BorderLayout.NORTH);
        add(rollen, BorderLayout.CENTER);
        neuAufbauen();
    }

    @Override
    public void addNotify() {
        super.addNotify();
        Protokoll.beobachten(beobachter);
        FTheme.getInstance().addThemeListener(themaBeobachter);
        neuAufbauen();
    }

    @Override
    public void removeNotify() {
        Protokoll.nichtMehrBeobachten(beobachter);
        FTheme.getInstance().removeThemeListener(themaBeobachter);
        super.removeNotify();
    }

    /** Baut den Inhalt aus dem Speicher neu auf (auch nach einem Themenwechsel). */
    public final void neuAufbauen() {
        setBackground(Look.grund());
        kopf.setBackground(Look.flaeche());
        zaehler.setFont(Look.schrift(FFontRole.CAPTION));
        zaehler.setForeground(Look.leise());
        text.setBackground(Look.grund());
        text.setCaretColor(Look.text());
        text.setFont(Look.mono(12f));
        text.setText("");
        sql = 0;
        fehler = 0;
        for (Protokoll.Eintrag e : Protokoll.eintraege()) {
            anhaengen(e);
        }
        zaehlerSetzen();
    }

    /** Der angezeigte Text (für Prüfklassen). */
    public String inhalt() {
        return text.getText();
    }

    private void anhaengen(Protokoll.Eintrag e) {
        StyledDocument d = text.getStyledDocument();
        try {
            d.insertString(d.getLength(), uhr.format(new Date(e.zeit)) + "  ", stil(Look.leise(), false));
            d.insertString(d.getLength(), String.format(Locale.ROOT, "%-7s ", e.stufe.name()), stil(farbe(e), true));
            d.insertString(d.getLength(), e.text + "\n", stil(e.fehler != null ? Look.fehler() : Look.text(), false));
            text.setCaretPosition(d.getLength());
        } catch (BadLocationException x) {
            throw new IllegalStateException(x);
        }
        if (e.istSql()) {
            sql++;
        }
        if (e.stufe == Protokoll.Stufe.FEHLER || e.fehler != null) {
            fehler++;
        }
        zaehlerSetzen();
    }

    private void zaehlerSetzen() {
        zaehler.setText(sql + (sql == 1 ? " Anweisung" : " Anweisungen") + (fehler > 0 ? " · " + fehler + " Fehler" : "")
                + (Protokoll.datei() == null ? "" : " · " + Protokoll.datei().getName()));
    }

    private static Color farbe(Protokoll.Eintrag e) {
        if (e.fehler != null) {
            return Look.fehler();
        }
        switch (e.stufe) {
            case SQL:
                return Look.primaer();
            case OK:
                return Look.ok();
            case WARNUNG:
                return Look.warnung();
            case FEHLER:
                return Look.fehler();
            default:
                return Look.leise();
        }
    }

    private static SimpleAttributeSet stil(Color c, boolean fett) {
        SimpleAttributeSet a = new SimpleAttributeSet();
        StyleConstants.setForeground(a, c);
        StyleConstants.setBold(a, fett);
        return a;
    }

    /** Fragt nach einer Datei und schreibt das Protokoll als SQL-Skript hinein. */
    public static void skriptSpeichern(java.awt.Component besitzer) {
        File f = Dateiwahl.speichern(besitzer, "Protokoll als SQL-Skript speichern", "protokoll", "mediadbstudio_protokoll_"
                + new SimpleDateFormat("yyyyMMdd_HHmm", Locale.ROOT).format(new Date()) + ".sql", Dateiwahl.SQL);
        if (f == null) {
            return;
        }
        try {
            Files.write(f.toPath(), Protokoll.alsSkript().getBytes(StandardCharsets.UTF_8));
            Protokoll.ok("Protokoll als SQL-Skript gespeichert: " + f.getAbsolutePath());
        } catch (IOException x) {
            Protokoll.fehler("SQL-Skript nicht gespeichert", x);
        }
    }
}
