package com.dan.mediadbstudio.oberflaeche;

import com.dan.ffilechooser.FFileChooser;
import com.dan.ffilechooser.FFileChooserBuilder;
import com.dan.ffilechooser.FFileChooserMemory;
import com.dan.ffilechooser.FFileChooserStyler;
import com.dan.ffilechooser.FFileFilter;
import com.dan.mediadbstudio.ablage.Ablage;
import com.dan.mediadbstudio.ablage.Einstellungen;
import com.dan.mediadbstudio.protokoll.Protokoll;
import com.dan.steuerhaus.thema.Faerber;
import java.awt.Component;
import java.awt.GraphicsEnvironment;
import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Objects;

/**
 * Die Dateiauswahl des Studios (seit 1.0.1): ein Weg für alle Stellen, die nach einer Datei fragen. Dahinter steht
 * {@code FFileChooser} aus FStyle statt des hellen {@code JFileChooser} – in den Farben des Themas, mit Orten,
 * Pfadleiste, Vorschau und Rückfrage vor dem Überschreiben.
 *
 * <p>Jede Stelle nennt ihren <b>Zweck</b> ({@code protokoll}, {@code bericht}, {@code laden} …): Unter ihm merkt
 * sich der Dialog den Ordner, sodass das Protokoll nicht dort landet, wo zuletzt Medien geholt wurden. Ordner,
 * Fenstergröße und Schalter stehen in {@code dateiwahl.properties} in der Ablage ({@code ~/.mediadbstudio}).</p>
 *
 * <p>Prüfklassen setzen mit {@link #waehlerSetzen(Waehler)} einen Stellvertreter ein und sehen so, wonach eine
 * Stelle fragt, ohne dass ein Fenster aufgeht.</p>
 */
public final class Dateiwahl {

    /** Was gefragt ist. */
    public enum Art {
        OEFFNEN, MEHRERE, SPEICHERN
    }

    /**
     * Eine Frage nach Dateien.
     *
     * @param zweck     unter diesem Namen merkt sich der Dialog den Ordner
     * @param vorschlag Dateiname beim Speichern, sonst {@code null}
     * @param filter    der erste ist gewählt; „Alle Dateien“ kommt von selbst dazu
     * @param vorschau  {@code true}: Vorschau an; {@code null}: wie zuletzt
     */
    public record Anfrage(Art art, String titel, String zweck, String vorschlag, List<FFileFilter> filter,
            Boolean vorschau) {

        public Anfrage {
            Objects.requireNonNull(art);
            Objects.requireNonNull(titel);
            Objects.requireNonNull(zweck);
            filter = List.copyOf(filter);
        }
    }

    /** Wer die Frage beantwortet – der Dialog oder, in Prüfklassen, ein Stellvertreter. */
    @FunctionalInterface
    public interface Waehler {

        /** Die gewählten Dateien; leer, wenn abgebrochen wurde. */
        List<File> waehle(Component besitzer, Anfrage anfrage);
    }

    public static final FFileFilter SQL = FFileFilter.of("SQL-Skript", "sql");
    public static final FFileFilter MARKDOWN = FFileFilter.of("Markdown", "md");
    public static final FFileFilter PROTOKOLL = FFileFilter.of("Protokoll", "txt", "lst");
    public static final FFileFilter BINAER = FFileFilter.of("Binärdatei", "bin");
    public static final FFileFilter JPEG = FFileFilter.of("JPEG-Bild", "jpg", "jpeg");
    public static final FFileFilter PNG = FFileFilter.of("PNG-Bild", "png");
    public static final FFileFilter BITMAP = FFileFilter.of("Bitmap", "bmp");
    /** Das Detailblatt als PDF (seit 1.0.2). */
    public static final FFileFilter PDF = FFileFilter.of("PDF-Dokument", "pdf");
    /** Bilddateien – mit kurzem Namen, damit er in die Auswahl der Filter passt; ob ORDX eine liest, zeigt sich danach. */
    public static final FFileFilter BILDER = new FFileFilter("Bilder (*.jpg, *.png …)", "jpg", "jpeg", "png", "gif", "bmp",
            "tif", "tiff");

    /** Name der Datei in der Ablage. */
    public static final String DATEI = "dateiwahl.properties";

    private static final String ORDNER = "ffilechooser.dir.";

    private static Waehler waehler;
    private static Speicher speicher;

    private Dateiwahl() {
    }

    // ------------------------------------------------------------------ Fragen

    /** Fragt nach einer Datei zum Öffnen; {@code null}, wenn abgebrochen wurde. */
    public static File oeffnen(Component besitzer, String titel, String zweck, Boolean vorschau, FFileFilter... filter) {
        List<File> l = fragen(besitzer, new Anfrage(Art.OEFFNEN, titel, zweck, null, List.of(filter), vorschau));
        return l.isEmpty() ? null : l.get(0);
    }

    /** Fragt nach einer oder mehreren Dateien zum Öffnen; leer, wenn abgebrochen wurde. */
    public static List<File> mehrere(Component besitzer, String titel, String zweck, FFileFilter... filter) {
        return fragen(besitzer, new Anfrage(Art.MEHRERE, titel, zweck, null, List.of(filter), null));
    }

    /**
     * Fragt nach dem Ziel zum Speichern; {@code null}, wenn abgebrochen wurde. Fehlt dem getippten Namen die Endung,
     * hängt der Dialog die des gewählten Filters an; gibt es die Datei schon, fragt er, bevor er sie hergibt.
     */
    public static File speichern(Component besitzer, String titel, String zweck, String vorschlag, FFileFilter... filter) {
        List<File> l = fragen(besitzer, new Anfrage(Art.SPEICHERN, titel, zweck, vorschlag, List.of(filter), null));
        return l.isEmpty() ? null : l.get(0);
    }

    /** Stellt die Frage – dem Stellvertreter, wenn einer gesetzt ist, sonst dem Dialog. */
    public static List<File> fragen(Component besitzer, Anfrage a) {
        Waehler w = waehler;
        if (w != null) {
            List<File> l = w.waehle(besitzer, a);
            return l == null ? List.of() : List.copyOf(l);
        }
        if (GraphicsEnvironment.isHeadless()) {
            return List.of();
        }
        FFileChooser fc = bauen(besitzer, a);
        return a.art() == Art.MEHRERE ? fc.showDialogMulti() : fc.showDialog() == null ? List.of() : List.of(fc
                .getSelectedFile());
    }

    /** Der fertige, noch nicht gezeigte Dialog zu einer Frage. */
    public static FFileChooser bauen(Component besitzer, Anfrage a) {
        einrichten();
        FFileChooserBuilder b = a.art() == Art.SPEICHERN ? FFileChooser.save(besitzer) : FFileChooser.open(besitzer);
        b.title(a.titel()).remember(a.zweck());
        if (a.art() == Art.MEHRERE) {
            b.multiple();
        }
        if (a.vorschlag() != null && !a.vorschlag().isBlank()) {
            b.fileName(a.vorschlag());
        }
        for (FFileFilter f : a.filter()) {
            b.filter(f);
        }
        if (a.vorschau() != null) {
            b.preview(a.vorschau());
        }
        return b.build();
    }

    // ------------------------------------------------------------------ Einrichten

    /**
     * Gibt dem Dialog das Aussehen des Studios und seinen Speicher in der Ablage. Geschieht von selbst vor dem
     * ersten Dialog; wer die Ablage umlenkt (Prüfklassen), ruft danach {@link #zuruecksetzen()}.
     */
    public static synchronized void einrichten() {
        if (speicher != null) {
            return;
        }
        speicher = new Speicher(new Einstellungen(Ablage.datei(DATEI)));
        FFileChooser.setMemory(speicher);
        FFileChooser.setDefaultStyler(new Studiostil());
    }

    /** Vergisst Speicher und Stellvertreter; der nächste Dialog richtet sich neu ein (für Prüfklassen). */
    public static synchronized void zuruecksetzen() {
        speicher = null;
        waehler = null;
        FFileChooser.setMemory(null);
        FFileChooser.setDefaultStyler(null);
    }

    /** Setzt einen Stellvertreter für den Dialog; {@code null} stellt den Dialog wieder ein. */
    public static synchronized void waehlerSetzen(Waehler w) {
        waehler = w;
    }

    /** Der Ordner, den sich der Dialog für einen Zweck gemerkt hat, oder {@code null}. */
    public static File gemerkt(String zweck) {
        einrichten();
        String p = speicher.get(ORDNER + zweck);
        return p == null || p.isBlank() ? null : new File(p);
    }

    /**
     * Gibt einem Zweck einen Ordner mit, solange er noch keinen hat – für Stellen, die sich ihren Ordner bisher
     * selbst gemerkt haben.
     */
    public static void vorbelegen(String zweck, File ordner) {
        einrichten();
        if (ordner != null && ordner.isDirectory() && speicher.get(ORDNER + zweck) == null) {
            speicher.put(ORDNER + zweck, ordner.getAbsolutePath());
        }
    }

    // ------------------------------------------------------------------ Aussehen und Speicher

    /** Grund aus dem Thema des Studios, Knöpfe und Auswahl gefärbt wie in den übrigen Dialogen. */
    private static final class Studiostil extends FFileChooserStyler {

        @Override
        public void apply(FFileChooser fc) {
            paneColor = Look.grund();
            super.apply(fc);
            Faerber.faerbe(fc.getRootPane());
        }
    }

    /** Schreibt, was sich der Dialog merkt, in die Ablage – gleich, aber nur, wenn sich etwas geändert hat. */
    private static final class Speicher implements FFileChooserMemory {

        private final Einstellungen werte;
        private boolean gemeldet;

        Speicher(Einstellungen werte) {
            this.werte = werte;
        }

        @Override
        public String get(String key) {
            return werte.text(key, null);
        }

        @Override
        public void put(String key, String value) {
            if (Objects.equals(werte.text(key, null), value)) {
                return;
            }
            werte.setze(key, value);
            try {
                werte.speichern();
            } catch (IOException | RuntimeException x) {
                // der Dialog arbeitet weiter, er merkt sich nur nichts über das Ende des Programms hinaus
                if (!gemeldet) {
                    gemeldet = true;
                    Protokoll.warnung("Dateiauswahl: " + DATEI + " nicht schreibbar – " + Protokoll.kurz(x));
                }
            }
        }
    }
}
