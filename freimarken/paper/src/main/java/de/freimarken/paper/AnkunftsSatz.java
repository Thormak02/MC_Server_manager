package de.freimarken.paper;

import java.util.Set;

/** Die Saetze der Ankunftshaeuser [R61b]: Figur, Heimreise, zufaelliges Feld, "Weit hinaus". */
enum AnkunftsSatz implements Satz {

    /** Eingesetzt als {was}. */
    WORT_PARZELLE("ankunft.wort.parzelle", Art.WORT),
    WORT_INSEL("ankunft.wort.insel", Art.WORT),
    /** Der Name des Reiseziels in den Saetzen der Reise. */
    ZIEL("ankunft.ziel", Art.WORT, "was", "feld"),
    WEIT_ZIEL("ankunft.weit.ziel", Art.WORT),
    GESTOERT("ankunft.gestoert", Art.SATZ),
    /** /parzelle heim und /werder heim. */
    HEIM_KEINE("ankunft.heim.keine", Art.SATZ, "was"),
    HEIM_FREMD("ankunft.heim.fremd", Art.SATZ, "was", "feld"),
    /** /parzelle zufall und /werder zufall: erst die Frage, genommen wird mit dem Klick. */
    FRAGE_GRATIS("ankunft.frage.gratis", Art.SATZ, "was"),
    FRAGE_PREIS("ankunft.frage.preis", Art.SATZ, "was", "preis", "guthaben"),
    FRAGE_KLICK("ankunft.frage.klick", Art.SATZ),
    FRAGE_HOVER("ankunft.frage.hover", Art.SATZ),
    /** Kommt auch beim zweiten Klick auf dieselbe Frage. */
    VERALTET("ankunft.frage.veraltet", Art.SATZ),
    KEIN_FELD("ankunft.frage.kein-feld", Art.SATZ, "was"),
    /** /warp weit. */
    WEIT_NUR_HAUS("ankunft.weit.nur-haus", Art.SATZ),
    WEIT_WARTEN("ankunft.weit.warten", Art.SATZ, "sekunden"),
    WEIT_SUCHT("ankunft.weit.sucht", Art.SATZ),
    WEIT_NICHTS("ankunft.weit.nichts", Art.SATZ),
    /** DAS MENUE der Figur im Ankunftshaus. */
    M_KEINE_NAME("ankunft.menue.keine.name", Art.SATZ, "was"),
    M_KEINE_ERKLAERUNG("ankunft.menue.keine.erklaerung", Art.SATZ),
    M_HEIM_NAME("ankunft.menue.heim.name", Art.SATZ, "was", "feld"),
    M_HEIM_ERKLAERUNG("ankunft.menue.heim.erklaerung", Art.SATZ),
    M_LISTE_NAME("ankunft.menue.liste.name", Art.SATZ, "anzahl"),
    M_LISTE_ERKLAERUNG("ankunft.menue.liste.erklaerung", Art.SATZ),
    M_ZUFALL_NAME("ankunft.menue.zufall.name", Art.SATZ, "was"),
    M_ZUFALL_GRATIS("ankunft.menue.zufall.gratis", Art.SATZ),
    M_ZUFALL_PREIS("ankunft.menue.zufall.preis", Art.SATZ, "preis"),
    M_ZUFALL_GENUG("ankunft.menue.zufall.genug", Art.SATZ, "hoechste"),
    M_JA_NAME("ankunft.menue.ja.name", Art.SATZ),
    M_JA_GRATIS("ankunft.menue.ja.gratis", Art.SATZ),
    M_JA_PREIS("ankunft.menue.ja.preis", Art.SATZ, "preis"),
    M_SELBST_NAME("ankunft.menue.selbst.name", Art.SATZ),
    M_SELBST_ERKLAERUNG("ankunft.menue.selbst.erklaerung", Art.SATZ, "befehl"),
    M_WOLKE_NAME("ankunft.menue.wolke.name", Art.SATZ),
    M_STADT_NAME("ankunft.menue.stadt.name", Art.SATZ, "name"),
    M_STADT_ERKLAERUNG("ankunft.menue.stadt.erklaerung", Art.SATZ, "preis"),
    M_STAEDTE_NAME("ankunft.menue.staedte.name", Art.SATZ, "anzahl"),
    M_STAEDTE_ERKLAERUNG("ankunft.menue.staedte.erklaerung", Art.SATZ),
    M_GRUENDEN_NAME("ankunft.menue.gruenden.name", Art.SATZ),
    M_GRUENDEN_ERKLAERUNG("ankunft.menue.gruenden.erklaerung", Art.SATZ, "preis"),
    FENSTER_TITEL("ankunft.menue.gruenden.titel", Art.SATZ),
    FENSTER_FELD("ankunft.menue.gruenden.feld", Art.SATZ),
    M_WEIT_NAME("ankunft.menue.weit.name", Art.SATZ),
    M_WEIT_ERKLAERUNG("ankunft.menue.weit.erklaerung", Art.SATZ),
    M_ENDE_NAME("ankunft.menue.ende.name", Art.SATZ),
    M_ENDE_ERKLAERUNG("ankunft.menue.ende.erklaerung", Art.SATZ),
    M_ALTFURT_NAME("ankunft.menue.altfurt.name", Art.SATZ, "welt"),
    M_ALTFURT_ERKLAERUNG("ankunft.menue.altfurt.erklaerung", Art.SATZ);

    private final String pfad;
    private final Art art;
    private final Set<String> platzhalter;

    AnkunftsSatz(String pfad, Art art, String... platzhalter) {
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

    /** Jeder dieser Saetze ist eine Antwort oder steht an einem Knopf - keiner ist leer. */
    @Override
    public boolean darfLeerSein() {
        return false;
    }
}
