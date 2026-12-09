package de.freimarken.paper;

import de.freimarken.kern.Grenzregel;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.bukkit.GameMode;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Liest den Abschnitt {@code welten:} und macht Angaben daraus.
 *
 * <p>Getrennt vom Anlegen der Welten, weil nur das Lesen ohne Server prueffbar ist - und
 * weil hier die Fehler passieren, die am teuersten sind. Ein Tippfehler in der Art einer
 * Welt darf nicht dazu fuehren, dass sie still mit gewoehnlichem Gelaende entsteht: Ueber
 * einer bebauten Marktstadt waere das nicht zurueckzunehmen.
 *
 * <p>Deshalb gibt diese Klasse neben den Angaben eine Liste von KLAGEN zurueck, statt
 * Fehler zu verschlucken oder zu werfen. Wer klagt, wird uebersprungen und laut benannt;
 * die uebrigen Welten entstehen trotzdem. Eine Ausnahme mitten im Serverstart haette
 * dagegen alle mitgerissen.
 */
final class Weltenliste {

    /** Was im Abschnitt stand - und woran es gehapert hat. */
    record Ergebnis(List<Weltangabe> welten, List<String> klagen) {
    }

    private Weltenliste() {
    }

    /**
     * @param abschnitt    der Abschnitt {@code welten:}, darf {@code null} sein
     * @param rasterwelt    der Name der einen Welt, die das Parzellenraster tragen darf
     * @param freistadtwelt die eine Welt, die Stadtfelder tragen darf
     * @param inselwelt     die eine Welt, die Inselfelder tragen darf
     * @param wolkenwelt    die eine Welt, die Wolkenfelder tragen darf
     */
    static Ergebnis ausKonfiguration(ConfigurationSection abschnitt, String rasterwelt,
                                     String freistadtwelt,
                                     String inselwelt, String wolkenwelt) {
        List<Weltangabe> welten = new ArrayList<>();
        List<String> klagen = new ArrayList<>();
        if (abschnitt == null) {
            klagen.add("Es gibt keinen Abschnitt welten: in der config.yml.");
            return new Ergebnis(welten, klagen);
        }
        nenneFehlende(abschnitt, klagen);
        for (String name : abschnitt.getKeys(false)) {
            ConfigurationSection eintrag = abschnitt.getConfigurationSection(name);
            if (eintrag == null) {
                klagen.add("welten." + name + " ist kein Abschnitt - uebersprungen.");
                continue;
            }
            if (!gueltigerName(name)) {
                klagen.add("welten." + name + ": Ein Weltname darf nur Kleinbuchstaben,"
                        + " Ziffern, Unterstrich, Punkt und Bindestrich enthalten"
                        + " - uebersprungen.");
                continue;
            }
            Weltangabe.Art art = art(eintrag.getString("art"));
            if (art == null) {
                // Keine Vorgabe: Eine fehlende Art als "gewoehnlich" zu lesen wuerde aus
                // der Marktstadt beim naechsten Start eine Welt mit Huegeln und Baeumen
                // machen, mitten in den Parzellen. Lieber laut aussteigen.
                klagen.add("welten." + name + ".art fehlt oder ist unbekannt ("
                        + eintrag.getString("art") + "). Erlaubt sind raster, gewoehnlich,"
                        + " leer, flach, stadtfelder, inseln, wolken"
                        + " - uebersprungen.");
                continue;
            }
            if (art == Weltangabe.Art.RASTER != name.equals(rasterwelt)) {
                // Die Art haengt am Namen, und zwar in beide Richtungen. Steht beim
                // Raster etwas anderes, entstuende die Marktstadt als gewoehnliche Welt
                // mit Huegeln und Baeumen mitten in den bezahlten Parzellen - und zwar
                // bevor eine Pruefung sie wieder loswerden koennte. Traegt eine zweite
                // Welt raster, bekaeme sie Mauern und Wege, aber kein Besitzbuch und
                // keine Schutzwache: eine Parzellenstadt, in der jeder ueberall baut.
                klagen.add(name.equals(rasterwelt)
                        ? "welten." + name + ".art muss raster sein (steht: "
                                + eintrag.getString("art") + ") - uebersprungen. Die"
                                + " Marktstadt IST das Parzellenraster; ohne sie startet"
                                + " Freimarken gar nicht, und das ist hier das Richtige:"
                                + " So wird sie nicht als falsche Welt angelegt."
                        : "welten." + name + ".art ist raster, aber das Raster traegt"
                                + " allein welten." + rasterwelt + " - uebersprungen."
                                + " Eine zweite Rasterwelt haette Mauern und Wege, aber"
                                + " keinen Besitz und keinen Schutz.");
                continue;
            }
            if (art == Weltangabe.Art.STADTFELDER != name.equals(freistadtwelt)) {
                // Dieselbe Bindung wie beim Raster, und aus demselben Grund - nur mit
                // einer milderen Folge. Beim Raster kostet der Fehler den Start, weil
                // aus der Marktstadt die Parzellennummern kommen. Hier wird die Welt
                // uebersprungen und der Server laeuft weiter: Eine zweite
                // Stadtfelderwelt bekaeme Stadtfelder und eine Weltgrenze, aber KEIN
                // Freistadtbuch - Felder, die niemand gruenden und niemand schuetzen
                // kann, und ein /warp freistadt, der sie nie findet.
                klagen.add(name.equals(freistadtwelt)
                        ? "welten." + name + ".art muss stadtfelder sein (steht: "
                                + eintrag.getString("art") + ") - uebersprungen."
                                + " freistaedte.welt zeigt auf diese Welt, und ohne"
                                + " Stadtfelder gaebe es dort keine Felder zu vergeben."
                        : "welten." + name + ".art ist stadtfelder, aber die Stadtfelder"
                                + " traegt allein welten." + freistadtwelt
                                + " - uebersprungen. Eine zweite Stadtfelderwelt haette"
                                + " Felder, aber kein Gruendungsbuch und keinen Schutz.");
                continue;
            }
            if (art == Weltangabe.Art.INSELN != name.equals(inselwelt)) {
                // Dieselbe Bindung wie bei den Stadtfeldern und mit derselben milderen
                // Folge: Die Welt wird uebersprungen, der Server laeuft weiter. Eine
                // zweite Inselwelt bekaeme Inseln und eine Weltgrenze, aber KEIN
                // Inselbuch - Felder, die niemand nehmen und niemand schuetzen kann.
                klagen.add(name.equals(inselwelt)
                        ? "welten." + name + ".art muss inseln sein (steht: "
                                + eintrag.getString("art") + ") - uebersprungen."
                                + " inseln.welt zeigt auf diese Welt, und ohne Inselfelder"
                                + " gaebe es dort keine Insel zu nehmen."
                        : "welten." + name + ".art ist inseln, aber die Inselfelder traegt"
                                + " allein welten." + inselwelt + " - uebersprungen. Eine"
                                + " zweite Inselwelt haette Inseln, aber kein Inselbuch"
                                + " und keinen Schutz.");
                continue;
            }
            if (art == Weltangabe.Art.WOLKEN != name.equals(wolkenwelt)) {
                // Dieselbe Bindung wie bei den Inseln und mit derselben milderen Folge.
                // Eine zweite Wolkenwelt bekaeme ein Ankunftsfeld und eine Weltgrenze,
                // aber KEIN Wolkenbuch - Felder, die niemand nehmen und niemand
                // schuetzen kann, und eine Leere, in der jeder baut.
                klagen.add(name.equals(wolkenwelt)
                        ? "welten." + name + ".art muss wolken sein (steht: "
                                + eintrag.getString("art") + ") - uebersprungen."
                                + " wolken.welt zeigt auf diese Welt, und ohne"
                                + " Wolkenfelder gaebe es dort keine Insel zu nehmen."
                        : "welten." + name + ".art ist wolken, aber die Wolkenfelder"
                                + " traegt allein welten." + wolkenwelt
                                + " - uebersprungen. Eine zweite Wolkenwelt haette"
                                + " Felder, aber kein Buch und keinen Schutz.");
                continue;
            }
            World.Environment umgebung = umgebung(eintrag.getString("umgebung", "normal"));
            if (umgebung == null) {
                klagen.add("welten." + name + ".umgebung ist unbekannt ("
                        + eintrag.getString("umgebung") + "). Erlaubt sind normal, nether,"
                        + " ende - uebersprungen.");
                continue;
            }
            welten.add(new Weltangabe(name, umgebung, art,
                    startwert(eintrag, name, klagen), kante(eintrag, name, klagen),
                    eintrag.getString("sprung-bestaetigt", "").trim(),
                    spielmodus(eintrag, name, klagen),
                    premium(eintrag, name, klagen),
                    eintrag.getString("ab-rang", "").trim(),
                    wahrheit(eintrag, name, "reset-je-version", false,
                            klagen),
                    anzeigename(eintrag, name, klagen)));
            nenneUmgezogenesTor(eintrag, name, klagen);
        }
        pruefeStartwerte(welten, klagen);
        return new Ergebnis(welten, klagen);
    }

    /**
     * Der Spielmodus, in dem ein Spieler diese Welt betritt.
     *
     * <p>Vorgabe ist Ueberleben - die Tabelle in Plan Abschnitt 4 fuehrt alle Welten so,
     * ausser Altfurt. Minecraft kennt keinen Spielmodus je Welt; das Plugin setzt ihn beim
     * Betreten.
     */
    private static GameMode spielmodus(ConfigurationSection eintrag, String name,
                                       List<String> klagen) {
        String wort = eintrag.getString("spielmodus");
        if (wort == null) {
            return GameMode.SURVIVAL;
        }
        GameMode modus = switch (wort.trim().toLowerCase(Locale.ROOT)) {
            case "ueberleben", "überleben", "survival" -> GameMode.SURVIVAL;
            case "abenteuer", "adventure" -> GameMode.ADVENTURE;
            case "kreativ", "creative" -> GameMode.CREATIVE;
            case "zuschauer", "spectator" -> GameMode.SPECTATOR;
            default -> null;
        };
        if (modus == null) {
            klagen.add("welten." + name + ".spielmodus ist unbekannt (" + wort + "). Erlaubt"
                    + " sind ueberleben, abenteuer, kreativ, zuschauer - es gilt"
                    + " ueberleben.");
            return GameMode.SURVIVAL;
        }
        return modus;
    }

    /**
     * Nennt eine {@code tor:}-Zeile, die den Umzug nach {@code tore.yml} verpasst
     * hat.
     *
     * <p><b>Eine Einstellung, die nur noch zur Haelfte wirkt, muss es SAGEN.</b>
     * Ohne diese Klage gaebe es den schlimmsten Fall einer Umstellung: Der
     * Betreiber hat ein Tor eingetragen, es steht in der Datei, es sieht richtig
     * aus - und es wirkt nicht. Gesucht wuerde dann im Gelaende.
     *
     * <p>Die Klage nennt den Quader NICHT nach: Sie kann ihn nicht lesen, ohne den
     * ganzen alten Leser zu behalten, und ein halb gelesener Quader waere eine
     * Zahl, auf die sich niemand verlassen darf. Sie nennt stattdessen den Befehl,
     * mit dem das Tor an seinen neuen Platz kommt.
     */
    private static void nenneUmgezogenesTor(ConfigurationSection eintrag,
                                            String name, List<String> klagen) {
        if (!eintrag.contains("tor")) {
            return;
        }
        klagen.add("welten." + name + ".tor wirkt NICHT mehr. Die Tore stehen seit"
                + " dem 25.11.2026 in " + Torbuch.DATEI + " unter "
                + Torbuch.ABSCHNITT + "." + name + " - das Plugin schreibt diese"
                + " Datei selbst, wenn du im Spiel /portal setzen " + name
                + " eingibst. Trag das Tor dort ein und nimm diese Zeile heraus;"
                + " solange sie steht, kommt diese Klage bei jedem Start.");
    }

    /**
     * {@code anzeigename} [08.12.2026, Teil 8 M2]: optional; fehlt er, heisst die Welt in
     * Saetzen wie ihr Schluessel. Leer oder zu lang -> Klage, es gilt der Schluessel.
     */
    static String anzeigename(ConfigurationSection eintrag, String name,
                              List<String> klagen) {
        if (!eintrag.contains("anzeigename", true)) {
            return "";
        }
        String roh = eintrag.getString("anzeigename");
        String text = roh == null ? "" : roh.trim();
        if (text.isEmpty() || text.length() > Weltangabe.ANZEIGENAME_HOECHSTENS) {
            klagen.add("welten." + name + ".anzeigename ist " + (text.isEmpty() ? "leer"
                    : "laenger als " + Weltangabe.ANZEIGENAME_HOECHSTENS + " Zeichen")
                    + " - in Saetzen steht der Schluessel " + name + ".");
            return "";
        }
        return text;
    }

    /**
     * Ob diese Welt nur Mitgliedern offensteht.
     *
     * <p><b>Zwei Faelle, die nicht zusammengehoeren</b> - dasselbe Muster wie bei
     * {@link #spielmodus}: Eine FEHLENDE Zeile heisst offen und wird nicht beklagt,
     * sonst waere jede Welt ohne diese Zeile gesperrt. Ein UNBEKANNTES Wort dagegen
     * wird beklagt - und gilt als gesperrt.
     *
     * <p><b>Warum der Rueckfall hier zu macht und beim Spielmodus nicht:</b> Dort
     * ist Ueberleben der haeufige Fall, hier waere der offene der gefaehrliche.
     * {@code premium: ja} ist genau der Vertipper, der gemeint ist: Bukkit liest
     * jedes Wort ausser {@code true} stumm als {@code false}, und dann steht eine
     * Mitgliederwelt fuer alle offen, ohne dass irgendwo etwas falsch aussieht.
     */
    private static boolean premium(ConfigurationSection eintrag, String name,
                                   List<String> klagen) {
        // Der sichere Rueckfall ist ZU: Wer premium schreibt, hat etwas gemeint,
        // und eine versehentlich offene Mitgliederwelt ist schlimmer als eine
        // versehentlich gesperrte.
        return wahrheit(eintrag, name, "premium", true, klagen);
    }

    /**
     * Ein Ja-Nein-Schalter eines Welteintrags - mit der Klage, die Bukkit nicht hat.
     *
     * <p><b>Drei Faelle, und nur der dritte ist ein Fehler:</b> Ein FEHLENDER
     * Schluessel gibt {@code false} ohne Klage - sonst muesste jede der elf Welten
     * jede Zeile tragen. Ein gelesenes {@code true} oder {@code false} gilt. Ein
     * ANDERES Wort wird beklagt, und dann gilt {@code rueckfall}.
     *
     * <p><b>Warum es diese Methode gibt</b> [26.11.2026]: {@code premium: ja} ist
     * der Vertipper, der gemeint ist - Bukkit liest jedes Wort ausser {@code true}
     * stumm als {@code false}. Mit dem zweiten Schalter ({@code reset-je-version})
     * waere derselbe Leser ein zweites Mal abgeschrieben worden, und eines Tages
     * haette einer von beiden die Klage verloren.
     *
     * @param rueckfall was bei einem UNBEKANNTEN Wort gilt - die sichere Seite,
     *                  und die ist je Schalter eine andere
     */
    private static boolean wahrheit(ConfigurationSection eintrag, String name,
                                    String schluessel, boolean rueckfall,
                                    List<String> klagen) {
        if (!eintrag.contains(schluessel)) {
            return false;
        }
        if (!eintrag.isBoolean(schluessel)) {
            klagen.add("welten." + name + "." + schluessel + " ist weder true"
                    + " noch false (" + eintrag.get(schluessel) + "). Bukkit liest"
                    + " jedes andere Wort stumm als false; hier gilt darum "
                    + rueckfall + ".");
            return rueckfall;
        }
        return eintrag.getBoolean(schluessel);
    }

    /**
     * Der Startwert - oder {@code null}, wenn aus dem Eintrag keiner werden kann.
     *
     * <p>Roh gelesen und nicht mit {@code getLong}, aus demselben Grund wie bei
     * {@link #kante}: Jenes gibt bei allem, was keine Zahl ist, stillschweigend 0
     * zurueck - und 0 ist hier ein GUELTIGER Startwert. Ein Tippfehler waere damit
     * nicht "kein Startwert", sondern ein ganz bestimmtes Gelaende, und niemand
     * saehe es.
     *
     * <p><b>Nur ganze Zahlen, kein Text.</b> Minecraft nimmt im Spielmenue auch
     * Woerter als Startwert und rechnet sie selbst in eine Zahl um; Bukkits
     * {@code WorldCreator.seed} nimmt nur einen {@code long}. Diesen Umweg hier
     * nachzubauen waere eine Abschrift des Spiels - weicht sie eines Tages ab,
     * entsteht aus demselben Wort ein anderes Gelaende, und alle eingemessenen
     * Quader liegen daneben. Darum wird Text beklagt und nicht umgerechnet.
     *
     * <p>Die Welt bleibt in jedem Fall; nur die Wiederholbarkeit faellt weg - wie
     * bei der Kante nur die Grenze.
     */
    private static Long startwert(ConfigurationSection eintrag, String name,
                                  List<String> klagen) {
        Object roh = eintrag.get("startwert");
        if (roh == null) {
            return null;
        }
        String pfad = "welten." + name + ".startwert";
        if (!(roh instanceof Number zahl)) {
            klagen.add(pfad + " ist keine Zahl (" + roh + ") - verworfen, das"
                    + " Gelaende dieser Welt wird gewuerfelt und ist nicht mehr"
                    + " herzustellen. Minecraft nimmt im Menue auch Woerter; hier"
                    + " gehoert eine ganze Zahl hin.");
            return null;
        }
        double wert = zahl.doubleValue();
        // Am TYP und nicht am Nachkommarest - dieselbe Falle wie bei der Kante: YAML
        // macht aus 1.234 eine 1.234, und wer Tausender mit Punkt schreibt, bekommt
        // ein ganz anderes Gelaende als gemeint.
        if (zahl instanceof Double || zahl instanceof Float || wert != Math.floor(wert)) {
            klagen.add(pfad + " ist keine ganze Zahl (" + roh + ") - verworfen. Ein"
                    + " Punkt trennt in YAML keine Tausender, sondern die"
                    + " Nachkommastellen.");
            return null;
        }
        return zahl.longValue();
    }

    /**
     * Klagt ueber zwei Welten, die dasselbe Gelaende bekommen wuerden.
     *
     * <p>Gleicher Startwert UND gleiche Umgebung heisst in Minecraft: dasselbe
     * Gelaende, Block fuer Block. Hochwald und Kornmark waeren dann zwei Namen fuer
     * eine Landschaft - ein Spieler, der von einer in die andere reist, stuende in
     * derselben Gegend, und keine Zeile im Protokoll sagte warum.
     *
     * <p>Nur eine KLAGE und kein Verwerfen: Die Welten entstehen trotzdem, denn
     * zweimal dasselbe Gelaende ist kein Fehler, der etwas kaputt macht. Es ist nur
     * mit Sicherheit nicht gewollt.
     *
     * <p>Die Rasterwelt ist ausgenommen: Ihr Gelaende kommt aus dem
     * {@code MarktstadtGenerator} und nicht aus einem Startwert.
     */
    private static void pruefeStartwerte(List<Weltangabe> welten,
                                         List<String> klagen) {
        for (int i = 0; i < welten.size(); i++) {
            Weltangabe eine = welten.get(i);
            if (!eine.wiederholbar()) {
                continue;
            }
            for (int j = i + 1; j < welten.size(); j++) {
                Weltangabe andere = welten.get(j);
                if (andere.wiederholbar()
                        && eine.startwert().equals(andere.startwert())
                        && eine.umgebung() == andere.umgebung()) {
                    klagen.add("welten." + eine.name() + " und welten."
                            + andere.name() + " haben denselben Startwert ("
                            + eine.startwert() + ") und dieselbe Umgebung - sie"
                            + " bekommen damit DASSELBE Gelaende, Block fuer Block."
                            + " Beide entstehen trotzdem; gewollt ist das mit"
                            + " Sicherheit nicht.");
                }
            }
        }
    }

    /**
     * Die Wunschkante - oder 0, wenn aus dem Eintrag keine werden kann.
     *
     * <p>Roh gelesen und nicht mit {@code getInt}: Das gibt bei allem, was keine Zahl
     * ist, stillschweigend 0 zurueck und kuerzt eine zu grosse Zahl auf etwas
     * Unkenntliches. {@code kante: "6000"} waere dann eine Welt ohne Grenze, in der
     * Spieler beliebig weit hinauslaufen und endlos Gelaende erzeugen - ohne eine Zeile
     * im Protokoll. Und {@code kante: 6.000}, wie die Kommentare dieser Datei selbst
     * Tausender schreiben, liest YAML als 6.
     *
     * <p>Die Welt bleibt in jedem Fall; nur die Grenze faellt weg. Eine Welt wegen eines
     * Tippfehlers in einer Zahl gar nicht anzulegen, naehme den Spielern mehr, als der
     * Tippfehler wert ist.
     */
    private static int kante(ConfigurationSection eintrag, String name,
                             List<String> klagen) {
        Object roh = eintrag.get("kante");
        if (roh == null) {
            return 0;
        }
        String pfad = "welten." + name + ".kante";
        if (!(roh instanceof Number zahl)) {
            klagen.add(pfad + " ist keine Zahl (" + roh + ") - verworfen, die Welt"
                    + " entsteht ohne Grenze aus dieser Zeile. Anfuehrungszeichen machen"
                    + " aus einer Zahl Text.");
            return 0;
        }
        double wert = zahl.doubleValue();
        // Am TYP und nicht am Nachkommarest: YAML macht aus 6.000 eine 6.0, und die ist
        // ganzzahlig. Gemeint war aber 6000 - die Kommentare dieser Datei schreiben
        // Tausender selbst mit Punkt. Eine Fliesskommazahl entsteht in YAML nur dort, wo
        // ein Punkt oder ein Exponent steht; als Kante war sie nie gemeint.
        if (zahl instanceof Double || zahl instanceof Float || wert != Math.floor(wert)) {
            klagen.add(pfad + " ist keine ganze Zahl (" + roh + ") - verworfen. Ein Punkt"
                    + " trennt in YAML keine Tausender, sondern die Nachkommastellen:"
                    + " aus 6.000 wird 6.");
            return 0;
        }
        if (wert == 0.0) {
            return 0;
        }
        if (!Grenzregel.brauchbar((long) wert)) {
            klagen.add(pfad + " ist " + (long) wert + " - verworfen, die Welt entsteht"
                    + " ohne Grenze. Erlaubt sind " + Grenzregel.MINDESTKANTE + " bis "
                    + (long) Grenzregel.HOECHSTMASS + ": weniger waere kein Rand, sondern"
                    + " ein Kaefig, mehr nimmt Minecraft nicht an.");
            return 0;
        }
        return (int) wert;
    }

    /**
     * Klagt ueber jede Welt, die das Plugin mitbringt, aber in der Datei des Betreibers
     * nicht steht.
     *
     * <p>{@code saveDefaultConfig()} schreibt eine vorhandene Datei nie um. Auf einem
     * Server, der schon lief, fehlen neue Eintraege also - und {@code getKeys} mischt die
     * Vorgaben aus der Jar nicht ein, {@code getString} fuer einen einzelnen Schluessel
     * aber doch. Ohne diese Klage heisst das: Die Marktstadt entsteht, weil ihre Art
     * stumm aus der Jar kommt, die sieben anderen Welten entstehen nicht, und im
     * Protokoll steht kein Wort darueber - ein unauffaelliger Start, in dem sieben
     * Welten fehlen.
     */
    private static void nenneFehlende(ConfigurationSection abschnitt, List<String> klagen) {
        ConfigurationSection vorgabe = abschnitt.getDefaultSection();
        if (vorgabe == null) {
            return;
        }
        Set<String> vorhanden = abschnitt.getKeys(false);
        for (String name : vorgabe.getKeys(false)) {
            if (!vorhanden.contains(name)) {
                klagen.add("welten." + name + " bringt das Plugin mit, aber in deiner"
                        + " config.yml steht der Eintrag nicht - diese Welt entsteht"
                        + " NICHT. Eine vorhandene Datei wird beim Update nie"
                        + " ueberschrieben; der Block muss von Hand uebernommen werden.");
            }
        }
    }

    /**
     * Die Zeichen, die ein {@code NamespacedKey} annimmt.
     *
     * <p>Hier geprueft und nicht erst beim Anlegen: Bukkit wirft dort, und zwar mitten im
     * Start, nachdem andere Welten schon stehen.
     */
    private static boolean gueltigerName(String name) {
        if (name.isEmpty()) {
            return false;
        }
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            boolean erlaubt = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
                    || c == '_' || c == '.' || c == '-';
            if (!erlaubt) {
                return false;
            }
        }
        return true;
    }

    /**
     * Die Weltart zu ihrem Namen in der Datei, oder {@code null}.
     *
     * <p>Paketsichtbar, weil {@code FreimarkenPlugin.lieseWirtschaft} dieselbe
     * Umwandlung braucht: Die Weltregeln werden gelesen, BEVOR die Welten entstehen,
     * und muessen trotzdem wissen, in welcher Welt gebaut wird. Ein zweiter Parser
     * dort haette eine andere Liste von Namen gekannt - und die Grenzregel waere
     * genau in der Welt beklagt worden, in der sie wirkt.
     */
    static Weltangabe.Art art(String wort) {
        if (wort == null) {
            return null;
        }
        return switch (wort.trim().toLowerCase(Locale.ROOT)) {
            case "raster" -> Weltangabe.Art.RASTER;
            case "gewoehnlich", "gewöhnlich" -> Weltangabe.Art.GEWOEHNLICH;
            case "leer" -> Weltangabe.Art.LEER;
            case "flach" -> Weltangabe.Art.FLACH;
            case "stadtfelder" -> Weltangabe.Art.STADTFELDER;
            case "inseln" -> Weltangabe.Art.INSELN;
            case "wolken" -> Weltangabe.Art.WOLKEN;
            default -> null;
        };
    }

    private static World.Environment umgebung(String wort) {
        if (wort == null) {
            return null;
        }
        return switch (wort.trim().toLowerCase(Locale.ROOT)) {
            case "normal", "oberwelt" -> World.Environment.NORMAL;
            case "nether" -> World.Environment.NETHER;
            case "ende", "end" -> World.Environment.THE_END;
            default -> null;
        };
    }
}
