package de.freimarken.kern;

/**
 * Wozu der Wirtschaftsbericht eine Buchung zaehlt - siehe {@link Buchungsgrund#gruppe()}.
 *
 * <p>Wo die Gegenseite auch ein Konto ist, steht die Buchung unter {@link #UMLAUF}. In jeder
 * anderen Gruppe bleibt so nur, was neu ins Spiel kam oder daraus verschwand.
 */
public enum Wirtschaftsgruppe {

    ARBEIT("arbeit"),
    BONUS("bonus"),
    BUNDESMARKT("bundesmarkt"),

    /** Einkauf beim Bund und Gebuehren; was ein Spieler dem anderen zahlt, ist {@link #UMLAUF}. */
    HANDEL("handel"),

    BODEN("boden"),
    KAUTION("kaution"),
    LAEDEN("laeden"),
    LOTTERIE("lotterie"),

    /**
     * Spenden fuer Bundesprojekte und ihre Erstattung [07.12.2026, B2]. Verdeckt niemanden: Die
     * Tafel der Spendenhalle nennt Stand und groesste Spender ohnehin.
     */
    SPENDEN("spenden"),

    WETTBEWERB("wettbewerb"),
    TERMINE("termine"),
    WECHSEL("wechsel"),
    BUND("bund"),
    ANFANG("anfang"),

    /** Was fuer sich ein einzelnes Konto verriete. */
    SONSTIGES("sonstiges"),

    /**
     * Von Konto zu Konto, und jeder unbekannte Grund. Unter Spielern hebt es sich auf; uebrig
     * bleibt, was eine Stadtkasse einnahm. Steht nie fuer sich im Bericht, ein Rest geht in
     * {@link #SONSTIGES}.
     */
    UMLAUF("umlauf"),

    /** Was nur auf Stadtkassen steht - nie im Bericht. */
    STADTKASSEN("stadtkassen"),

    /** Was nur im Goldbuch steht - nie im Bericht. */
    GOLDMARK("goldmark"),

    /**
     * Was nur auf dem Treuhandkonto steht - nie im Bericht [09.12.2026, A8]. Die Gegenzeile
     * beim Spieler (hinterlegt, Belohnung, erstattet) ist {@link #UMLAUF}.
     */
    TREUHAND("treuhand"),

    // BAHN-A: neue Eintraege direkt UEBER dieser Zeile
    // BAHN-B: neue Eintraege direkt UEBER dieser Zeile
    // BAHN-C: neue Eintraege direkt UEBER dieser Zeile
    // BAHN-D: neue Eintraege direkt UEBER dieser Zeile
    // BAHN-E: neue Eintraege direkt UEBER dieser Zeile
    ;

    private final String schluessel;

    Wirtschaftsgruppe(String schluessel) {
        this.schluessel = schluessel;
    }

    /** Wie die Gruppe in der Datenbank steht. */
    public String schluessel() {
        return schluessel;
    }

    /**
     * Ob ein Betrag hier andere verdeckt. Das tut nur, was sonst niemand kennt: Bonus, Miete und
     * Landpreise stehen in der config.yml, Gewinner werden angesagt - das laesst sich aus einer
     * Summe herausrechnen. Und der Betreiber bucht auch von einem Konto auf ein anderes.
     */
    public boolean schuetzt() {
        return switch (this) {
            case ARBEIT, BUNDESMARKT, HANDEL, LOTTERIE, WECHSEL -> true;
            case BONUS, BODEN, KAUTION, LAEDEN, SPENDEN, WETTBEWERB, TERMINE, BUND, ANFANG,
                     SONSTIGES, UMLAUF, STADTKASSEN, GOLDMARK -> false;
            // je Bahn EIGENE case-Zeilen, nie an eine bestehende Liste anhaengen
            case TREUHAND -> false;
            // BAHN-A: neue Eintraege direkt UEBER dieser Zeile
            // BAHN-B: neue Eintraege direkt UEBER dieser Zeile
            // BAHN-C: neue Eintraege direkt UEBER dieser Zeile
            // BAHN-D: neue Eintraege direkt UEBER dieser Zeile
            // BAHN-E: neue Eintraege direkt UEBER dieser Zeile
        };
    }
}
