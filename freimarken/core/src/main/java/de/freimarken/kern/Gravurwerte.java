package de.freimarken.kern;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Was die Gravur beim Schmied kostet [07.12.2026, E5] - {@code schmied.gravur} in der
 * {@code config.yml}.
 *
 * @param preis          Mark je Gravieren (dazu der Aufpreis der Farbe)
 * @param entfernenPreis Mark je Entfernen
 * @param hoechstlaenge  so viele Zeichen hat ein Text hoechstens
 * @param farben         Aufpreis in Mark je Farbe; eine Farbe, die fehlt, gibt es nicht
 */
public record Gravurwerte(long preis, long entfernenPreis, int hoechstlaenge,
                          Map<String, Long> farben) {

    /** Hoechster Betrag einer Zeile - wie bei der Verzierung. */
    public static final long HOECHSTER_BETRAG = 1_000_000_000L;
    /** Laenger passt kein Name sinnvoll in die Zeile ueber der Schnellleiste. */
    public static final int GROESSTE_LAENGE = 50;

    /** Die Vorgabe, wenn der Abschnitt fehlt. */
    public static final Gravurwerte VORGABE = new Gravurwerte(1_500L, 300L, 32, vorgabeFarben());

    public Gravurwerte {
        farben = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(farben));
    }

    private static Map<String, Long> vorgabeFarben() {
        Map<String, Long> f = new LinkedHashMap<>();
        f.put("white", 0L);
        f.put("gray", 0L);
        f.put("yellow", 0L);
        f.put("gold", 250L);
        f.put("aqua", 250L);
        f.put("green", 250L);
        f.put("red", 250L);
        f.put("light_purple", 500L);
        return f;
    }

    /** Der Preis des Gravierens in dieser Farbe, oder -1, wenn es die Farbe nicht gibt. */
    public long gravierPreis(String farbe) {
        Long aufpreis = farbe == null ? null : farben.get(farbe);
        return aufpreis == null ? -1L : preis + aufpreis;
    }
}
