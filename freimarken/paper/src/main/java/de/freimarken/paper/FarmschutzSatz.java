package de.freimarken.paper;

import java.util.Set;

/** Die Saetze des Farmschutz-Kerns [13.12.2026, R49 Bahn C] - Block farmschutz. */
enum FarmschutzSatz implements Satz {

    /** An den Toeter: zu wenig selbst genommen - {anteil} und {mindest} in Prozent. */
    KEIN_ERTRAG("farmschutz.kein-ertrag", Art.SATZ, "anteil", "mindest"),
    /** An die Spieler im Umkreis: ein Wesen ohne Spieler als Toeter gab nichts. */
    KEIN_ERTRAG_UMGEBUNG("farmschutz.kein-ertrag-umgebung", Art.SATZ),
    /** An den Toeter: ein Spawner-Wesen ausserhalb eines Farmgebiets gibt nichts. */
    SPAWNER_ERTRAG("farmschutz.spawner-ertrag", Art.SATZ),
    /** An den Toeter: zu weit vom Entstehungsort gestorben - {bloecke}. */
    HERKUNFT("farmschutz.herkunft", Art.SATZ, "bloecke"),
    /** An den Toeter: zu viele Tode derselben Art hier - {art}. */
    DICHTE("farmschutz.dichte", Art.SATZ, "art");

    private final String pfad;
    private final Art art;
    private final Set<String> platzhalter;

    FarmschutzSatz(String pfad, Art art, String... platzhalter) {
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
