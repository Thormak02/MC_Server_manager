package de.freimarken.paper;

import java.util.Set;

/** Die Saetze des Kalenders ({@code /termine}, Plan 15). */
enum TerminSatz implements Satz {

    KOPF("termine.kopf", Art.SATZ),
    LEER("termine.leer", Art.SATZ),
    ZEILE("termine.zeile", Art.SATZ, "nummer", "zeit", "titel"),
    ZEILE_ABGESAGT("termine.zeile-abgesagt", Art.SATZ, "nummer", "zeit", "titel"),
    /** Unter der Liste, mit der Nummer des ersten Termins, der nicht der Wettbewerb ist. */
    FUSS("termine.fuss", Art.SATZ, "nummer"),

    ZEIGEN_KOPF("termine.zeigen.kopf", Art.SATZ, "nummer", "zeit", "bis", "titel"),
    ZEIGEN_TEXT("termine.zeigen.text", Art.SATZ, "text"),
    ZEIGEN_DABEI("termine.zeigen.dabei", Art.GEZAEHLT, "anzahl"),
    ZEIGEN_PREIS("termine.zeigen.preis", Art.SATZ, "spieler", "preis"),

    DABEI("termine.dabei", Art.SATZ, "zeit", "titel"),
    SCHON_DABEI("termine.schon-dabei", Art.SATZ, "zeit", "titel"),
    DOCH_NICHT("termine.doch-nicht", Art.SATZ, "titel"),
    NUR_SPIELER("termine.nur-spieler", Art.SATZ),
    /** Fuer jeden Befehl an der Zeile des Angelwettbewerbs. */
    DABEI_WETTBEWERB("termine.dabei-wettbewerb", Art.SATZ),

    /** Die drei Hinweise liest, wer einen Befehl nicht zu Ende tippt - je Recht einer. */
    LEITEN_HINWEIS("termine.leiten.hinweis", Art.SATZ),
    PREIS_HINWEIS("termine.preis.hinweis", Art.SATZ),
    ENTFERNEN_HINWEIS("termine.leiten.entfernen-hinweis", Art.SATZ),
    ANGELEGT("termine.leiten.angelegt", Art.SATZ, "nummer", "zeit", "bis", "titel"),
    GEAENDERT("termine.leiten.geaendert", Art.SATZ, "nummer", "zeit", "bis", "titel"),
    /** Auch fuer jeden weiteren Versuch an einem abgesagten Termin. */
    ABGESAGT("termine.leiten.abgesagt", Art.SATZ, "nummer", "zeit", "titel"),
    ENTFERNT("termine.leiten.entfernt", Art.SATZ, "nummer"),
    ANGABE_TAG("termine.leiten.angabe-tag", Art.SATZ),
    ANGABE_UHRZEIT("termine.leiten.angabe-uhrzeit", Art.SATZ),
    VERGANGEN("termine.leiten.vergangen", Art.SATZ),
    ZU_WEIT("termine.leiten.zu-weit", Art.SATZ),
    OHNE_TITEL("termine.leiten.ohne-titel", Art.SATZ),
    TEXT_UNBRAUCHBAR("termine.leiten.text-unbrauchbar", Art.SATZ,
            "titellaenge", "textlaenge"),
    DAUER_UNBRAUCHBAR("termine.leiten.dauer-unbrauchbar", Art.SATZ),
    ZU_VIELE("termine.leiten.zu-viele", Art.GEZAEHLT, "grenze"),

    UNBEKANNT("termine.unbekannt", Art.SATZ, "nummer"),
    SCHON_BEGONNEN("termine.schon-begonnen", Art.SATZ, "nummer"),
    VORBEI("termine.vorbei", Art.SATZ, "nummer"),
    GESTOERT("termine.gestoert", Art.SATZ),

    /** An alle. */
    ANSAGE("termine.ansage.vorher", Art.GEZAEHLT, "minuten", "nummer", "titel"),
    /** An alle, zum Beginn - "in 0 Minuten" waere falsch. */
    ANSAGE_BEGINN("termine.ansage.beginn", Art.SATZ, "nummer", "titel"),
    BEITRITT("termine.ansage.beitritt", Art.SATZ, Satz.LEER_ERLAUBT,
            "nummer", "zeit", "titel"),

    /** An alle. Auch die Antwort an den, der den Preis vergibt. */
    PREIS_ANSAGE("termine.preis.ansage", Art.SATZ, "spieler", "preis", "titel"),
    PREIS_AUS("termine.preis.aus", Art.SATZ),
    PREIS_SELBST("termine.preis.selbst", Art.SATZ),
    PREIS_WER("termine.preis.wer", Art.SATZ, "name"),
    PREIS_FRIST("termine.preis.frist", Art.SATZ),
    PREIS_DECKEL("termine.preis.deckel", Art.SATZ, "rest"),
    PREIS_UNGEWISS("termine.preis.ungewiss", Art.SATZ, "nummer"),

    /** Die Zeile, die das Plugin selbst fuehrt; sie steht auch auf der Spielerseite. */
    WETTBEWERB_TITEL("termine.wettbewerb.titel", Art.WORT),
    WETTBEWERB_TEXT("termine.wettbewerb.text", Art.WORT),
    ZEIT_MUSTER("termine.zeit-muster", Art.MUSTER);

    private final String pfad;
    private final Art art;
    private final boolean leerErlaubt;
    private final Set<String> platzhalter;

    TerminSatz(String pfad, Art art, String... platzhalter) {
        this(pfad, art, false, platzhalter);
    }

    TerminSatz(String pfad, Art art, boolean leerErlaubt, String... platzhalter) {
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
}
