package de.freimarken.kern;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

/**
 * Ein Wappen [08.12.2026, E6]: eine Grundfarbe und Zeichen aus Form und Farbe. Die
 * Reihenfolge ist die Ebene - ein spaeteres Zeichen liegt oben.
 *
 * <p>Zwei Wappen sind dasselbe Bild, wenn ihre {@link #normalform()} gleich ist; derselbe
 * Satz Zeichen in anderer Reihenfolge ist ein ANDERES Bild, denn oben liegt etwas anderes.
 * Der {@link #fingerabdruck()} ist der Riegel in der Ablage: dasselbe Bild traegt nur einer.
 *
 * @param grund   das Farbwort des Grundes, wie {@link Wappenfarbe}
 * @param zeichen die Zeichen von unten nach oben, hoechstens {@link #HOECHSTE_ZEICHEN}
 */
public record Wappen(String grund, List<Zeichen> zeichen) {

    /** Die harte Obergrenze der Ebenen - die einstellbare liegt darunter (Wappenwerte). */
    public static final int HOECHSTE_ZEICHEN = 16;

    /** Ein Zeichen: Form und Farbwort. */
    public record Zeichen(Bannerform form, String farbe) {

        public Zeichen {
            if (form == null) {
                throw new IllegalArgumentException("Ein Zeichen ohne Form");
            }
            farbe = Wappenfarbe.zu(farbe).map(Wappenfarbe.Farbe::name).orElseThrow(
                    () -> new IllegalArgumentException("Unbekannte Wappenfarbe"));
        }
    }

    public Wappen {
        grund = Wappenfarbe.zu(grund).map(Wappenfarbe.Farbe::name).orElseThrow(
                () -> new IllegalArgumentException("Unbekannte Grundfarbe"));
        if (zeichen == null || zeichen.size() > HOECHSTE_ZEICHEN) {
            throw new IllegalArgumentException("Ein Wappen traegt 0 bis " + HOECHSTE_ZEICHEN
                    + " Zeichen");
        }
        for (Zeichen eines : zeichen) {
            if (eines == null) {
                throw new IllegalArgumentException("Ein leeres Zeichen im Wappen");
            }
        }
        zeichen = List.copyOf(zeichen);
    }

    /** Ein Wappen nur mit Grund. */
    public static Wappen nurGrund(String grund) {
        return new Wappen(grund, List.of());
    }

    /** Dasselbe Wappen mit einem Zeichen obenauf. */
    public Wappen mitZeichen(Bannerform form, String farbe) {
        List<Zeichen> neu = new ArrayList<>(zeichen);
        neu.add(new Zeichen(form, farbe));
        return new Wappen(grund, neu);
    }

    /** Dasselbe Wappen ohne das oberste Zeichen - ohne Zeichen bleibt es, wie es ist. */
    public Wappen ohneLetztes() {
        if (zeichen.isEmpty()) {
            return this;
        }
        return new Wappen(grund, zeichen.subList(0, zeichen.size() - 1));
    }

    /** Dasselbe Wappen mit anderem Grund. */
    public Wappen mitGrund(String neuerGrund) {
        return new Wappen(neuerGrund, zeichen);
    }

    /** Die Zeichen als Text {@code kreuz:yellow,rand:black} - leer ohne Zeichen. */
    public String zeichentext() {
        List<String> teile = new ArrayList<>();
        for (Zeichen eines : zeichen) {
            teile.add(eines.form().schluessel() + ":" + eines.farbe());
        }
        return String.join(",", teile);
    }

    /** Die Normalform {@code grund|kreuz:yellow,rand:black} - EIN Bild, EIN Text. */
    public String normalform() {
        return grund + "|" + zeichentext();
    }

    /** SHA-256 der Normalform, 64 Hexzeichen klein. */
    public String fingerabdruck() {
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(sha.digest(
                    normalform().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException fehler) {
            throw new IllegalStateException("Diese Java-Laufzeit kennt kein SHA-256", fehler);
        }
    }

    /** Wie viele Ebenen ueber {@code gewoehnlichBis} liegen - die Prunkebenen, nie negativ. */
    public int prunkEbenen(int gewoehnlichBis) {
        return Math.max(0, zeichen.size() - gewoehnlichBis);
    }

    /**
     * Das Wappen aus seinem gespeicherten Text zurueck - leer, wenn der Text kein Wappen
     * ist (eine Form oder Farbe, die es nicht mehr gibt).
     */
    public static Optional<Wappen> aus(String grund, String zeichentext) {
        try {
            List<Zeichen> liste = new ArrayList<>();
            if (zeichentext != null && !zeichentext.isBlank()) {
                for (String teil : zeichentext.split(",")) {
                    String[] paar = teil.split(":", 2);
                    if (paar.length != 2) {
                        return Optional.empty();
                    }
                    Optional<Bannerform> form = Bannerform.ausSchluessel(paar[0]);
                    if (form.isEmpty()) {
                        return Optional.empty();
                    }
                    liste.add(new Zeichen(form.get(), paar[1]));
                }
            }
            return Optional.of(new Wappen(grund, liste));
        } catch (IllegalArgumentException unbrauchbar) {
            return Optional.empty();
        }
    }

    /** Das Bild als PNG - {@code 20 * groesse} mal {@code 40 * groesse}, wie ein Stadtbanner. */
    public byte[] png(int groesse) {
        List<Kosmetikposten.Zeichen> liste = new ArrayList<>();
        for (Zeichen eines : zeichen) {
            liste.add(new Kosmetikposten.Zeichen(eines.form(), hex(eines.farbe())));
        }
        return Bannerbild.png(Bannerbild.bild(hex(grund), liste, groesse));
    }

    private static String hex(String farbe) {
        return Wappenfarbe.zu(farbe).orElseThrow().hex();
    }
}
