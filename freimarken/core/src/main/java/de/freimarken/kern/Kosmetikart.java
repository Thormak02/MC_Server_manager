package de.freimarken.kern;

import java.util.Locale;
import java.util.Optional;

/**
 * Welche Arten Kosmetik es im Muenzhaus gibt - acht fuer den Spieler, zwei fuer seine
 * Freistadt (Plan 15 Zeile 18a; die drei Spuren fuer Pfeil, Flug und Ritt seit 08.12.2026, E7;
 * die Aura im Stand seit 18.12.2026, R55 A55).
 *
 * <p><b>Die Arten sind Mechanik und keine Einstellung.</b> Jede braucht eine Stelle, die
 * sie ZEIGT - der Titel das Namensbild, die Laufspur eine Wache, die Kartenfarbe die
 * Karte. Ein frei getippter Name haette keinen Zeiger und waere eine Ware, die nie zu
 * sehen ist. Welche Posten es je Art gibt, was sie kosten und wie sie aussehen, steht
 * dagegen in der Einstellungsdatei.
 *
 * <p><b>Der Schluessel ist das Wort in der Datenbank</b> ({@code kosmetik_besitz.art},
 * {@code VARCHAR(16)}) und in der Einstellungsdatei. Er wird darum nie umbenannt: Eine
 * Zeile mit dem alten Wort hiesse danach eine Art, die dieses Jar nicht kennt, und die
 * Ablage uebergeht sie. Eine neue Art ist eine Zeile hier und kein Schemaschritt - die
 * Spalte ist mit Absicht kein ENUM.
 *
 * <p><b>Wem eine Art gehoert</b>, sagt {@link #traeger()}: Spielerkosmetik bleibt beim
 * Spieler, Stadtkosmetik gehoert der Stadt und endet mit ihr. Gezahlt wird beides vom
 * Spieler.
 */
public enum Kosmetikart {

    /** Ein Wort vor dem Namen - im Chat, in der Tabliste und ueber dem Kopf. */
    TITEL("titel", Traeger.SPIELER),

    /** Die Farbe des Namens - eine der sechzehn benannten, weil das Team nur die kennt. */
    NAMENSFARBE("namensfarbe", Traeger.SPIELER),

    /** Die Farbe der eigenen Nachricht im Chat. */
    CHATFARBE("chatfarbe", Traeger.SPIELER),

    /** Partikel hinter dem Spieler, waehrend er geht. */
    LAUFSPUR("laufspur", Traeger.SPIELER),

    /** Ein Feuerwerk beim Beitritt. */
    FEUERWERK("feuerwerk", Traeger.SPIELER),

    /** Ein Banner als Symbol der Freistadt auf der Karte. */
    STADTBANNER("stadtbanner", Traeger.STADT),

    /** Die Farbe der Stadtflaeche auf der Karte. */
    KARTENFARBE("kartenfarbe", Traeger.STADT),

    /**
     * Partikel hinter einem abgeschossenen Pfeil, Bolzen oder Dreizack [08.12.2026, E7] -
     * gezeigt von der Pfeilwache. Hinten angehaengt: Die Reihenfolge ist die der Tafel,
     * und die bestehenden Arten behalten ihre Stelle.
     */
    PFEILSPUR("pfeilspur", Traeger.SPIELER),

    /** Partikel hinter dem Spieler beim Gleiten mit Elytren - gezeigt vom Spurtakt. */
    FLUGSPUR("flugspur", Traeger.SPIELER),

    /** Partikel hinter dem Spieler, waehrend er reitet - gezeigt vom Spurtakt. */
    REITSPUR("reitspur", Traeger.SPIELER),

    /** Die Farbe der LEDER-Pferderuestung des eigenen Pferdes [C14]; ohne Leder ruht sie. */
    PFERDEDECKE("pferdedecke", Traeger.SPIELER),

    /** Die Farbe des Namens ueber dem eigenen Pferd [C14]. */
    PFERDENAMENSFARBE("pferdename", Traeger.SPIELER),

    /**
     * Ein Jungtier, das dem Spieler folgt [09.12.2026, C15] - Kosmetik: es kaempft nicht,
     * vermehrt sich nicht und laesst nichts fallen. Gezeigt ueber die Begleiterwache.
     */
    HAUSTIER("haustier", Traeger.SPIELER),

    /**
     * Ein weiterer Heimatpunkt [12.12.2026, I44] - wirkt durch BESITZ und nicht durch
     * Anlegen: Je gekauftem Posten dieser Art hat der Spieler einen Heimatplatz mehr, ueber
     * der Rangleiter und ohne Mark. Gezaehlt in {@code Kosmetikhaus.heimatplaetze}.
     */
    HEIMATPLATZ("heimatplatz", Traeger.SPIELER),

    /**
     * Partikel rund um den Spieler, NUR IM STAND [18.12.2026, R55 A55] - gezeigt vom
     * Spurtakt, sobald er {@code stillstand-ms} lang still steht und weder gleitet noch
     * reitet. Beim Gehen, Gleiten und Reiten zieht die passende Spur, nie beides.
     */
    AURA("aura", Traeger.SPIELER);

    /**
     * Wem die Kosmetik gehoert.
     *
     * <p>Beim Spieler ist der Traeger seine UUID, bei der Stadt ihre Kasse
     * ({@code parzellen.kasse}) - eine Zufalls-UUID, die nie wieder vergeben wird. Eine
     * Parzellennummer kaeme dafuer nicht in Frage: MariaDB vergibt eine geloeschte nach
     * einem Neustart ein zweites Mal, und die neue Stadt truege den Schmuck der alten.
     */
    public enum Traeger {

        /** Gehoert dem Spieler und bleibt bei ihm. */
        SPIELER,

        /** Gehoert der Freistadt und endet mit ihr. */
        STADT
    }

    private final String schluessel;

    private final Traeger traeger;

    Kosmetikart(String schluessel, Traeger traeger) {
        this.schluessel = schluessel;
        this.traeger = traeger;
    }

    /** Das Wort in der Datenbank und in der Einstellungsdatei - klein, ASCII. */
    public String schluessel() {
        return schluessel;
    }

    /** Wem Kosmetik dieser Art gehoert. */
    public Traeger traeger() {
        return traeger;
    }

    /**
     * Ob diese Art eine Spur ist - Laufspur, Pfeilspur, Flugspur, Reitspur und seit
     * 18.12.2026 die Aura [R55 A55]. Alle fuenf beschreibt dasselbe Merkmal
     * ({@code Kosmetikposten.Laufspur}: Partikel und Farbe).
     */
    public boolean istSpur() {
        return this == LAUFSPUR || this == PFEILSPUR || this == FLUGSPUR || this == REITSPUR
                || this == AURA;
    }

    /**
     * Ob diese Art durch BESITZ wirkt [I44] - Anlegen und Ablegen aendern daran nichts.
     */
    public boolean wirktDurchBesitz() {
        return this == HEIMATPLATZ;
    }

    /**
     * Die Art zu diesem Wort - leer, wenn es sie nicht gibt.
     *
     * <p>Leer und kein Wurf: Der Leser der Einstellungsdatei klagt ueber ein unbekanntes
     * Wort, und die Ablage uebergeht eine Zeile, die ein neueres Jar geschrieben hat.
     * Beide brauchen die Antwort "gibt es nicht" und keinen Abbruch.
     */
    public static Optional<Kosmetikart> ausSchluessel(String roh) {
        if (roh == null) {
            return Optional.empty();
        }
        String klein = roh.trim().toLowerCase(Locale.ROOT);
        for (Kosmetikart art : values()) {
            if (art.schluessel.equals(klein)) {
                return Optional.of(art);
            }
        }
        return Optional.empty();
    }
}
