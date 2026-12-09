package de.freimarken.kern;

/**
 * Die Werte der Wappenrolle [08.12.2026, E6] - alle Preise in GOLDMARK (Nutzer: neue
 * Kosmetik alles Goldmark).
 *
 * <p>Der Abschnitt {@code wappen:} der Einstellungsdatei; gelesen vom Leser im Plugin, beim
 * Start und bei jedem Neuladen. {@code stadtEintragen}/{@code stadtAendern} gelten erst mit
 * dem Stadtwappen (B8) - der Besitzer zahlt sie in Goldmark (Nutzer 8.12. abends).
 *
 * @param an                ob die Wappenrolle eintraegt und Banner ausgibt
 * @param eintragen         das erste Eintragen
 * @param aendern           jedes weitere Eintragen (das alte Bild wird frei)
 * @param gewoehnlichBis    bis zu so vielen Zeichen ist ein Wappen gewoehnlich
 * @param hoechstensZeichen mehr Zeichen nimmt der Entwurf nicht
 * @param prunkJeEbene      Aufpreis je Zeichen ueber {@code gewoehnlichBis}
 * @param bannerStueck      ein Banner mit dem eingetragenen Wappen
 * @param stadtEintragen    das Stadtwappen eintragen (B8)
 * @param stadtAendern      das Stadtwappen aendern (B8)
 */
public record Wappenwerte(boolean an, long eintragen, long aendern, int gewoehnlichBis,
                          int hoechstensZeichen, long prunkJeEbene, long bannerStueck,
                          long stadtEintragen, long stadtAendern) {

    /** Der hoechste Preis je Posten - Goldmark ist knapp, mehr ist ein Tippfehler. */
    public static final long PREIS_BIS = 10_000L;

    /** Die Vorgabe, wie sie ausgeliefert wird. */
    public static final Wappenwerte VORGABE =
            new Wappenwerte(true, 25L, 10L, 6, 12, 5L, 1L, 50L, 25L);

    public Wappenwerte {
        preis("eintragen", eintragen);
        preis("aendern", aendern);
        preis("prunk-je-ebene", prunkJeEbene);
        preis("banner-stueck", bannerStueck);
        preis("stadt.eintragen", stadtEintragen);
        preis("stadt.aendern", stadtAendern);
        if (hoechstensZeichen < 1 || hoechstensZeichen > Wappen.HOECHSTE_ZEICHEN) {
            throw new IllegalArgumentException("hoechstens-zeichen muss zwischen 1 und "
                    + Wappen.HOECHSTE_ZEICHEN + " liegen, nicht " + hoechstensZeichen + ".");
        }
        if (gewoehnlichBis < 1 || gewoehnlichBis > hoechstensZeichen) {
            throw new IllegalArgumentException("gewoehnlich-bis muss zwischen 1 und "
                    + "hoechstens-zeichen (" + hoechstensZeichen + ") liegen, nicht "
                    + gewoehnlichBis + ".");
        }
    }

    /**
     * Der Preis fuer dieses Wappen: Grundpreis (eintragen oder aendern) plus Prunk je Ebene
     * ueber {@code gewoehnlichBis}.
     */
    public long preis(Wappen wappen, boolean aenderung) {
        return (aenderung ? aendern : eintragen)
                + prunkJeEbene * wappen.prunkEbenen(gewoehnlichBis);
    }

    private static void preis(String name, long wert) {
        if (wert < 0L || wert > PREIS_BIS) {
            throw new IllegalArgumentException(name + " muss zwischen 0 und " + PREIS_BIS
                    + " Goldmark liegen, nicht " + wert + ".");
        }
    }
}
