package de.freimarken.paper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.Style;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.Tag;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.minimessage.tag.standard.StandardTags;

/**
 * Die Farbwelt: benannte ROLLEN statt Farbnamen - und die eine Stelle, an der aus einer
 * Zahl der Datei eine Farbe wird.
 *
 * <p><b>Warum Rollen und nicht die vier Markenfarben als Tags:</b> Plan 2.2 nennt vier
 * Farben und je Farbe eine Verwendung - Bundesrot fuer "Offizielles, Warnungen",
 * Markgold fuer "Waehrung, Preise", Forstgruen fuer "Bestaetigungen", Schiefer fuer
 * "Grundton, Fliesstext". Was ein Satz braucht, ist die VERWENDUNG: Eine Absage will
 * "warnung" heissen und nicht "bundesrot". Ein Satz mit {@code <warnung>} uebersteht
 * einen Palettenwechsel; einer mit {@code <bundesrot>} behauptet einen Wert und muesste
 * bei jeder Umfaerbung in achthundert Zeilen nachgezogen werden.
 *
 * <p><b>Warum die Werte nicht die Planwerte sind - jedenfalls nicht alle:</b> Die vier
 * Markenfarben sind fuer FLAECHEN gemacht (Schilder, Menuehintergruende, Bauwerke). Der
 * Chat hat einen dunklen Grund, und drei der vier Werte sind dort zu dunkel zum Lesen:
 * Schiefer {@code #333B40} als Fliesstext waere fast unsichtbar, Bundesrot
 * {@code #8C3431} und Forstgruen {@code #395948} dunkel und muede. Darum tragen die
 * Textrollen AUFGEHELLTE Werte derselben Farbtoene - gleicher Farbton, hoeherer Hellwert
 * -, und die reinen Markenwerte bleiben den Flaechen. Markgold ist hell genug und steht
 * unveraendert.
 *
 * <p><b>Alles davon ist einstellbar</b>, und zwar an EINER Stelle je Rolle: im Block
 * {@code farben:} der Sprachdatei, dort wo auch die Worte stehen. Der Betreiber, der sein
 * Rot dunkler will, aendert eine Zeile und nicht zweihundert Saetze.
 *
 * <p><b>Warum die Werte in der SPRACHDATEI stehen und nicht in der config.yml:</b> Es ist
 * Aussehen, und das Aussehen hat in diesem Plugin eine Datei, einen Leser, einen Halter
 * und einen gepruefte Neuladeweg - alles oder nichts. Ein zweiter Ort fuer dasselbe
 * waere ein zweiter Leseweg, ein zweiter Bericht und eine zweite Gelegenheit, die
 * Reihenfolge zu vergessen (die Farben muessen gelesen sein, bevor der erste Satz auf
 * seine Tags geprueft wird).
 */
final class Farbtafel {

    /** Gewoehnlicher Text - der Grundton jeder Zeile. Ersetzt das alte {@code <gray>}. */
    static final String FLIESSTEXT = "fliesstext";

    /**
     * Ein Name, eine Zahl, ein Schluesselwort INNERHALB einer Zeile. Alt: {@code <white>}.
     *
     * <p><b>Hiess bis zur ersten Probe "name"</b>, und das war ein Fehler mit Zeugen:
     * {@code <name>} ist in diesem Projekt die Schreibweise fuer einen ANGABEPLATZ in
     * einem Befehlshinweis ("/laden mieten \<name>"), fuenfmal in den Saetzen und
     * mehrfach im Quelltext. Tafel 31t hat es sofort gemeldet - ein Rollenname darf
     * nicht aussehen wie ein Platzhalter.
     */
    static final String BETONT = "betont";

    /** Die Ueberschrift oder Ansage, die obenan steht. Alt: {@code <gold>}. */
    static final String KOPF = "kopf";

    /** Ein Geldbetrag - Mark, Goldmark, Preise. Alt: {@code <gold>}. */
    static final String GELD = "geld";

    /** Absage, Verbot, Stoerung, Gefahr. Alt: {@code <red>}. */
    static final String WARNUNG = "warnung";

    /** Es ist geglueckt. Alt: {@code <green>}. */
    static final String BESTAETIGUNG = "bestaetigung";

    /** Ein Hinweis, eine Werbung, eine Rueckfrage. Alt: {@code <yellow>}. */
    static final String HINWEIS = "hinweis";

    /** Fusszeile, Nebensatz, der Weg zum naechsten Befehl. Alt: {@code <dark_gray>}. */
    static final String GEDAEMPFT = "gedaempft";

    /**
     * Die Rollen in der Reihenfolge, in der sie in der Datei stehen.
     *
     * <p>Die EINE Liste davon: Der Leser prueft gegen sie, die Vorgabe wird aus ihr
     * gebaut, der Vorrat traegt genau diese Namen, und die Tafel in {@code GrenzeTest}
     * haelt sie gegen die Tags, die in den Saetzen wirklich vorkommen.
     */
    static final List<String> ROLLEN = List.of(FLIESSTEXT, BETONT, KOPF, GELD, WARNUNG,
            BESTAETIGUNG, HINWEIS, GEDAEMPFT);

    /** Der Schluessel des Blocks in der Sprachdatei. */
    static final String PFAD = "farben";

    /** Die groesste Zahl, die eine Farbe sein kann - drei Bytes. */
    static final int HOECHSTENS = 0xffffff;

    /**
     * Die ausgelieferte Palette.
     *
     * <p>Je Rolle der Wert und seine Herkunft:
     * <ul>
     *   <li>{@code fliesstext #a5b4bf} - Schiefer {@code #333B40}, aufgehellt. Derselbe
     *       kuehle Grauton, aber lesbar auf dunklem Grund.</li>
     *   <li>{@code betont #edf1f3} - Schiefer, fast weiss. Hebt EIN Wort heraus, ohne eine
     *       zweite Farbe in die Zeile zu bringen.</li>
     *   <li>{@code kopf #c6a15b} - Markgold, unveraendert.</li>
     *   <li>{@code geld #c6a15b} - Markgold, unveraendert. Ab Werk derselbe Wert wie
     *       {@code kopf}, aber eine eigene Rolle: Wer seine Ueberschriften schiefern
     *       will, aendert nur {@code kopf}.</li>
     *   <li>{@code warnung #d9564d} - Bundesrot {@code #8C3431}, aufgehellt.</li>
     *   <li>{@code bestaetigung #73bf96} - Forstgruen {@code #395948}, aufgehellt.</li>
     *   <li>{@code hinweis #e3c57e} - Markgold, aufgehellt. Steht neben {@code geld} und
     *       darf nicht damit verwechselt werden: Ein Hinweis ist kein Betrag.</li>
     *   <li>{@code gedaempft #6e7a82} - Schiefer, mittel. Leiser als der Fliesstext und
     *       noch lesbar; das alte {@code <dark_gray>} war an der Grenze.</li>
     * </ul>
     */
    static final Farbtafel VORGABE = new Farbtafel(vorgabewerte());

    private final Map<String, Integer> rollen;
    private final MiniMessage leser;

    /**
     * @param rollen je Rolle ihr Wert als {@code 0xRRGGBB}; VOLLSTAENDIG, nie eine
     *               Teilmenge. Was der Betreiber nicht gesetzt hat, traegt der Leser aus
     *               {@link #VORGABE} nach - so kann keine Rolle fehlen und kein Satz
     *               ohne Farbe dastehen
     */
    Farbtafel(Map<String, Integer> rollen) {
        if (rollen == null) {
            throw new IllegalArgumentException("Ohne Werte gibt es keine Farbtafel");
        }
        Map<String, Integer> eigene = new LinkedHashMap<>();
        for (String rolle : ROLLEN) {
            Integer wert = rollen.get(rolle);
            if (wert == null) {
                throw new IllegalArgumentException("Die Farbtafel ist unvollstaendig: "
                        + rolle + " fehlt. Der Leser traegt Fehlendes nach; eine halbe"
                        + " Tafel hier waere ein Satz ohne Farbe im Chat.");
            }
            if (wert < 0 || wert > HOECHSTENS) {
                throw new IllegalArgumentException(rolle + " ist keine Farbe: " + wert);
            }
            eigene.put(rolle, wert);
        }
        if (eigene.size() != rollen.size()) {
            throw new IllegalArgumentException("Die Farbtafel kennt eine Rolle nicht: "
                    + rollen.keySet() + " gegen " + ROLLEN);
        }
        this.rollen = Map.copyOf(eigene);
        this.leser = MiniMessage.builder().strict(true).tags(vorrat(this.rollen)).build();
    }

    private static Map<String, Integer> vorgabewerte() {
        Map<String, Integer> werte = new LinkedHashMap<>();
        werte.put(FLIESSTEXT, 0xa5b4bf);
        werte.put(BETONT, 0xedf1f3);
        werte.put(KOPF, 0xc6a15b);
        werte.put(GELD, 0xc6a15b);
        werte.put(WARNUNG, 0xd9564d);
        werte.put(BESTAETIGUNG, 0x73bf96);
        werte.put(HINWEIS, 0xe3c57e);
        werte.put(GEDAEMPFT, 0x6e7a82);
        return werte;
    }

    /**
     * Der Wortvorrat zu diesen Werten - die Standardtags und die acht Rollen.
     *
     * <p>Die Rollen stehen NACH den Standardtags im Bauer: Ein eigener Tag gewinnt damit
     * gegen einen gleichnamigen Standardtag. Keiner der acht Namen ist heute ein
     * Minecraftname - aber {@code name} ist kurz und allgemein, und eine kuenftige
     * Adventure-Fassung soll ihn nicht stillschweigend uebernehmen koennen.
     */
    static TagResolver vorrat(Map<String, Integer> werte) {
        TagResolver.Builder bauer = TagResolver.builder()
                .resolver(StandardTags.color())
                .resolver(StandardTags.decorations());
        for (String rolle : ROLLEN) {
            bauer.tag(rolle, Tag.styling(TextColor.color(werte.get(rolle))));
        }
        return bauer.build();
    }

    /**
     * Der Leser dieser Palette - einmal gebaut und unveraenderlich.
     *
     * <p>Hier, nicht in {@code Sprache}: Der Leser traegt die WERTE, und die sind
     * neuladbar. {@code Sprache} fragt ihn beim Gebrauch am Halter - dieselbe Regel wie
     * fuer jeden Wortlaut. Ein {@code static final} Leser koennte die Farben der Datei
     * gar nicht kennen.
     */
    MiniMessage leser() {
        return leser;
    }

    /** Der Wert einer Rolle als {@code 0xRRGGBB}. */
    int wert(String rolle) {
        Integer wert = rollen.get(rolle);
        if (wert == null) {
            throw new IllegalArgumentException(rolle + " ist keine Rolle der Farbwelt."
                    + " Es gibt " + ROLLEN);
        }
        return wert;
    }

    /** Alle Werte - fuer den Bericht und die Proben. */
    Map<String, Integer> rollen() {
        return rollen;
    }

    /** Die Kopfzeile von {@code /freimarken farben}. */
    static final String PALETTE_KOPF = "Farbpalette der Sprachdatei (farben: in "
            + "sprache.yml) - je Rolle ihr Wert und eine Probe:";

    /** Die Fusszeile von {@code /freimarken farben}. */
    static final String PALETTE_FUSS = "Aendern in sprache.yml unter farben:,"
            + " uebernehmen mit /freimarken neuladen.";

    /**
     * Die Antwort auf {@code /freimarken farben} [11.12.2026, E37] - je Rolle eine Zeile.
     *
     * <p>Bis dahin war die Palette nur in der Datei zu sehen, und ein Hexwert sagt dem
     * Auge nichts. Jede Zeile nennt Rolle und Wert in der Fliesstextfarbe und zeigt
     * dahinter eine Probe IN der Rollenfarbe - so sieht der Betreiber, was seine Spieler
     * sehen. Der Text bleibt im Programm wie bei jedem Betreiberzweig; die FARBEN sind
     * die dieser Tafel, also nach einem Neuladen die neuen.
     */
    List<Component> palette() {
        TextColor grund = TextColor.color(rollen.get(FLIESSTEXT));
        List<Component> zeilen = new ArrayList<>();
        zeilen.add(Component.text(PALETTE_KOPF, grund));
        for (String rolle : ROLLEN) {
            int wert = rollen.get(rolle);
            zeilen.add(Component.text(" " + rolle + " " + wieInDerDatei(wert) + " ", grund)
                    .append(Component.text("So sieht " + rolle + " aus.",
                            TextColor.color(wert))));
        }
        zeilen.add(Component.text(PALETTE_FUSS, grund));
        return zeilen;
    }

    /** Der Wert einer Rolle, wie er in der Datei steht: {@code #rrggbb}, kleingeschrieben. */
    static String wieInDerDatei(int wert) {
        return String.format(Locale.ROOT, "#%06x", wert);
    }

    /**
     * Welche Rollen sich gegenueber einer anderen Tafel unterscheiden - in der
     * Reihenfolge von {@link #ROLLEN}.
     *
     * <p>Fuer die Antwort auf {@code /freimarken neuladen}: Der Betreiber hat EINE Farbe
     * geaendert und will ihren Namen lesen. "8 von 8 Zeilen (geaendert)" waere wahr und
     * nutzlos - die Laenge dieser Tafel ist immer dieselbe.
     */
    List<String> unterschiede(Farbtafel andere) {
        if (andere == null) {
            return ROLLEN;
        }
        List<String> anders = new ArrayList<>();
        for (String rolle : ROLLEN) {
            if (wert(rolle) != andere.wert(rolle)) {
                anders.add(rolle + ": " + wieInDerDatei(andere.wert(rolle)) + " -> "
                        + wieInDerDatei(wert(rolle)));
            }
        }
        return List.copyOf(anders);
    }

    @Override
    public boolean equals(Object andere) {
        return andere instanceof Farbtafel tafel && rollen.equals(tafel.rollen);
    }

    @Override
    public int hashCode() {
        return rollen.hashCode();
    }

    @Override
    public String toString() {
        StringBuilder text = new StringBuilder("Farbtafel[");
        for (String rolle : ROLLEN) {
            if (text.length() > "Farbtafel[".length()) {
                text.append(", ");
            }
            text.append(rolle).append('=').append(wieInDerDatei(wert(rolle)));
        }
        return text.append(']').toString();
    }

    /**
     * Ob dieser Name eine der sechzehn benannten Farben ist - {@code gold}, {@code aqua}
     * und so fort.
     *
     * <p>Fuer die Kosmetik [Plan 15 Zeile 18a]: Eine Namensfarbe darf nur einer dieser
     * Namen sein, weil die Teamfarbe ueber dem Kopf keine andere kennt. Hier und nicht im
     * Leser der Einstellungsdatei, weil diese Klasse die eine Stelle ist, an der aus
     * einem Wort der Dateien eine Farbe wird - Tafel 31 haelt Farben aus jeder anderen
     * heraus.
     */
    static boolean istFarbname(String name) {
        return name != null && NamedTextColor.NAMES.value(name) != null;
    }

    /** Die sechzehn Farbnamen, alphabetisch - fuer eine Klage, die sie aufzaehlt. */
    static List<String> farbnamen() {
        return NamedTextColor.NAMES.keys().stream().sorted().toList();
    }

    /**
     * Eine Farbe der Kosmetik als STIL - ein Farbname wie {@code gold} oder eine Farbe wie
     * {@code #9fd3ff} [Plan 15 Zeile 18a].
     *
     * <p>Ein Stil und keine Farbe, weil diese Klasse die eine Stelle ist, an der aus einem
     * Wort der Dateien eine Farbe wird (Tafel 31). Wer faerbt - der Name in Chat und
     * Tabliste, die Nachricht in der Chatfarbe -, nimmt den Stil und nennt keine Farbe.
     * Gelesen und geprueft ist das Wort schon beim Lesen der {@code config.yml}.
     *
     * @throws IllegalArgumentException fuer ein Wort, das keine Farbe ist
     */
    static Style farbstil(String farbe) {
        TextColor gelesen = farbe == null ? null
                : farbe.startsWith("#") ? TextColor.fromHexString(farbe)
                        : NamedTextColor.NAMES.value(farbe);
        if (gelesen == null) {
            throw new IllegalArgumentException("\"" + farbe + "\" ist keine Farbe - weder"
                    + " einer der sechzehn Namen noch eine Farbe wie #9fd3ff.");
        }
        return Style.style(gelesen);
    }

    /**
     * Die Farbe des Namens ueber dem Kopf - nur einer der sechzehn Namen, denn die
     * Teamfarbe kennt keine andere.
     *
     * @throws IllegalArgumentException fuer jedes andere Wort
     */
    static NamedTextColor teamfarbe(String name) {
        NamedTextColor farbe = name == null ? null : NamedTextColor.NAMES.value(name);
        if (farbe == null) {
            throw new IllegalArgumentException("\"" + name + "\" ist keiner der sechzehn"
                    + " Farbnamen - die Teamfarbe ueber dem Kopf kennt nur diese.");
        }
        return farbe;
    }

    /**
     * Der Name einer Gravur [07.12.2026, E5]: Klartext in einer der sechzehn benannten Farben,
     * nie MiniMessage, nicht kursiv. Hier, weil die Farbe aus einem NAMEN der Datei wird -
     * dieselbe Art Stelle wie die Rollen oben.
     */
    static net.kyori.adventure.text.Component gravurName(String farbname, String text) {
        return net.kyori.adventure.text.Component.text(text,
                        NamedTextColor.NAMES.value(farbname))
                .decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false);
    }
}
