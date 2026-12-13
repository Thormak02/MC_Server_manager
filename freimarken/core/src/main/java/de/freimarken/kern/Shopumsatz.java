package de.freimarken.kern;

/**
 * Was an den Kistenshops eines Besitzers seit seiner letzten Sammelmeldung umgesetzt wurde
 * [13.12.2026, K44 Nacharbeit] - GESAMT ueber alle seine Shops, je Richtung Stueck und Mark.
 *
 * <p>Die Mark sind, was beim BESITZER ankam oder abging: Kauft ein Kunde, bleibt ihm der
 * Preis ohne die Marktgebuehr (die Gebuehr geht vom Empfaenger ab); kauft sein Shop an,
 * zahlt er den Preis.
 *
 * @param stueckRaus Stueck, die Kunden gekauft haben
 * @param einnahmen  Mark, die dafuer beim Besitzer ankamen
 * @param stueckRein Stueck, die sein Shop angekauft hat
 * @param ausgaben   Mark, die er dafuer gezahlt hat
 */
public record Shopumsatz(long stueckRaus, long einnahmen, long stueckRein, long ausgaben) {

    /** Nichts umgesetzt. */
    public static final Shopumsatz LEER = new Shopumsatz(0L, 0L, 0L, 0L);

    public Shopumsatz {
        if (stueckRaus < 0 || einnahmen < 0 || stueckRein < 0 || ausgaben < 0) {
            throw new IllegalArgumentException("Ein Shopumsatz ist nie negativ: " + stueckRaus
                    + "/" + einnahmen + "/" + stueckRein + "/" + ausgaben);
        }
    }

    /** Ein Kunde hat gekauft. */
    public static Shopumsatz verkauft(long stueck, long mark) {
        return new Shopumsatz(stueck, mark, 0L, 0L);
    }

    /** Der Shop hat angekauft. */
    public static Shopumsatz angekauft(long stueck, long mark) {
        return new Shopumsatz(0L, 0L, stueck, mark);
    }

    /** Beides zusammen - ueberlaeuft nie stumm (Math.addExact wirft). */
    public Shopumsatz plus(Shopumsatz anderer) {
        return new Shopumsatz(Math.addExact(stueckRaus, anderer.stueckRaus),
                Math.addExact(einnahmen, anderer.einnahmen),
                Math.addExact(stueckRein, anderer.stueckRein),
                Math.addExact(ausgaben, anderer.ausgaben));
    }

    /** Ob gar nichts umgesetzt wurde - dann wird nichts gemeldet. */
    public boolean istLeer() {
        return stueckRaus == 0 && einnahmen == 0 && stueckRein == 0 && ausgaben == 0;
    }
}
