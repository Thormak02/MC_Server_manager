package de.freimarken.paper;

import de.freimarken.kern.Fehlerstand;
import java.util.Set;

/** Die Saetze von {@code /bugreport} [27.12.2026]. */
enum FehlerSatz implements Satz {

    ANGELEGT("bugreport.angelegt", Art.SATZ, "nummer"),
    HILFE("bugreport.hilfe", Art.SATZ),
    ABKLINGZEIT("bugreport.abklingzeit", Art.GEZAEHLT, "sekunden"),
    ZU_VIELE_OFFENE("bugreport.zu-viele-offene", Art.GEZAEHLT, "grenze"),
    TEXT_UNBRAUCHBAR("bugreport.text-unbrauchbar", Art.SATZ, "mindestens", "hoechstens"),
    NUR_SPIELER("bugreport.nur-spieler", Art.SATZ),
    GESTOERT("bugreport.gestoert", Art.SATZ),
    /** An das anwesende Team; leer heisst keine Ansage. */
    ANSAGE("bugreport.ansage", Art.SATZ, true, "nummer", "melder", "text"),
    LISTE_KOPF("bugreport.liste.kopf", Art.SATZ),
    LISTE_ZEILE("bugreport.liste.zeile", Art.SATZ, "nummer", "stand", "text"),
    /** Die Neuigkeit an den Spieler, je Ausgang ein Satz. */
    NEU_IN_ARBEIT("bugreport.neu.in-arbeit", Art.SATZ, "nummer"),
    NEU_BEHOBEN("bugreport.neu.behoben", Art.SATZ, "nummer"),
    NEU_KEIN_FEHLER("bugreport.neu.kein-fehler", Art.SATZ, "nummer"),
    NEU_ANTWORT("bugreport.neu.antwort", Art.SATZ, "antwort"),
    STAND_OFFEN("bugreport.stand.offen", Art.WORT),
    STAND_IN_ARBEIT("bugreport.stand.in-arbeit", Art.WORT),
    STAND_BEHOBEN("bugreport.stand.behoben", Art.WORT),
    STAND_KEIN_FEHLER("bugreport.stand.kein-fehler", Art.WORT);

    private final String pfad;
    private final Art art;
    private final boolean leerErlaubt;
    private final Set<String> platzhalter;

    FehlerSatz(String pfad, Art art, String... platzhalter) {
        this(pfad, art, false, platzhalter);
    }

    FehlerSatz(String pfad, Art art, boolean leerErlaubt, String... platzhalter) {
        this.pfad = pfad;
        this.art = art;
        this.leerErlaubt = leerErlaubt;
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
        return leerErlaubt;
    }

    /** Das Wort fuer einen Stand, wie es in der Liste steht. */
    static Satz standwort(Fehlerstand stand) {
        return switch (stand) {
            case OFFEN -> STAND_OFFEN;
            case IN_ARBEIT -> STAND_IN_ARBEIT;
            case BEHOBEN -> STAND_BEHOBEN;
            case KEIN_FEHLER -> STAND_KEIN_FEHLER;
        };
    }
}
