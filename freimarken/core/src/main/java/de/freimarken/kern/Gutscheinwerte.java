package de.freimarken.kern;

import java.util.ArrayList;
import java.util.List;

/**
 * Was an der Gutscheinwache einstellbar ist (Plan 12b.7) - der Abschnitt
 * {@code gutschein:} der {@code config.yml}.
 *
 * <p><b>Ein Wert: welche Befehle keinen Gutscheincode tragen duerfen.</b> Die Wache faengt
 * einen Code im Chat ab (Entscheidung des Betreibers vom 01.12.2026). Ohne diese Liste
 * war sie ueber einen Befehl zu umgehen, den jeder Server hat: {@code /me CODE} loest kein
 * Chatereignis aus, Vanilla sendet die Zeile an alle Spieler und schreibt sie roh ins
 * Protokoll (Gutachten g4, Fund 1).
 *
 * <p><b>Nur Befehle, die an MEHRERE Spieler senden.</b> {@code /msg}, {@code /tell} und
 * {@code /w} an EINEN Empfaenger stehen mit Absicht nicht in der Vorgabe: Einen Code
 * privat weiterzugeben ist erlaubt, und die Zeile im Protokoll schwaerzt der
 * Befehlsfilter ({@link Befehlszeile}, Regel 2).
 *
 * <p><b>Nie in der Liste: der Befehl zum Einloesen</b> ({@link #EINLOESEBEFEHL}), in
 * keiner Schreibung und mit keinem Namensraum. Bewacht, braeche die Wache jedes
 * {@code /gutschein CODE} ab, und kein Code liesse sich mehr einloesen (Gutachten j1,
 * Fund 3).
 *
 * <p>Neuladbar, weil ein Nachbarplugin mit eigenem Rundruf mitten im Betrieb dazukommt -
 * und ein Code, der ueber ihn hinausgeht, nicht bis zum naechsten Neustart warten soll.
 *
 * @param wacheBefehle die Namen, ohne Schraegstrich und Namensraum, klein
 */
public record Gutscheinwerte(List<String> wacheBefehle) {

    /** Welche Befehle keinen Gutscheincode tragen duerfen. */
    public static final String PFAD_WACHE_BEFEHLE = "gutschein.wache-befehle";

    /**
     * Der Name des Befehls zum Einloesen - {@code GutscheinBefehle} meldet ihn unter genau
     * diesem Namen an.
     *
     * <p>Er steht HIER und nicht dort, weil diese Liste ihn kennen muss und der Kern das
     * Plugin nicht kennt. EINE Quelle fuer beide: Hiesse der Befehl eines Tages anders,
     * schuetzte eine zweite Schreibweise den falschen Namen.
     */
    public static final String EINLOESEBEFEHL = "gutschein";

    /**
     * Die Befehle, die die Wache ab Werk bewacht - Vanilla und Paper.
     *
     * <p>{@code me} und {@code say} senden an alle, {@code teammsg} und {@code tm} an das
     * ganze Team. Dieselben vier stehen auch in {@link Strafwerte#VORGABE_STUMM_SPERRT} -
     * dort zaehlen sie als Sprechen, hier als Senden an viele. Was ein Nachbarplugin
     * mitbringt, traegt der Betreiber nach.
     */
    public static final List<String> VORGABE_WACHE_BEFEHLE =
            List.of("me", "say", "teammsg", "tm");

    /** Die Vorgabe des Programms. */
    public static final Gutscheinwerte VORGABE = new Gutscheinwerte(VORGABE_WACHE_BEFEHLE);

    public Gutscheinwerte {
        if (wacheBefehle == null) {
            throw new IllegalArgumentException("Die Liste der bewachten Befehle darf"
                    + " leer sein, aber nicht fehlen - eine fehlende Liste waere eine"
                    + " Wache, die /me nicht kennt");
        }
        List<String> namen = new ArrayList<>();
        for (String name : wacheBefehle) {
            if (name == null || name.isBlank()) {
                throw new IllegalArgumentException("Ein leerer Befehlsname in "
                        + PFAD_WACHE_BEFEHLE + ". Er wuerde auf JEDEN Befehl passen oder"
                        + " auf keinen - beides ist kein Zustand");
            }
            String rein = Befehlsname.ausEintrag(name);
            if (rein.isEmpty()) {
                throw new IllegalArgumentException("Der Befehlsname \"" + name + "\" in "
                        + PFAD_WACHE_BEFEHLE + " besteht nur aus Schraegstrichen und"
                        + " Namensraum. Bewacht wird der BEFEHL, nicht der Namensraum -"
                        + " schreib \"me\" und nicht \"minecraft:\".");
            }
            if (rein.equals(EINLOESEBEFEHL)) {
                throw new IllegalArgumentException("Der Befehlsname \"" + name + "\" in "
                        + PFAD_WACHE_BEFEHLE + " ist /" + EINLOESEBEFEHL + ", der Befehl zum"
                        + " Einloesen. Bewacht, braeche die Wache jedes Einloesen ab, und"
                        + " kein Code liesse sich mehr einloesen.");
            }
            if (!namen.contains(rein)) {
                namen.add(rein);
            }
        }
        wacheBefehle = List.copyOf(namen);
    }

    /**
     * Ob die Wache diesen getippten Befehl bewacht - verglichen wird das erste Wort ohne
     * Schraegstrich und ohne Namensraum: {@code /minecraft:ME hallo} ist {@code me}.
     */
    public boolean bewachtBefehl(String getippt) {
        String rein = Befehlsname.ausGetippt(getippt);
        return !rein.isEmpty() && wacheBefehle.contains(rein);
    }

    /**
     * Was an diesen Werten auffaellt, ohne dass es ein Fehler waere.
     *
     * <p>Ein Bericht und keine Klage - dieselbe Linie wie bei {@link Strafwerte}.
     */
    public List<String> ungereimtheiten() {
        List<String> saetze = new ArrayList<>();
        if (wacheBefehle.isEmpty()) {
            saetze.add(PFAD_WACHE_BEFEHLE + " ist leer - ein Gutscheincode in /me oder /say"
                    + " geht dann an alle Spieler und roh ins Protokoll. Den Chat bewacht"
                    + " die Wache weiter.");
        }
        return List.copyOf(saetze);
    }

    /** Dieselben Werte mit anderer Liste - fuer das Neuladen und fuer Proben. */
    public Gutscheinwerte mitWacheBefehle(List<String> namen) {
        return new Gutscheinwerte(namen);
    }
}
