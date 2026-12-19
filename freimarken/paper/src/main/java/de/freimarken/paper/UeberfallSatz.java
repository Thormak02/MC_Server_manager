package de.freimarken.paper;

import java.util.Set;

/**
 * Die Saetze der Ueberfaelle [13.12.2026, R49 Bahn G] - Abweisung samt Flasche, Beginn,
 * Wellen, Sieg, Niederlage, Titel und die Seite "Ueberfaelle" an der Jaeger-Figur. Alle
 * eine Zeile ({@link Satz.Art#SATZ}); gesendet nur durch {@link Ueberfallwache}, die
 * Seitensaetze zeichnet {@link Ueberfallseite}.
 */
enum UeberfallSatz implements Satz {

    /** Abgewiesen: keine Ueberfallwelt. {welt} der Anzeigename. */
    ABGEWIESEN_WELT("ueberfall.abgewiesen.welt", "welt"),
    /** Abgewiesen: fremder Besitz im Umkreis. {umkreis} in Bloecken. */
    ABGEWIESEN_BESITZ("ueberfall.abgewiesen.besitz", "umkreis"),
    /** Abgewiesen: schon zu viele zugleich. {zahl} die Grenze. */
    ABGEWIESEN_ZAHL("ueberfall.abgewiesen.zahl", "zahl"),
    /** Abgewiesen: die Pruefung selbst war gestoert. */
    ABGEWIESEN_STOERUNG("ueberfall.abgewiesen.stoerung"),
    /** Die Unheilvolle Flasche ist zurueck. {stufe} 1 bis 5. */
    FLASCHE("ueberfall.flasche", "stufe"),
    /** Der Rest liegt im Abholfach. */
    FACH("ueberfall.fach"),
    /** Der Rest liegt zu Fuessen (das Abholfach war gestoert). */
    BODEN("ueberfall.boden"),
    /** Die erste Welle - an alle in der Naehe. {x} {z} {welt} {wellen}. */
    BEGINN("ueberfall.beginn", "x", "z", "welt", "wellen"),
    /** Eine Welle - an alle in der Naehe. {welle} {wellen}. */
    WELLE("ueberfall.welle", "welle", "wellen"),
    /** Sieg mit Platz. {anteil} in Prozent. */
    SIEG("ueberfall.sieg", "anteil"),
    /** Sieg ohne Platz (die persoenliche Beute ruht). {anteil} in Prozent. */
    SIEG_OHNE_PLATZ("ueberfall.sieg-ohne-platz", "anteil"),
    /** Sieg mit zu wenig Spielerschaden. {anteil} {mindest} in Prozent. */
    VERFALLEN("ueberfall.verfallen", "anteil", "mindest"),
    /** [R50 A50] Sieg eines Ueberfalls, der laenger als die Hoechstdauer bestand. {minuten}. */
    VERFALLEN_ZEIT("ueberfall.verfallen-zeit", "minuten"),
    /**
     * Sieg ohne laufende Wertung [R55 G55]: ueber einen Neustart hinweg oder nach dem Abgleich
     * in Ueberfallwache.zahl (Welt entladen) als Rueckzug geschlossen - ohne Wertung.
     */
    OHNE_WERTUNG("ueberfall.ohne-wertung"),
    /** Das Dorf ist gefallen. */
    NIEDERLAGE("ueberfall.niederlage"),
    /** Die Angreifer zogen ab (Zeit, Frieden, kein Platz zum Erscheinen). */
    ABGEZOGEN("ueberfall.abgezogen"),
    /** Eine neue Titelstufe der Leiter Dorfretter. {siege} abgewehrte Ueberfaelle. */
    TITEL_NEU("ueberfall.titel-neu", "siege"),
    /** Die Seite: Titel. */
    MENUE_TITEL("ueberfall.menue.titel"),
    /** Der Knopf auf der Startseite der Figur. */
    MENUE_KNOPF_NAME("ueberfall.menue.knopf.name"),
    MENUE_KNOPF_ERKLAERUNG("ueberfall.menue.knopf.erklaerung"),
    /** Eine Ueberfallwelt. {welt} der Anzeigename. */
    MENUE_WELT_NAME("ueberfall.menue.welt.name", "welt"),
    MENUE_WELT_BEREIT("ueberfall.menue.welt.bereit"),
    MENUE_WELT_RUHT("ueberfall.menue.welt.ruht"),
    MENUE_WELT_BELEGT("ueberfall.menue.welt.belegt"),
    /** Die Regeln. {umkreis} {hoechstens} {laufen} {mindest}. */
    MENUE_REGEL_NAME("ueberfall.menue.regel.name"),
    MENUE_REGEL_ERKLAERUNG("ueberfall.menue.regel.erklaerung", "umkreis", "hoechstens",
            "laufen", "mindest"),
    /** Zurueck zur Startseite der Figur. */
    MENUE_ZURUECK_NAME("ueberfall.menue.zurueck.name"),
    MENUE_ZURUECK_ERKLAERUNG("ueberfall.menue.zurueck.erklaerung"),
    // [R49b G49b] Der eigene Dorfretter-Stand auf der Seite und im Chat (/ueberfall).
    /** Der Stand des Spielers: Name, dann Siege und die naechste Stufe. */
    MENUE_STAND_NAME("ueberfall.menue.stand.name"),
    /** Der Stand wird gerade gelesen (Nebenfaden) - beim naechsten Oeffnen steht er da. */
    MENUE_STAND_LIEST("ueberfall.menue.stand.liest"),
    /** {siege} abgewehrt, naechste Stufe bei {ab} Siegen, noch {noch}. */
    MENUE_STAND_NAECHSTE("ueberfall.menue.stand.naechste", "siege", "ab", "noch"),
    /** {siege} abgewehrt, keine weitere Stufe. */
    MENUE_STAND_HOECHSTE("ueberfall.menue.stand.hoechste", "siege"),
    /** [R50 A50] {siege} abgewehrt, aber die Leiter fuer Ueberfaelle hat keine Stufe. */
    MENUE_STAND_OHNE("ueberfall.menue.stand.ohne", "siege"),
    /** Der Rueckfall-Befehl: Kopf, je Welt eine Zeile, Regeln, eigener Stand. */
    CHAT_KOPF("ueberfall.chat.kopf"),
    CHAT_WELT_BEREIT("ueberfall.chat.welt.bereit", "welt"),
    CHAT_WELT_RUHT("ueberfall.chat.welt.ruht", "welt"),
    CHAT_WELT_BELEGT("ueberfall.chat.welt.belegt", "welt"),
    CHAT_REGEL("ueberfall.chat.regel", "umkreis", "hoechstens", "laufen", "mindest"),
    CHAT_STAND_NAECHSTE("ueberfall.chat.stand.naechste", "siege", "ab", "noch"),
    CHAT_STAND_HOECHSTE("ueberfall.chat.stand.hoechste", "siege"),
    /** [R50 A50] {siege} abgewehrt, aber die Leiter fuer Ueberfaelle hat keine Stufe. */
    CHAT_STAND_OHNE("ueberfall.chat.stand.ohne", "siege"),
    /** Der Stand liess sich nicht lesen (Datenbank gestoert). */
    CHAT_STAND_STOERUNG("ueberfall.chat.stand.stoerung"),
    /** Es gibt keine Ueberfallwelt (an: false oder leere Liste). */
    CHAT_LEER("ueberfall.chat.leer"),
    /** [R50 A50] Es laeuft keine Ueberfallwache - der Befehl sagt es klar. */
    CHAT_AUS("ueberfall.chat.aus");

    private final String pfad;
    private final Set<String> platzhalter;

    UeberfallSatz(String pfad, String... platzhalter) {
        this.pfad = pfad;
        this.platzhalter = Set.of(platzhalter);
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
        return platzhalter;
    }

    @Override
    public boolean darfLeerSein() {
        return false;
    }
}
