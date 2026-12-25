package com.dan.mediadbstudio.betrachter.dokument;

import com.dan.mediadbstudio.betrachter.dokument.pdf.PdfDokument;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Was {@link Dokumentleser} aus einem Dokument liest: Art, Analyse der Engine (Zeichensatz,
 * BOM, Zeilenende, Befunde), der Text im gewählten Zeichensatz und – je nach Art – Tabelle,
 * XML-Baum oder das PDF. Nach {@code Dokumentdaten} aus ORD_Studio, ohne Verweise ins Archiv und ohne GPX.
 */
public final class Dokumentdaten {

    /** Ein Befund der Engine: Code, Stufe (OK, WARNUNG, FEHLER) und Text. */
    public record Befund(String code, String stufe, String text) {
    }

    final String name;
    final byte[] roh;
    final Dokumentart art;
    final Map<String, Object> engine;
    final List<Befund> befunde;
    final List<String> warnungen = new ArrayList<>();
    final Map<String, BufferedImage> bilder = new LinkedHashMap<>();
    /** Zeichensatz der Engine (oder vom Studio geraten, wenn die Engine keinen nennt). */
    String erkannt;
    boolean geraten;
    String gewaehlt;
    Klartext klartext;
    CsvDaten csv;
    XmlDokument xml;
    PdfDokument pdf;
    String htmlTitel;
    String htmlSprache;
    String rtfCodepage;
    List<String> rtfSchriften = new ArrayList<>();
    long ms;

    Dokumentdaten(String name, byte[] roh, Dokumentart art, Map<String, Object> engine, List<Befund> befunde) {
        this.name = name;
        this.roh = roh;
        this.art = art;
        this.engine = engine;
        this.befunde = befunde;
    }

    /** Der Dateiname, unter dem das Dokument gelesen wurde. */
    public String name() {
        return name;
    }

    public byte[] roh() {
        return roh;
    }

    public Dokumentart art() {
        return art;
    }

    /** Ein Wert der Engine, z. B. {@code format}, {@code zeichensatz}, {@code zeilenende}. */
    public Object engine(String schluessel) {
        return engine.get(schluessel);
    }

    public List<Befund> befunde() {
        return Collections.unmodifiableList(befunde);
    }

    /** Warnungen des Studios beim Lesen (XML nicht wohlgeformt, Querverweise fehlen …). */
    public List<String> warnungen() {
        return Collections.unmodifiableList(warnungen);
    }


    /** Bilder zu {@code src}-Werten – im MediaDB_Studio immer leer: HTML lädt nichts nach. */
    public Map<String, BufferedImage> bilder() {
        return Collections.unmodifiableMap(bilder);
    }

    public String erkannt() {
        return erkannt;
    }

    /** Der Zeichensatz, in dem der Text gerade dekodiert ist. */
    public String gewaehlt() {
        return gewaehlt;
    }

    public boolean bom() {
        return Boolean.TRUE.equals(engine.get("bom"));
    }

    public Klartext klartext() {
        return klartext;
    }

    /** Der Text (leer bei PDF). */
    public String text() {
        return klartext == null ? "" : klartext.text();
    }

    public CsvDaten csv() {
        return csv;
    }

    public XmlDokument xml() {
        return xml;
    }


    public PdfDokument pdf() {
        return pdf;
    }

    public String htmlTitel() {
        return htmlTitel;
    }

    /** {@code lang} des HTML-Elements oder {@code null}. */
    public String htmlSprache() {
        return htmlSprache;
    }

    /** Lesezeit in Millisekunden (Engine, Dekodieren, Zerlegen). */
    public long ms() {
        return ms;
    }
}
