package de.freimarken.paper;

import java.util.Set;

/**
 * Die Saetze des Pflanzenschutzes [13.12.2026, R49 Bahn E] - eine Sperre am Ort, gesendet
 * ueber {@code Farmschutz.melde}; nur {@link #BAUHINWEIS} geht beim Bauen direkt an den
 * Spieler. Alle ohne Platzhalter, alle eine Zeile.
 */
enum PflanzenschutzSatz implements Satz {

    /** Ein Kolbenhub wurde angehalten. */
    KOLBEN("pflanzenschutz.kolben"),
    /** Das Wasser macht vor einer Pflanze halt. */
    WASSER("pflanzenschutz.wasser"),
    /** Ein Nachbruch ohne Spielerhand fiel ohne Beute. */
    ZERFALL("pflanzenschutz.zerfall"),
    /** Ein Kaktus wuchs nicht an einen Block heran. */
    KAKTUS("pflanzenschutz.kaktus"),
    /** Ein Spender gab Knochenmehl nicht aus. */
    SPENDER("pflanzenschutz.spender"),
    /** Ein Spender durfte am Bienenstock nicht scheren oder fuellen. */
    BIENENSTOCK("pflanzenschutz.bienenstock"),
    /** Ein Dorfbewohner erntete oder pflanzte nicht. */
    DORFBEWOHNER("pflanzenschutz.dorfbewohner"),
    /** Ein Fuchs pflueckte keine Beeren. */
    FUCHS("pflanzenschutz.fuchs"),
    /** Ein Spender-Pfeil knickte keinen Chorus. */
    SPENDERPFEIL("pflanzenschutz.spenderpfeil"),
    /** Eine Sprengung ohne Spieler erntete nichts. */
    SPRENGERNTE("pflanzenschutz.sprengernte"),
    /** Beim Bauen einer Maschine neben Pflanzen - nichts wird abgebrochen. */
    BAUHINWEIS("pflanzenschutz.bauhinweis");

    private final String pfad;

    PflanzenschutzSatz(String pfad) {
        this.pfad = pfad;
    }

    @Override
    public String pfad() {
        return pfad;
    }

    @Override
    public Art art() {
        return Art.SATZ;
    }

    @Override
    public Set<String> platzhalter() {
        return Set.of();
    }

    @Override
    public boolean darfLeerSein() {
        return false;
    }
}
