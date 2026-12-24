package com.dan.mediadbstudio.app;

import com.dan.fbutton.FButton;
import com.dan.fbutton.FButtonVariant;
import com.dan.fDialog.FDialog;
import com.dan.ficons.FIconType;
import com.dan.fstyle.FFontRole;
import com.dan.mediadbstudio.Version;
import com.dan.mediadbstudio.ablage.Ablage;
import com.dan.mediadbstudio.oberflaeche.Look;
import com.dan.mediadbstudio.protokoll.Protokoll;
import com.dan.steuerhaus.thema.Faerber;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.ImageIcon;
import javax.swing.JLabel;
import javax.swing.JPanel;

/** „Über MediaDB_Studio“: Symbol, Version, Stufe und wo das Studio seine Dateien ablegt. */
public final class UeberDialog {

    private final FDialog dialog;
    private final Map<String, String> angaben = new LinkedHashMap<>();

    public UeberDialog(Window besitzer) {
        dialog = new FDialog(besitzer, "Über MediaDB_Studio", true);
        dialog.setLogoType(FIconType.HARBOR);

        angaben.put("Version", Version.STUDIO + " · Stufe " + Version.STUFE);
        angaben.put("Schema", "MEDIADB " + Version.SCHEMA_ERWARTET + " · Stand der Skripte " + Version.SCHEMA_STAND);
        angaben.put("Java", System.getProperty("java.version") + " · " + System.getProperty("java.vendor", "?"));
        angaben.put("Ablage", Ablage.ordner().getAbsolutePath());
        angaben.put("Protokoll", Protokoll.datei() == null ? "–" : Protokoll.datei().getAbsolutePath());

        JLabel bild = new JLabel(new ImageIcon(Programmsymbol.malen(128)));
        JLabel name = new JLabel("MediaDB_Studio");
        name.setFont(Look.schrift(FFontRole.DISPLAY).deriveFont(28f));
        name.setForeground(Look.text());
        JLabel zeile = new JLabel("Medien in Oracle – als BLOB, als BFILE oder als Adresse");
        zeile.setFont(Look.schrift(FFontRole.BODY));
        zeile.setForeground(Look.leise());

        JPanel tabelle = new JPanel(new GridBagLayout());
        tabelle.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.anchor = GridBagConstraints.WEST;
        c.insets = new Insets(3, 0, 3, 14);
        int y = 0;
        for (Map.Entry<String, String> e : angaben.entrySet()) {
            c.gridy = y++;
            c.gridx = 0;
            c.weightx = 0;
            JLabel k = new JLabel(e.getKey());
            k.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(Font.BOLD));
            k.setForeground(Look.gold());
            tabelle.add(k, c);
            c.gridx = 1;
            c.weightx = 1;
            JLabel v = new JLabel(e.getValue());
            v.setFont(Look.schrift(FFontRole.BODY));
            v.setForeground(Look.text());
            tabelle.add(v, c);
        }

        JPanel texte = new JPanel(new BorderLayout(0, 6));
        texte.setOpaque(false);
        JPanel kopf = new JPanel(new BorderLayout(0, 2));
        kopf.setOpaque(false);
        kopf.add(name, BorderLayout.NORTH);
        kopf.add(zeile, BorderLayout.SOUTH);
        texte.add(kopf, BorderLayout.NORTH);
        texte.add(tabelle, BorderLayout.CENTER);

        FButton zu = new FButton("Schließen");
        zu.setVariant(FButtonVariant.PRIMARY);
        zu.addActionListener(e -> dialog.dispose());
        JPanel unten = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        unten.setOpaque(false);
        unten.add(zu);

        JPanel inhalt = dialog.getComponentPane();
        inhalt.setLayout(new BorderLayout(20, 14));
        inhalt.setBorder(BorderFactory.createEmptyBorder(20, 22, 18, 22));
        inhalt.add(bild, BorderLayout.WEST);
        inhalt.add(texte, BorderLayout.CENTER);
        inhalt.add(unten, BorderLayout.SOUTH);
        dialog.setComponentPaneColor(Look.grund());
        dialog.setPreferredDialogSize(new Dimension(760, 330));
        dialog.getRootPane().setDefaultButton(zu);
        Faerber.faerbe(dialog.getRootPane());
    }

    public void zeigen() {
        dialog.setLocationRelativeTo(dialog.getOwner());
        dialog.setVisible(true);
    }

    public FDialog dialog() {
        return dialog;
    }

    /** Die angezeigten Angaben (für Prüfklassen). */
    public Map<String, String> angaben() {
        return angaben;
    }
}
