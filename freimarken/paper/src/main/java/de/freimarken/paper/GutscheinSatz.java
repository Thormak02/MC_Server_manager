package de.freimarken.paper;

import java.util.Set;

/**
 * Die Saetze von {@code /gutschein} (Plan 12b.7).
 *
 * <p><b>Kein Satz nennt den Code.</b> Der Spieler hat ihn getippt und kennt ihn; in einer
 * Antwort stuende er nur im Chatverlauf - und der Chat landet im Serverprotokoll. Der
 * Betrag kommt ueber {@code sprache.goldmark} herein und steht als {@code {betrag}} da.
 */
enum GutscheinSatz implements Satz {

    /** Eingeloest - mit dem Betrag, der jetzt auf dem Konto ist. */
    EINGELOEST("gutschein.eingeloest", Art.SATZ, "betrag"),

    /** Keine sechzehn Zeichen aus dem Alphabet - mit der Form, die erwartet wird. */
    UNGUELTIG("gutschein.ungueltig", Art.SATZ),

    /** Den Gutschein gibt es nicht. */
    UNBEKANNT("gutschein.unbekannt", Art.SATZ),

    /**
     * Es gibt ihn, aber er ist schon eingeloest.
     *
     * <p>Ein eigener Satz und nicht {@link #UNBEKANNT}: Wer einen geschenkten Code
     * bekommt, den jemand schon eingeloest hat, soll das lesen und nicht an einen
     * Tippfehler glauben. Bei sechzehn Zeichen verraet das niemandem etwas - erraten
     * laesst sich kein Code.
     */
    SCHON_EINGELOEST("gutschein.schon-eingeloest", Art.SATZ),

    /**
     * Eingeloest, aber die Gutschrift ist gescheitert - der Spieler meldet sich, das Team
     * bucht nach.
     *
     * <p>Der Satz sagt, dass NICHT noch einmal zu tippen ist: Der Gutschein ist
     * verbraucht, ein zweiter Versuch laese "schon eingeloest". Und er sagt NICHT, das
     * Team sei benachrichtigt: Die Zeile steht nur im Serverprotokoll, und das liest
     * niemand von selbst.
     */
    OHNE_GOLD("gutschein.ohne-gold", Art.SATZ, "betrag"),

    /** Die Ablage hat nicht geantwortet - nichts ist eingeloest, erneut versuchen. */
    GESTOERT("gutschein.gestoert", Art.SATZ),

    /** Die Bremse - noch so viele Sekunden bis zum naechsten Versuch. */
    ABKLINGZEIT("gutschein.abklingzeit", Art.GEZAEHLT, "anzahl"),

    /** Die Konsole hat kein Konto, auf das Goldmark gehen koennte. */
    NUR_SPIELER("gutschein.nur-spieler", Art.SATZ),

    /** {@code /gutschein} ohne Code - wie es geht. */
    BENUTZUNG("gutschein.benutzung", Art.SATZ),

    /**
     * Ein Code im CHAT - die Zeile ist nicht gesendet ({@link Gutscheinwache}).
     *
     * <p>Sagt, dass sie nicht hinausging und warum, und zeigt den Weg ueber
     * {@code /gutschein}. Eingeloest ist nichts.
     */
    IM_CHAT("gutschein.im-chat", Art.SATZ);

    private final String pfad;
    private final Art art;
    private final Set<String> platzhalter;

    GutscheinSatz(String pfad, Art art, String... platzhalter) {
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
