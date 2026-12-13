package de.freimarken.paper;

import java.util.Set;

/**
 * Die Saetze der Hochwald-Sicherung [13.12.2026, V45] - Abschnitt {@code hochwald} der
 * Sprachdatei. Die Handbalken der Wache stehen in {@link WacheSatz}.
 */
enum HochwaldSatz implements Satz {

    // Was an dieser Stelle liegt (/hochwald).
    HIER_FREI("hochwald.hier.frei", Art.SATZ, "feld", "preis"),
    HIER_EIGENE("hochwald.hier.eigene", Art.SATZ, "feld"),
    HIER_FREMD("hochwald.hier.fremd", Art.SATZ, "feld", "besitzer"),
    HIER_ANKUNFT("hochwald.hier.ankunft", Art.SATZ, "abstand"),

    // Der Kauf (/hochwald sichern).
    GESICHERT("hochwald.gesichert", Art.SATZ, "feld", "preis"),
    ABSAGE_AUS("hochwald.absage.aus", Art.SATZ),
    ABSAGE_GENUG("hochwald.absage.genug", Art.SATZ, "hoechstzahl"),
    ABSAGE_STEUERSCHULD("hochwald.absage.steuerschuld", Art.SATZ),
    ABSAGE_FREMDER_BAU("hochwald.absage.fremder-bau", Art.SATZ),
    ABSAGE_ZU_WENIG("hochwald.absage.zu-wenig", Art.SATZ, "preis"),
    ABSAGE_UNGEWISS("hochwald.absage.ungewiss", Art.SATZ),
    ABSAGE_GESTOERT("hochwald.absage.gestoert", Art.SATZ),
    ABSAGE_FALSCHE_WELT("hochwald.absage.falsche-welt", Art.SATZ),
    ABSAGE_KEINE_WELT("hochwald.absage.keine-welt", Art.SATZ),

    // Die Liste (/hochwald liste).
    LISTE_KOPF("hochwald.liste.kopf", Art.SATZ, "anzahl", "preis"),
    LISTE_ZEILE("hochwald.liste.zeile", Art.SATZ, "feld"),
    LISTE_LEER("hochwald.liste.leer", Art.SATZ, "preis"),

    // Aufgeben (/hochwald aufgeben [bestaetigen]) - ohne Erstattung.
    AUFGEBEN_FRAGE("hochwald.aufgeben.frage", Art.SATZ, "feld"),
    AUFGEGEBEN("hochwald.aufgegeben", Art.SATZ, "feld"),
    AUFGEBEN_KEINE("hochwald.aufgeben.keine", Art.SATZ);

    private final String pfad;
    private final Art art;
    private final Set<String> platzhalter;

    HochwaldSatz(String pfad, Art art, String... platzhalter) {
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
