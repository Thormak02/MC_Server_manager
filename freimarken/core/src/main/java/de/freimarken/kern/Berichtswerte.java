package de.freimarken.kern;

import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Was am Wirtschaftsbericht einstellbar ist - der Abschnitt {@code bericht:} der
 * {@code config.yml}.
 *
 * @param mindestensKonten wie viele Konten eine Zahl im Bericht mindestens zusammenfasst, und
 *                         wie viele Haendler ein Preis
 * @param warenkorb        Gegenstand auf Anzeigename, in der Reihenfolge der Datei; leer heisst
 *                         keine Preise
 */
public record Berichtswerte(int mindestensKonten, Map<String, String> warenkorb) {

    public static final String PFAD_MINDESTENS_KONTEN = "bericht.mindestens-konten";
    public static final String PFAD_WARENKORB = "bericht.warenkorb";

    /** Zugleich das Wenigste: Bei zwei Konten rechnet jeder der beiden das andere aus. */
    public static final int VORGABE_MINDESTENS_KONTEN = 3;

    /** So breit ist die Spalte {@code wirtschaft_preis.ware}. */
    public static final int LAENGSTER_WARENNAME = 48;

    private static final Pattern GEGENSTAND = Pattern.compile("[a-z0-9_]+");

    public static final Berichtswerte VORGABE =
            new Berichtswerte(VORGABE_MINDESTENS_KONTEN, vorgabeWarenkorb());

    public Berichtswerte {
        if (mindestensKonten < VORGABE_MINDESTENS_KONTEN) {
            throw new IllegalArgumentException(PFAD_MINDESTENS_KONTEN + " ist "
                    + mindestensKonten + ", erlaubt ist mindestens " + VORGABE_MINDESTENS_KONTEN
                    + ". Sonst liesse sich aus dem Bericht ein einzelnes Konto ablesen.");
        }
        if (warenkorb == null) {
            throw new IllegalArgumentException(PFAD_WARENKORB + " darf leer sein, aber nicht"
                    + " fehlen");
        }
        Map<String, String> kopie = new LinkedHashMap<>();
        Set<String> namen = new HashSet<>();
        warenkorb.forEach((gegenstand, name) -> {
            if (gegenstand == null || !GEGENSTAND.matcher(gegenstand).matches()) {
                throw new IllegalArgumentException("\"" + gegenstand + "\" in " + PFAD_WARENKORB
                        + " ist kein Gegenstand - schreib ihn klein und ohne Namensraum, zum"
                        + " Beispiel iron_ingot");
            }
            if (name == null || name.isBlank() || name.trim().length() > LAENGSTER_WARENNAME) {
                throw new IllegalArgumentException("Der Name von " + gegenstand + " in "
                        + PFAD_WARENKORB + " braucht 1 bis " + LAENGSTER_WARENNAME + " Zeichen");
            }
            // Unter diesem Namen steht der Preis in der Datenbank, und dort zaehlt Gross und
            // Klein gleich.
            if (!namen.add(name.trim().toLowerCase(Locale.ROOT))) {
                throw new IllegalArgumentException("Der Name \"" + name.trim() + "\" steht in "
                        + PFAD_WARENKORB + " zweimal");
            }
            kopie.put(gegenstand, name.trim());
        });
        warenkorb = Collections.unmodifiableMap(kopie);
    }

    private static Map<String, String> vorgabeWarenkorb() {
        Map<String, String> korb = new LinkedHashMap<>();
        korb.put("diamond", "Diamant");
        korb.put("iron_ingot", "Eisenbarren");
        korb.put("gold_ingot", "Goldbarren");
        korb.put("oak_log", "Eichenstamm");
        korb.put("stone", "Stein");
        korb.put("wheat", "Weizen");
        return korb;
    }
}
