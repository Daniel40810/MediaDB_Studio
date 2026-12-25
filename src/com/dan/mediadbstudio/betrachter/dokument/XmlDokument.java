package com.dan.mediadbstudio.betrachter.dokument;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.xml.XMLConstants;
import javax.xml.parsers.SAXParser;
import javax.xml.parsers.SAXParserFactory;
import org.xml.sax.Attributes;
import org.xml.sax.InputSource;
import org.xml.sax.Locator;
import org.xml.sax.SAXParseException;
import org.xml.sax.helpers.DefaultHandler;

/**
 * Ein XML-Dokument als Baum (Entscheidung C1-9 A): Elemente mit Attributen, Text und der Zeile,
 * in der sie beginnen. Ist es nicht wohlgeformt (F19), bleibt der Baum bis zur Fehlerstelle
 * stehen und die Stelle (Zeile, Spalte, Meldung) wird gemerkt. DTDs und externe Entitäten
 * werden nicht geladen.
 */
public final class XmlDokument {

    /** Ein Element. */
    public static final class Knoten {
        private final String name;
        private final Map<String, String> attribute;
        private final StringBuilder text = new StringBuilder();
        private final List<Knoten> kinder = new ArrayList<>();
        private final Knoten eltern;
        private final int zeile;
        private final int spalte;

        Knoten(String name, Map<String, String> attribute, Knoten eltern, int zeile, int spalte) {
            this.name = name;
            this.attribute = attribute;
            this.eltern = eltern;
            this.zeile = zeile;
            this.spalte = spalte;
        }

        public String name() {
            return name;
        }

        /** Name ohne Vorsilbe. */
        public String lokal() {
            int i = name.indexOf(':');
            return i < 0 ? name : name.substring(i + 1);
        }

        public Map<String, String> attribute() {
            return Collections.unmodifiableMap(attribute);
        }

        public String attribut(String n) {
            return attribute.get(n);
        }

        /** Text direkt im Element, ohne Leerraum an den Rändern; {@code null} ohne. */
        public String text() {
            String t = text.toString().strip();
            return t.isEmpty() ? null : t;
        }

        public List<Knoten> kinder() {
            return Collections.unmodifiableList(kinder);
        }

        public Knoten eltern() {
            return eltern;
        }

        /** Zeile des Start-Tags (ab 1). */
        public int zeile() {
            return zeile;
        }

        public int spalte() {
            return spalte;
        }

        /** Erstes Kind mit diesem lokalen Namen oder {@code null}. */
        public Knoten kind(String lokal) {
            for (Knoten k : kinder) {
                if (k.lokal().equals(lokal)) {
                    return k;
                }
            }
            return null;
        }

        /** Text des ersten Kinds mit diesem lokalen Namen. */
        public String kindText(String lokal) {
            Knoten k = kind(lokal);
            return k == null ? null : k.text();
        }

        /** Alle Nachfahren mit diesem lokalen Namen, in Dokumentreihenfolge. */
        public List<Knoten> alle(String lokal) {
            List<Knoten> l = new ArrayList<>();
            sammeln(this, lokal, l);
            return l;
        }

        private static void sammeln(Knoten k, String lokal, List<Knoten> l) {
            for (Knoten c : k.kinder) {
                if (c.lokal().equals(lokal)) {
                    l.add(c);
                }
                sammeln(c, lokal, l);
            }
        }

        /** Was die Suche durchsucht: Name, Attribute, Text. */
        public String suchtext() {
            StringBuilder sb = new StringBuilder(name);
            for (Map.Entry<String, String> a : attribute.entrySet()) {
                sb.append(' ').append(a.getKey()).append('=').append(a.getValue());
            }
            if (text() != null) {
                sb.append(' ').append(text());
            }
            return sb.toString();
        }

        @Override
        public String toString() {
            return "<" + name + "> Zeile " + zeile;
        }
    }

    private Knoten wurzel;
    private int elemente;
    private int attribute;
    private int tiefe;
    private final Set<String> namensraeume = new LinkedHashSet<>();
    private String fehler;
    private int fehlerZeile;
    private int fehlerSpalte;

    private XmlDokument() {
    }

    /** Liest den Text (schon dekodiert; die Kodierungsangabe im Kopf zählt dann nicht). */
    public static XmlDokument lesen(String text) {
        XmlDokument x = new XmlDokument();
        try {
            SAXParserFactory f = SAXParserFactory.newInstance();
            f.setNamespaceAware(true);
            f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            sicher(f, "http://xml.org/sax/features/external-general-entities", false);
            sicher(f, "http://xml.org/sax/features/external-parameter-entities", false);
            sicher(f, "http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
            SAXParser p = f.newSAXParser();
            String t = text.startsWith("\uFEFF") ? text.substring(1) : text;
            p.parse(new InputSource(new StringReader(t)), x.new Leser());
        } catch (SAXParseException e) {
            x.fehler = e.getMessage();
            x.fehlerZeile = e.getLineNumber();
            x.fehlerSpalte = e.getColumnNumber();
        } catch (Exception e) {
            x.fehler = e.getMessage() == null ? e.toString() : e.getMessage();
        }
        return x;
    }

    private static void sicher(SAXParserFactory f, String merkmal, boolean an) {
        try {
            f.setFeature(merkmal, an);
        } catch (Exception e) {
            // Parser kennt das Merkmal nicht
        }
    }

    private final class Leser extends DefaultHandler {
        private Locator ort;
        private Knoten aktuell;
        private int stufe;

        @Override
        public void setDocumentLocator(Locator l) {
            ort = l;
        }

        @Override
        public void startPrefixMapping(String prefix, String uri) {
            namensraeume.add((prefix == null || prefix.isEmpty() ? "" : prefix + " = ") + uri);
        }

        @Override
        public void startElement(String uri, String lokal, String qname, Attributes a) {
            Map<String, String> m = new LinkedHashMap<>();
            for (int i = 0; i < a.getLength(); i++) {
                m.put(a.getQName(i), a.getValue(i));
            }
            Knoten k = new Knoten(qname, m, aktuell, ort == null ? 0 : ort.getLineNumber(),
                    ort == null ? 0 : ort.getColumnNumber());
            if (aktuell == null) {
                wurzel = k;
            } else {
                aktuell.kinder.add(k);
            }
            aktuell = k;
            elemente++;
            attribute += m.size();
            stufe++;
            tiefe = Math.max(tiefe, stufe);
        }

        @Override
        public void endElement(String uri, String lokal, String qname) {
            if (aktuell != null) {
                aktuell = aktuell.eltern;
            }
            stufe--;
        }

        @Override
        public void characters(char[] ch, int start, int laenge) {
            if (aktuell != null) {
                aktuell.text.append(ch, start, laenge);
            }
        }
    }

    // ------------------------------------------------------------------ Zugriff

    /** Das Wurzelelement oder {@code null}. */
    public Knoten wurzel() {
        return wurzel;
    }

    public boolean wohlgeformt() {
        return fehler == null;
    }

    /** Meldung des Parsers oder {@code null}. */
    public String fehler() {
        return fehler;
    }

    public int fehlerZeile() {
        return fehlerZeile;
    }

    public int fehlerSpalte() {
        return fehlerSpalte;
    }

    /** „Zeile 352, Spalte 3: …“. */
    public String fehlerText() {
        if (fehler == null) {
            return null;
        }
        return (fehlerZeile > 0 ? "Zeile " + fehlerZeile + ", Spalte " + fehlerSpalte + ": " : "") + fehler;
    }

    public int elemente() {
        return elemente;
    }

    public int attribute() {
        return attribute;
    }

    public int tiefe() {
        return tiefe;
    }

    public Set<String> namensraeume() {
        return Collections.unmodifiableSet(namensraeume);
    }

    /** Alle Elemente in Dokumentreihenfolge. */
    public List<Knoten> alle() {
        List<Knoten> l = new ArrayList<>();
        if (wurzel != null) {
            l.add(wurzel);
            flach(wurzel, l);
        }
        return l;
    }

    private static void flach(Knoten k, List<Knoten> l) {
        for (Knoten c : k.kinder) {
            l.add(c);
            flach(c, l);
        }
    }
}
