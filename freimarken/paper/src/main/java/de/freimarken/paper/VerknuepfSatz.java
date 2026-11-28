package de.freimarken.paper;

import java.util.Set;

/**
 * Die Saetze von {@code /verknuepfen} (Schritt 17, Plan 12b.2).
 *
 * <p><b>Der Code-Satz ist {@link Art#GEZAEHLT}</b> - nach der FRIST: "1 Minute" ist nicht
 * "10 Minuten", und die Frist ist einstellbar. Er traegt den Code, die Frist und die
 * Adresse der Seite; anklickbar macht ihn das Programm und nicht die Datei (siehe
 * {@link VerknuepfBefehle}).
 */
enum VerknuepfSatz implements Satz {

    /**
     * Der Code, die Frist und die Adresse.
     *
     * <p>{@code code} ist die Anzeigeform {@code XXXX-XXXX}. Die Zeile, in der er steht,
     * kopiert ihn beim Anklicken - ganz gleich, wohin der Betreiber ihn im Satz stellt.
     */
    CODE("verknuepfen.code", Art.GEZAEHLT, "code", "minuten", "adresse"),

    /**
     * Die Konsole bekommt keinen Code.
     *
     * <p>Nicht aus Prinzip: Ein Code verknuepft ein MINECRAFT-KONTO mit der Seite, und
     * die Konsole hat keines. Gelesen und nicht verborgen, wie bei
     * {@code MeldeSatz.NUR_SPIELER}.
     */
    NUR_SPIELER("verknuepfen.nur-spieler", Art.SATZ),

    /**
     * Die Ablage hat geworfen - es gibt keinen neuen Code, und der alte gilt weiter.
     *
     * <p>Der Satz sagt, dass der Spieler es erneut versuchen kann: Ein neuer Code ist ein
     * neuer Zufall.
     */
    GESTOERT("verknuepfen.gestoert", Art.SATZ);

    private final String pfad;
    private final Art art;
    private final Set<String> platzhalter;

    VerknuepfSatz(String pfad, Art art, String... platzhalter) {
        this.pfad = pfad;
        this.art = art;
        this.platzhalter = Set.of(platzhalter);
    }

    @Override
    public String pfad() {
        return pfad;
    }

    @Override
    public Art art() {
        return art;
    }

    @Override
    public Set<String> platzhalter() {
        return platzhalter;
    }

    @Override
    public boolean darfLeerSein() {
        return false;
    }
}
