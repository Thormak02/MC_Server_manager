package de.freimarken.paper;

import java.util.Set;

/** Die Saetze von {@code /freimarken chronik}. */
enum ChronikSatz implements Satz {

    KOPF("chronik.kopf", Art.SATZ, "seite", "seiten"),
    ZEILE("chronik.zeile", Art.SATZ, "zeit", "art", "name", "nummer"),
    /** Unter der Liste, mit der Nummer der ersten Zeile. */
    FUSS("chronik.fuss", Art.SATZ, "nummer"),
    LEER("chronik.leer", Art.SATZ),
    ENTFERNT("chronik.entfernt", Art.SATZ, "nummer"),
    UNBEKANNT("chronik.unbekannt", Art.SATZ, "nummer"),
    GESTOERT("chronik.gestoert", Art.SATZ),

    STADT_GEGRUENDET("chronik.art.stadt-gegruendet", Art.WORT),
    STADT_AUFGELOEST("chronik.art.stadt-aufgeloest", Art.WORT),
    TERMIN("chronik.art.termin", Art.WORT),
    ANGELSIEGER("chronik.art.angelsieger", Art.WORT),
    ANGELREKORD("chronik.art.angelrekord", Art.WORT),
    INSELSPITZE("chronik.art.inselspitze", Art.WORT),
    /** Ein besiegter Miniboss [Y47]: {gegner} ist der Text aus gegner.yml chronik.name. */
    GEGNER_SIEG("chronik.art.gegner-sieg", Art.WORT, "gegner"),
    /** [R50 B50] Der Enderdrache zum ersten Mal besiegt - der Name ist der Bezwinger. */
    ERSTBEZWINGUNG("chronik.art.erstbezwingung", Art.WORT),

    ZEIT_MUSTER("chronik.zeit-muster", Art.MUSTER);

    private final String pfad;
    private final Art art;
    private final Set<String> platzhalter;

    ChronikSatz(String pfad, Art art, String... platzhalter) {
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
