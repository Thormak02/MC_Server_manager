package de.freimarken.paper;

import de.freimarken.kern.Verknuepfwerte;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Was an {@code /hilfe} und {@code /wiki} einstellbar ist [10.12.2026, F32] - der Abschnitt
 * {@code hilfe:} der {@code config.yml}.
 *
 * <p><b>Ein Thema ist ein Schluessel und zugleich der Name einer Wiki-Seite</b>: Aus
 * {@code geld} wird die Adresse {@code <wiki-adresse>/geld}. Darum gilt fuer den
 * Schluessel dieselbe Regel wie auf der Spielerseite fuer den Seitennamen
 * ({@code spielerseite/wikitexte.py}, {@code MUSTER_NAME}) - und eine Adresse entsteht
 * NUR aus einem Schluessel dieser Tabelle, nie aus einer Eingabe.
 *
 * @param wikiAdresse  die Adresse der Wiki-Uebersicht, ohne Schraegstrich am Ende
 * @param helpUmlenken ob {@code /help} auf {@code /hilfe} umgelenkt wird
 * @param themen       je Thema die Befehle, die {@code /hilfe <thema>} anbietet - in der
 *                     Reihenfolge der Datei
 */
record Hilfewerte(String wikiAdresse, boolean helpUmlenken, Map<String, List<String>> themen) {

    /** Das Muster eines Themas - dasselbe wie der Seitenname der Spielerseite. */
    static final Pattern THEMA = Pattern.compile("[a-z0-9][a-z0-9-]{0,63}");

    /**
     * Der Name, den kein Thema tragen darf: Er ist der Zweig {@code /hilfe befehle} mit der
     * ganzen Befehlsliste, und ein Literal verdeckt in Brigadier sein Geschwisterargument.
     */
    static final String BEFEHLE = "befehle";

    /** Die meisten Themen - die Uebersicht ist eine Chatseite und keine Wand. */
    static final int HOECHSTENS_THEMEN = 15;

    /** Die meisten Befehle je Thema - das Thema soll knapp bleiben. */
    static final int HOECHSTENS_BEFEHLE = 4;

    /** Die ausgelieferte Adresse des Spieler-Wikis. */
    static final String VORGABE_ADRESSE =
            "https://die-freimarken.mc.friedrich-dietrich.de/wiki";

    /**
     * Die Vorgabe des Programms: das Wiki, die Umlenkung an, KEINE Themen.
     *
     * <p>Die Themen stehen nur in der Datei - eine zweite Liste hier liefe mit ihr
     * auseinander. Fehlt der Abschnitt, zeigt {@code /hilfe} den Link ins Wiki und den
     * Weg zur Befehlsliste, und der Startbericht sagt es.
     */
    static final Hilfewerte VORGABE = new Hilfewerte(VORGABE_ADRESSE, true, Map.of());

    Hilfewerte {
        if (!Verknuepfwerte.brauchbareAdresse(wikiAdresse)) {
            throw new IllegalArgumentException("Die Adresse des Wikis muss mit http:// oder"
                    + " https:// beginnen, ohne Leerraum, hoechstens "
                    + Verknuepfwerte.LAENGSTE_ADRESSE + " Zeichen.");
        }
        wikiAdresse = ohneSchraegstrich(wikiAdresse);
        Map<String, List<String>> kopie = new LinkedHashMap<>();
        for (Map.Entry<String, List<String>> eintrag : themen.entrySet()) {
            if (!brauchbaresThema(eintrag.getKey())) {
                throw new IllegalArgumentException(eintrag.getKey() + " ist kein Thema");
            }
            kopie.put(eintrag.getKey(), List.copyOf(eintrag.getValue()));
        }
        // LinkedHashMap und nicht Map.copyOf: Die Reihenfolge der Datei ist die der
        // Uebersicht, und Map.copyOf kennt keine.
        themen = Collections.unmodifiableMap(kopie);
    }

    /** Ob aus diesem Text ein Thema werden kann - fuer den Leser UND die Sprachfamilie. */
    static boolean brauchbaresThema(String text) {
        return text != null && THEMA.matcher(text).matches() && !BEFEHLE.equals(text);
    }

    /** Die Themen in der Reihenfolge der Datei. */
    List<String> themenliste() {
        return List.copyOf(new ArrayList<>(themen.keySet()));
    }

    /** Ob es dieses Thema gibt - die EINZIGE Tuer zu {@link #seite}. */
    boolean kennt(String thema) {
        return thema != null && themen.containsKey(thema);
    }

    /**
     * Die Adresse der Wiki-Seite zu einem BEKANNTEN Thema.
     *
     * <p>Wirft bei einem unbekannten: Eine Adresse aus einer Eingabe waere ein Link, den
     * ein Spieler einem anderen in den Chat legt.
     */
    String seite(String thema) {
        if (!kennt(thema)) {
            throw new IllegalArgumentException("Kein Thema: " + thema);
        }
        return wikiAdresse + "/" + thema;
    }

    private static String ohneSchraegstrich(String adresse) {
        String rein = adresse;
        while (rein.endsWith("/") && rein.length() > "https://".length()) {
            rein = rein.substring(0, rein.length() - 1);
        }
        return rein;
    }
}
