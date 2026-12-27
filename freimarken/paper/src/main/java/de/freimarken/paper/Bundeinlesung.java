package de.freimarken.paper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.logging.Logger;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Die Bundschilder einer neu eingespielten Altfurt-Welt - beim Start, ohne dass jemand
 * am Markt {@code /shop bund einlesen} tippt [R59].
 *
 * <p><b>Warum beim Start und nicht beim Einspielen:</b> Eingespielt wird die Welt vom
 * Manager, waehrend der Server AUS ist. Shops entstehen aber nur im Plugin (Datenbank,
 * Schild, Wachs), und das laeuft erst nach dem Start. Der Manager hinterlaesst darum
 * einen Abdruck der Lieferung ({@value #BAUSEITE_STAND}); dieser Lauf merkt sich, fuer
 * welchen Abdruck er zuletzt eingelesen hat ({@value #EIGENER_STAND}). Weichen die zwei
 * ab, ist die Welt neu - und nur dann wird gelesen. Ein gewoehnlicher Neustart kostet so
 * nichts.
 *
 * <p><b>Neue Regeln lesen auch neu ein [26.12.2026].</b> Zum Abdruck gehoert das Kennzeichen
 * der Bundesmarkt-Regeln ({@code Marktwerte.regelkennung}): Gibt der Betreiber eine Ware
 * frei, werden die bis dahin abgewiesenen Schilder beim naechsten Start zu Staenden - ohne
 * dass jemand am Markt den Befehl tippt. Dasselbe gilt fuer die Preisliste
 * ({@code bundesmarkt.grundpreise}): Die Staende richten sich danach, auch gleich nach
 * {@code /freimarken neuladen}.
 *
 * <p><b>Der Stand wird nur nach einem VOLLSTAENDIGEN Lauf gemerkt.</b> Fehlt eine Welt,
 * ist ein Ort fehlerhaft, stoert die Datenbank oder gibt es gar keine Orte, bleibt er
 * stehen, und der naechste Start versucht es wieder. Das ist ungefaehrlich: Ein Schild,
 * an dem schon ein Shop haengt, uebergeht der Kern ohnehin. Gewoehnliche Absagen (keine
 * Kiste, Preis ueber dem Lohn) sind dagegen ein Ergebnis und kein Fehler - sie stehen im
 * Startbericht, und ein zweiter Lauf saehe dasselbe.
 *
 * <p>Ohne Bukkit-Server pruefbar: Welten, Leser und Absagegrund kommen als Nahtstellen
 * herein (BundeinlesungTest).
 */
final class Bundeinlesung {

    /** Die Orte - je Ort ein Name mit welt, x, y, z und radius. Die Bauseite setzt sie. */
    static final String PFAD_ORTE = "shop.bund-einlesen.orte";

    /** Der Abdruck der eingespielten Lieferung - schreibt der Manager (BAUSEITE_STAND). */
    static final String BAUSEITE_STAND = "bauseite-stand.txt";

    /**
     * Der Abdruck einer Ruecklieferung aus der Wartungspause - schreibt der Manager, wenn
     * er die bearbeitete Welt eingespielt hat. Sie ersetzt Altfurt, ohne dass sich die
     * Lieferung aendert; ohne diese Datei saehe dieser Lauf die neuen Schilder nie.
     */
    static final String RUECKGABE_STAND = "welt-rueckgabe.txt";

    /** Wofuer zuletzt vollstaendig eingelesen wurde - schreibt nur dieser Lauf. */
    static final String EIGENER_STAND = "bundschilder-stand.txt";

    /** Derselbe Hoechstwert wie beim Befehl {@code /shop bund einlesen <radius>}. */
    static final int HOECHSTER_RADIUS = 64;

    /**
     * Ein Weltname, wie {@code welten:} ihn fuehrt - ohne Namensraum. Geprueft, weil
     * {@code eigeneWelt} daraus einen NamespacedKey baut, und der wirft bei jedem anderen
     * Zeichen: Ein Tippfehler in der Bauseite braeche sonst den ganzen Startlauf ab statt
     * eines Ortes.
     */
    static final String WELTNAME = "[a-z0-9][a-z0-9_-]*";

    /** Der Namensraum der eigenen Welten - "freimarken:altfurt" meint altfurt. */
    private static final String NAMENSRAUM = "freimarken:";

    /** Ein Kasten um eine Mitte - der Radius gilt in alle sechs Richtungen. */
    record Ort(String name, String welt, int x, int y, int z, int radius) {
    }

    /** Eine Welt nach ihrem kurzen Namen aus der config.yml - {@code null}, wenn sie fehlt. */
    interface Welten {
        World von(String name);
    }

    /** Der Kern der Shopwache ohne Spieler - {@code null}, wenn es keine Shops gibt. */
    interface Leser {
        Shopwache.Einlesung liesEin(World welt, int x, int y, int z, int radius);
    }

    /**
     * Baut die Bundshops im Kasten ab, die nicht mehr zur Welt passen
     * ({@code Shopwache.raeumeAlteBundshops}) - die Zahl der abgebauten. Wirft, wenn die
     * Datenbank schweigt.
     */
    interface Raeumer {
        int raeume(World welt, int x, int y, int z, int radius);
    }

    /** Der Grund einer Absage in einem Satz - derselbe, den der Befehl nennt. */
    interface Grund {
        String von(Shopwache.Absage absage);
    }

    private Bundeinlesung() {
    }

    /**
     * Liest die Orte - ein fehlerhafter Eintrag faellt mit Klage weg, der Rest gilt.
     *
     * <p>Dieselbe Form wie {@code seehandel.haefen}: benannte Eintraege. Eine YAML-Liste
     * wird mit Klage abgewiesen und nicht still uebergangen - sonst laese der Betreiber
     * "Orte leer" und suchte den Fehler an der falschen Stelle.
     */
    static List<Ort> orte(ConfigurationSection wurzel, List<String> klagen) {
        List<Ort> liste = new ArrayList<>();
        if (wurzel.isList(PFAD_ORTE)) {
            klagen.add(PFAD_ORTE + " ist eine Liste - erwartet sind benannte Eintraege"
                    + " (markt: {welt: altfurt, x: 0, y: -53, z: 28, radius: 60}).");
            return liste;
        }
        ConfigurationSection teil = wurzel.getConfigurationSection(PFAD_ORTE);
        if (teil == null) {
            return liste;
        }
        for (String name : teil.getKeys(false)) {
            String pfad = PFAD_ORTE + "." + name;
            ConfigurationSection o = teil.getConfigurationSection(name);
            if (o == null || !o.isString("welt") || o.getString("welt").isBlank()
                    || !o.isInt("x") || !o.isInt("y") || !o.isInt("z")
                    || !o.isInt("radius")) {
                klagen.add(pfad + " braucht welt, x, y, z und radius (ganze Zahlen) -"
                        + " uebersprungen.");
                continue;
            }
            int radius = o.getInt("radius");
            if (radius < 1 || radius > HOECHSTER_RADIUS) {
                klagen.add(pfad + ".radius ist " + radius + " - erlaubt 1 bis "
                        + HOECHSTER_RADIUS + "; uebersprungen.");
                continue;
            }
            String welt = o.getString("welt").trim().toLowerCase(Locale.ROOT);
            if (welt.startsWith(NAMENSRAUM)) {
                welt = welt.substring(NAMENSRAUM.length());
            }
            if (!welt.matches(WELTNAME)) {
                klagen.add(pfad + ".welt '" + welt + "' ist kein Weltname (a-z, 0-9, _ und -,"
                        + " wie unter welten:) - uebersprungen.");
                continue;
            }
            liste.add(new Ort(name, welt, o.getInt("x"), o.getInt("y"), o.getInt("z"),
                    radius));
        }
        return liste;
    }

    /**
     * Der Lauf im ersten Takt nach dem Start - synchron im Hauptfaden, ein Ort nach dem
     * anderen.
     *
     * @param ordner der Plugin-Ordner (plugins/Freimarken)
     * @param klagen die Klagen aus {@link #orte}; eine Klage haelt den Stand zurueck
     * @param regeln das Kennzeichen der Bundesmarkt-Regeln ({@code Marktwerte.regelkennung})
     * @param leser   der Kern der Shopwache - {@code null}, wenn es keine Shops gibt
     * @param raeumer baut vor dem Lesen veraltete Bundshops ab - {@code null} wie leser
     * @return ob eingelesen UND der Stand gemerkt wurde
     */
    static boolean beimStart(Path ordner, List<Ort> orte, List<String> klagen,
            String regeln, Welten welten, Leser leser, Raeumer raeumer, Grund grund,
            Logger protokoll) {
        String bauseite = lies(ordner.resolve(BAUSEITE_STAND));
        String rueckgabe = lies(ordner.resolve(RUECKGABE_STAND));
        boolean ohneBauseite = bauseite == null || bauseite.isEmpty();
        boolean ohneRueckgabe = rueckgabe == null || rueckgabe.isEmpty();
        if (ohneBauseite && ohneRueckgabe) {
            // Weder Lieferung noch Ruecklieferung eingespielt - nichts kann neu sein.
            return false;
        }
        // Eine Ruecklieferung loest auch ohne bauseite-stand.txt aus [R59-Pruefung]: Kam
        // Altfurt einmal von Hand auf den Server, saehe der Lauf sonst die Schilder der
        // bearbeiteten Welt nie. "-" steht dann fuer die fehlende Bauseite.
        String ausloeser = (ohneRueckgabe ? bauseite
                : (ohneBauseite ? "-" : bauseite) + "\n" + rueckgabe) + "\nregeln " + regeln;
        String gemerkt = lies(ordner.resolve(EIGENER_STAND));
        if (ausloeser.equals(gemerkt)) {
            return false;
        }
        if (leser == null || raeumer == null) {
            protokoll.warning("Bundschilder: Altfurt oder der Bundesmarkt ist neu, aber in diesem Lauf"
                    + " gibt es keine Kistenshops (siehe die Zeile der Kistenshops) - nichts"
                    + " eingelesen. Der naechste Start versucht es wieder.");
            return false;
        }
        boolean vollstaendig = true;
        for (String klage : klagen) {
            protokoll.warning("Bundschilder: " + klage);
            vollstaendig = false;
        }
        if (orte.isEmpty()) {
            protokoll.warning("Bundschilder: Altfurt oder der Bundesmarkt ist neu, aber " + PFAD_ORTE
                    + " nennt keinen Ort - nichts eingelesen. Abhilfe: die Orte in"
                    + " config-altfurt.yml der Lieferung eintragen (der Installer setzt sie)"
                    + " oder am Markt /shop bund einlesen " + HOECHSTER_RADIUS + " tippen.");
            return false;
        }
        for (Ort ort : orte) {
            vollstaendig &= liesOrt(ort, welten, leser, raeumer, grund, protokoll);
        }
        if (!vollstaendig) {
            protokoll.warning("Bundschilder: nicht alles eingelesen - der Stand bleibt"
                    + " ungemerkt, der naechste Start versucht es wieder (ein Schild mit"
                    + " passendem Shop uebergeht er).");
            return false;
        }
        try {
            Files.writeString(ordner.resolve(EIGENER_STAND), ausloeser + "\n",
                    StandardCharsets.UTF_8);
        } catch (IOException fehler) {
            protokoll.warning("Bundschilder: eingelesen, aber " + EIGENER_STAND + " liess"
                    + " sich nicht schreiben (" + fehler.getClass().getSimpleName() + ") -"
                    + " der naechste Start liest noch einmal ein und uebergeht dabei, was"
                    + " schon steht.");
            return false;
        }
        return true;
    }

    /**
     * Ein Ort: Chunks laden, veraltete Bundshops abbauen, einlesen, eine Zeile. Ob er
     * vollstaendig gelesen wurde.
     *
     * <p>Abbauen VOR dem Einlesen: Das Einlesen uebergeht jedes Schild, an dem schon ein
     * Shop haengt - ein neu geliefertes Schild an alter Stelle bekaeme sonst nie seinen
     * neuen Preis. Alles im try, auch die Weltsuche: Ein Wurf soll diesen Ort kosten und
     * nicht die uebrigen.
     */
    private static boolean liesOrt(Ort ort, Welten welten, Leser leser, Raeumer raeumer,
            Grund grund, Logger protokoll) {
        String wo = "(" + ort.welt() + " " + ort.x() + " " + ort.y() + " " + ort.z() + " "
                + ort.radius() + ")";
        Shopwache.Einlesung einlesung;
        World welt;
        try {
            welt = welten.von(ort.welt());
            if (welt == null) {
                protokoll.warning("Bundschilder: Welt " + ort.welt() + " ist nicht geladen -"
                        + " Ort " + ort.name() + " nicht eingelesen " + wo + ".");
                return false;
            }
            ladeChunks(welt, ort);
            int abgebaut = raeumer.raeume(welt, ort.x(), ort.y(), ort.z(), ort.radius());
            if (abgebaut > 0) {
                protokoll.info("Bundschilder: " + abgebaut + " alte Bundshops abgebaut -"
                        + " ihr Schild fehlt oder lautet anders " + wo + ".");
            }
            einlesung = leser.liesEin(welt, ort.x(), ort.y(), ort.z(), ort.radius());
        } catch (RuntimeException fehler) {
            protokoll.warning("Bundschilder: Ort " + ort.name() + " gescheitert ("
                    + fehler.getClass().getSimpleName() + ") " + wo + ".");
            return false;
        }
        if (einlesung == null) {
            protokoll.warning("Bundschilder: Ort " + ort.name() + " - keine Kistenshops in"
                    + " diesem Lauf " + wo + ".");
            return false;
        }
        String zeile = "Bundschilder eingelesen: " + einlesung.neu() + " neu, "
                + einlesung.absagen().size() + " abgesagt " + wo;
        if (einlesung.absagen().isEmpty()) {
            protokoll.info(zeile);
        } else {
            protokoll.warning(zeile);
        }
        if (!einlesung.gestellt().isEmpty()) {
            // Die Datenbank kennt den neuen Preis schon. Stuerzte der Server ab, bevor die
            // Welt gespeichert ist, staende auf dem Schild fuer immer der alte - der Stand
            // waere gemerkt und kein Lauf kaeme wieder. Selten (nur bei neuen Preisen).
            welt.save();
            List<String> teile = new ArrayList<>();
            for (Shopwache.Preisstellung s : einlesung.gestellt()) {
                teile.add(s.ware() + " " + s.vorher() + " -> " + s.jetzt());
            }
            protokoll.info("  Ankaufpreise gestellt (" + teile.size() + "): "
                    + String.join(", ", teile) + ".");
        }
        boolean gestoert = false;
        List<Shopwache.Absage> absagen = einlesung.absagen();
        for (Shopwache.Absage absage : absagen.subList(0,
                Math.min(Shoptext.HOECHSTENS_ABSAGEN, absagen.size()))) {
            protokoll.warning("  Absage bei " + absage.x() + "/" + absage.y() + "/"
                    + absage.z() + ": " + grund.von(absage));
        }
        if (absagen.size() > Shoptext.HOECHSTENS_ABSAGEN) {
            protokoll.warning("  ... und " + (absagen.size() - Shoptext.HOECHSTENS_ABSAGEN)
                    + " weitere - am Ort /shop bund einlesen " + ort.radius()
                    + " nennt sie wieder.");
        }
        for (Shopwache.Absage absage : absagen) {
            // Eine STOERUNG ist kein Ergebnis: Mit lesbarer Datenbank waere aus dem
            // Schild ein Shop geworden. Also kein Stand - der naechste Start versucht es.
            gestoert |= absage.anlage().bescheid() == Shopbuch.Bescheid.GESTOERT;
        }
        return !gestoert;
    }

    /**
     * Laedt die Chunks des Kastens - OHNE Gelaende zu erzeugen.
     *
     * <p>Ein Chunk, den es in der gelieferten Welt nicht gibt, traegt auch kein Schild; ihn
     * zu erzeugen, schriebe nur neues Land neben die Stadt. Synchron, weil der Kern danach
     * im selben Takt liest und nur geladene Chunks ansieht.
     */
    private static void ladeChunks(World welt, Ort ort) {
        for (int cx = (ort.x() - ort.radius()) >> 4; cx <= (ort.x() + ort.radius()) >> 4;
                cx++) {
            for (int cz = (ort.z() - ort.radius()) >> 4;
                    cz <= (ort.z() + ort.radius()) >> 4; cz++) {
                if (!welt.isChunkLoaded(cx, cz)) {
                    welt.loadChunk(cx, cz, false);
                }
            }
        }
    }

    /** Der Inhalt einer Merkdatei ohne Rand - {@code null}, wenn es sie nicht gibt. */
    private static String lies(Path datei) {
        try {
            return Files.readString(datei, StandardCharsets.UTF_8).strip();
        } catch (NoSuchFileException fehler) {
            return null;
        } catch (IOException fehler) {
            // Unlesbar zaehlt wie fehlend: Fuer die Bauseite heisst das "nichts tun", fuer
            // den eigenen Stand "noch einmal einlesen" - beides die harmlose Richtung.
            return null;
        }
    }
}
