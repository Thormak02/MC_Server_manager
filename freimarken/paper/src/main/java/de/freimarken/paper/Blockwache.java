package de.freimarken.paper;

import de.freimarken.kern.Blockbuchwerte;
import de.freimarken.kern.Blockort;
import de.freimarken.kern.Blocktat;
import de.freimarken.kern.Blockzeile;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.json.JSONComponentSerializer;
import org.bukkit.DyeColor;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.Sign;
import org.bukkit.block.sign.Side;
import org.bukkit.block.sign.SignSide;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.BlockSpreadEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;

/**
 * Schreibt auf, wer wo was getan hat - drei Haken fuer die Moderation.
 *
 * <p><b>{@link EventPriority#MONITOR} OHNE {@code ignoreCancelled}</b>, und das ist genau
 * umgekehrt zu {@link Verdienstwache} und {@link Setzwache}. Jene wollen nur die
 * gelungenen Taten sehen - sie zahlen Geld, und fuer eine abgebrochene Tat darf nichts
 * fliessen. Dieses Buch will BEIDES: Ein Dutzend abgewiesener Versuche an einer fremden
 * Parzelle in zwei Minuten ist der Fund, nach dem die Moderation sucht, und es ist ein
 * Fund, bei dem nichts passiert ist. MONITOR ist dabei die Stelle, an der der Ausgang
 * feststeht - nach dem Schutz und nach jedem anderen Hoerer, der noch abbrechen koennte.
 *
 * <p><b>Die Welt wird ZUERST gefragt</b>, vor allem anderen. Nach Kosten geordnet, wie
 * bei {@link Verdienstwache}: Ein Block in einer Welt ohne Blockbuch kostet damit genau
 * einen Nachschlag in einer kleinen Karte - kein Objekt, keine Zeichenkette, kein
 * Stapeleintrag.
 *
 * <p><b>Die Einstellungen sind FEST und nicht neuladbar.</b> Anders als bei den Preisen,
 * und mit Grund: Diese Wache haengt an keinem {@code Wirtschaftsstand}. Was aufgeschrieben
 * wird, aendert sich im Betrieb nicht sinnvoll - ein Neuladen mitten im Lauf hinterliesse
 * ein Buch, dessen Luecken niemand erklaeren kann. Der Leser sagt im Startbericht
 * ausdruecklich, dass eine Aenderung einen Neustart braucht.
 *
 * <p><b>Beim Benutzen sind drei Tore noetig</b>, und jedes schliesst etwas anderes:
 * <ul>
 *   <li><b>Nur der Rechtsklick auf einen Block.</b> Der Linksklick ist der Beginn eines
 *       Abbaus, und der hat seinen eigenen Haken - sonst stuende jeder angeschlagene Block
 *       zweimal im Buch.</li>
 *   <li><b>Nur die Haupthand.</b> {@link PlayerInteractEvent} feuert fuer BEIDE Haende,
 *       und ohne dieses Tor stuende jede Tuer zweimal im Buch, auf die Millisekunde
 *       gleich. Das ist die unangenehmste Sorte Fehler: Die Zeilen sehen echt aus, und
 *       wer sie zaehlt, kommt auf das Doppelte.</li>
 *   <li><b>Nur ein Block aus {@link Blockbuchwerte#PFAD_BENUTZBAR}.</b> Dieses Tor steht
 *       nicht hier, sondern in der Regel - aber es ist das wichtigste: Ohne es schriebe
 *       jeder Rechtsklick auf Erde eine Zeile, und wer mit einem Block in der Hand baut,
 *       erzeugt beides - einen Rechtsklick UND eine Setzung, also zwei Zeilen fuer eine
 *       Tat. Eine Liste in der Datei und nicht {@code Material.isInteractable()}: Jene
 *       Frage ist in Bukkit veraltet, und sie haelt auch jedes Gartentor fuer
 *       interessant.</li>
 * </ul>
 */
final class Blockwache implements Listener {

    /**
     * Wie oft der Zeitgeber schlaegt - jede Sekunde.
     *
     * <p>Dieselbe Zahl wie bei {@link Verdienstwache#TAKT_TICKS} und aus demselben Grund:
     * Nicht jeden Tick, denn der Schlag ist ein Schreibzug ueber das Netz. Nicht je
     * Minute, denn dann stuende bis zu eine Minute Spielgeschehen nur im
     * Arbeitsspeicher, und ein Serverabsturz naehme sie mit.
     */
    static final long TAKT_TICKS = 20L;

    /**
     * Woher der Zeitgeber kommt.
     *
     * <p>Ein Fingerbreit Naht und kein Rahmenwerk - dieselbe Bauart wie
     * {@link Verdienstwache.Taktquelle}. Eine EIGENE Schnittstelle und nicht jene
     * geteilt: Das Blockbuch soll nicht an der Verdienstrechnung haengen. Zwei Bereiche,
     * die sich eine Schnittstelle teilen, teilen sich bald mehr, und dann kann man den
     * einen nicht ohne den anderen pruefen.
     */
    interface Taktquelle {

        /**
         * Stellt den Zeitgeber.
         *
         * @param schlag       was jeden Takt zu tun ist
         * @param abstandTicks wie viele Ticks zwischen zwei Schlaegen liegen
         * @return was diesen Zeitgeber wieder abmeldet - nie {@code null}
         */
        Runnable stelle(Runnable schlag, long abstandTicks);
    }

    private final Taktquelle taktquelle;
    private final Blockbuch buch;
    private final Blockbuchwerte werte;
    private final Clock uhr;
    private final Logger protokoll;

    /** Was den laufenden Zeitgeber abmeldet - und zugleich, DASS einer laeuft. */
    private Runnable abmelden;

    /**
     * Der Farmschutz [R49 Plan 2.9] - was er anhaelt, schreibt keine Zeile. Gesetzt vom
     * Plugin beim Start; ohne ihn (Proben, Start abgebrochen) wird nichts ausgenommen.
     */
    private volatile Farmschutz farmschutz;

    Blockwache(Taktquelle taktquelle, Blockbuch buch, Blockbuchwerte werte, Clock uhr,
               Logger protokoll) {
        if (taktquelle == null || buch == null || werte == null || uhr == null
                || protokoll == null) {
            throw new IllegalArgumentException("Taktquelle, Buch, Werte, Uhr und"
                    + " Protokoll sind Pflicht");
        }
        this.taktquelle = taktquelle;
        this.buch = buch;
        this.werte = werte;
        this.uhr = uhr;
        this.protokoll = protokoll;
    }

    /**
     * Stellt den Zeitgeber, der schreibt.
     *
     * <p>Im Hauptfaden und nicht nebenlaeufig - das besorgt die {@link Taktquelle}, die
     * das Plugin mitgibt: Die Datenschicht haelt EINE Verbindung, und MariaKasse schaltet
     * darauf {@code autoCommit} um. Ein zweiter Faden committete dort die halbe Buchung
     * des Hauptfadens mit.
     */
    void starte() {
        if (abmelden != null) {
            throw new IllegalStateException("Dieser Zeitgeber steht schon. Ein zweiter"
                    + " schriebe denselben Stapel zweimal - und weil das Blockbuch keinen"
                    + " eindeutigen Schluessel hat, stuende dann jede Tat doppelt darin,"
                    + " ohne dass etwas davor warnt.");
        }
        Runnable gestellt = taktquelle.stelle(this::schlag, TAKT_TICKS);
        if (gestellt == null) {
            throw new IllegalStateException("Die Taktquelle hat keinen Zeitgeber"
                    + " geliefert. Ohne ihn wird nie geschrieben, und beende() koennte"
                    + " nichts abmelden.");
        }
        abmelden = gestellt;
    }

    /**
     * Meldet den Zeitgeber ab und schreibt ALLES - in dieser Reihenfolge.
     *
     * <p>Erst abmelden, dann schreiben: Sonst kaeme mitten im letzten Schreibzug noch ein
     * Schlag dazu. Und VOR {@code datenbank.close()}, sonst waere die letzte Sekunde
     * Spielgeschehen verloren - dieselbe Reihenfolge wie bei
     * {@link Verdienstwache#beende}.
     */
    void beende() {
        if (abmelden != null) {
            abmelden.run();
            abmelden = null;
        }
        // Das letzte Trichterfenster zuerst [A43n] - sonst ginge es beim Abschalten verloren.
        buch.schliesseTrichter(uhr.instant(), true);
        int offen = buch.imStapel();
        int geschrieben = buch.gibAb();
        if (offen > 0) {
            protokoll.info("Beim Abschalten noch " + geschrieben + " von " + offen
                    + " Blockzeilen geschrieben.");
        }
    }

    private void schlag() {
        buch.schliesseTrichter(uhr.instant(), false);
        buch.gibAb();
    }

    /** Den Farmschutz hereingeben [R49] - seine angehaltenen Ereignisse bleiben aus dem Buch. */
    void gibFarmschutz(Farmschutz fassade) {
        farmschutz = fassade;
    }

    /** Ob der Farmschutz dieses Ereignis angehalten hat - dann keine Zeile [R49 Plan 2.9]. */
    private boolean vomFarmschutz(org.bukkit.event.Event ereignis) {
        Farmschutz f = farmschutz;
        return f != null && f.hatAngehalten(ereignis);
    }

    /** Ein gesetzter Block - der GESETZTE zaehlt, nicht der, auf den geklickt wurde. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void beimSetzen(BlockPlaceEvent ereignis) {
        // getBlockPlaced und nicht getBlockAgainst: Gefragt wird, was jetzt dasteht.
        // Bei einem Eimer Wasser ist das Wasser der Block, und das ist die Angabe, die
        // jemand sucht, der eine geflutete Parzelle vor sich hat.
        halteFest(ereignis.getPlayer(), ereignis.getBlockPlaced(), Blocktat.SETZEN,
                !ereignis.isCancelled(), ueberbautenZustandVon(ereignis));
    }

    /**
     * Ein ausgegossener Eimer [D40] - Wasser, Lava oder Pulverschnee eines SPIELERS.
     *
     * <p><b>Ein Eimer loest KEIN {@link BlockPlaceEvent} aus</b>, sondern
     * {@code PlayerBucketEmptyEvent}; vorher stand darum keine Zeile im Buch, und ein
     * Lavastrom eines Griefers liess sich nicht zuruecknehmen. Jetzt ist es eine SETZEN-Zeile
     * auf den Quellblock; der Rueckweg setzt den Vorzustand, und ohne Quelle versiegt der
     * Fluss von selbst. Der Name kommt aus dem Eimer und nicht aus dem Block: Auf MONITOR
     * steht dort noch der alte Block.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void beimAusgiessen(PlayerBucketEmptyEvent ereignis) {
        Block ziel = ereignis.getBlock();
        halteFest(ereignis.getPlayer().getUniqueId(), ziel, Blocktat.SETZEN,
                !ereignis.isCancelled(), fluessigkeitAus(ereignis.getBucket()),
                zustandVon(ziel));
    }

    /**
     * Ein GESCHOEPFTER Eimer [D40] - das Gegenstueck zu {@link #beimAusgiessen}: Wer einen
     * fremden Teich, eine Lavaquelle oder ein wassergefuelltes Bauteil leerschoepft, steht
     * als ABBAU mit dem Vorzustand im Buch (Quelle bzw. {@code waterlogged=true}), und der
     * Rueckweg setzt ihn zurueck.
     *
     * <p>Nur echte Fluessigkeit: Das Melken einer Kuh kommt ueber dasselbe Ereignis (mit
     * Milch im Ergebnis) und aendert keinen Block.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void beimSchoepfen(PlayerBucketFillEvent ereignis) {
        Block quelle = ereignis.getBlockClicked();
        if (ereignis.getItemStack() != null
                && ereignis.getItemStack().getType() == Material.MILK_BUCKET) {
            return;
        }
        if (!traegtFluessigkeit(quelle)) {
            return;
        }
        halteFest(ereignis.getPlayer(), quelle, Blocktat.ABBAUEN, !ereignis.isCancelled(),
                zustandVon(quelle));
    }

    /** Ob hier etwas zum Schoepfen steht: Wasser, Lava, Pulverschnee oder Waterlogged. */
    private static boolean traegtFluessigkeit(Block block) {
        Material art = block.getType();
        if (art == Material.WATER || art == Material.LAVA || art == Material.POWDER_SNOW) {
            return true;
        }
        return block.getBlockData() instanceof org.bukkit.block.data.Waterlogged nass
                && nass.isWaterlogged();
    }

    /** Was ein Eimer ausgiesst, als Blockname - Fischeimer giessen Wasser aus. */
    static String fluessigkeitAus(Material eimer) {
        if (eimer == Material.LAVA_BUCKET) {
            return "lava";
        }
        if (eimer == Material.POWDER_SNOW_BUCKET) {
            return "powder_snow";
        }
        return "water";
    }

    /**
     * Ein abgebauter Block - sein Name, wie er VOR dem Abbau dastand.
     *
     * <p>Im Ereignis gelesen und nicht danach: Hinterher steht dort Luft, und die
     * beantwortet keine Frage. Das ist der Grund, warum diese Zeile hier entsteht und
     * nicht im Takt.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void beimAbbauen(BlockBreakEvent ereignis) {
        halteFest(ereignis.getPlayer(), ereignis.getBlock(), Blocktat.ABBAUEN,
                !ereignis.isCancelled(), zustandVon(ereignis.getBlock()));
    }

    /**
     * Ein benutzter Block - Tuer, Knopf, Hebel, Truhe, Ofen.
     *
     * <p>Der Ausgang kommt aus {@link PlayerInteractEvent#useInteractedBlock()} und nicht
     * aus {@code isCancelled()}. Dieses Ereignis traegt zwei Ergebnisse - eines fuer den
     * Block, eines fuer den Gegenstand in der Hand -, und gefragt wird das BLOCKergebnis:
     * Wer mit einem unerlaubten Werkzeug eine erlaubte Truhe oeffnet, hat die Truhe
     * geoeffnet.
     *
     * <p><b>Die beiden sind in Bukkit allerdings DASSELBE, und das ist gemessen</b>
     * (Einspritzung B13 am 09.11.2026): {@code isCancelled()} liest genau dieses
     * Blockergebnis, ein Tausch bleibt also wirkungslos, und alle 2.516 Proben blieben
     * gruen. Hier stand einmal die Begruendung, {@code isCancelled()} sei schon bei
     * verweigertem GEGENSTAND wahr - das ist falsch. Was bleibt, ist ein handfesterer
     * Grund: {@code isCancelled()} ist bei diesem Ereignis VERALTET, und dieses Projekt
     * uebersetzt mit {@code -Xlint:all} ohne Warnung und ohne ein einziges
     * {@code SuppressWarnings}.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void beimBenutzen(PlayerInteractEvent ereignis) {
        if (ereignis.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        if (ereignis.getHand() != EquipmentSlot.HAND) {
            // Das Ereignis feuert fuer BEIDE Haende. Ohne dieses Tor stuende jede Tuer
            // zweimal im Buch, auf die Millisekunde gleich - Zeilen, die echt aussehen,
            // und eine Zaehlung, die das Doppelte ergibt.
            return;
        }
        Block block = ereignis.getClickedBlock();
        if (block == null) {
            return;
        }
        // Dass nur BENUTZBARE Bloecke gezaehlt werden, entscheidet die Regel in
        // Blockbuchwerte - hier steht kein zweites Tor. Ohne jene Liste schriebe jeder
        // Rechtsklick auf Erde eine Zeile, und wer mit einem Block in der Hand baut,
        // erzeugte beides: einen Rechtsklick UND eine Setzung, also zwei Zeilen fuer
        // eine Tat.
        // Ohne Vorzustand: Ein Benutzen AENDERT den Block nicht, es gibt also
        // nichts zurueckzustellen. Ein Zustand hier waere eine Spalte voller
        // Zeichen in der haeufigsten Tat des Buches, fuer nichts.
        halteFest(ereignis.getPlayer(), block, Blocktat.BENUTZEN,
                ereignis.useInteractedBlock() != Event.Result.DENY, "");
    }

    /**
     * Eine Sprengung durch ein Wesen - TNT, Creeper, Feuerkugel, Kristall.
     *
     * <p><b>Der wichtigste Zuhoerer fuer den Rueckweg</b>: Ein gegriefter Bau ist
     * meist gesprengt und nicht abgebaut. Bis zum 26.11.2026 schrieb dieses Buch
     * davon keine einzige Zeile - ein TNT-Grief in einer fremden Parzelle wurde
     * weder verhindert noch aufgeschrieben.
     *
     * <p><b>Der Taeter, wenn er sich ermitteln laesst</b>: Bei einem geschuerten
     * TNT-Block kennt Bukkit den Zuender ({@code TNTPrimed.getSource()}), und das
     * ist die Angabe, die die Moderation sucht. Ein Creeper gehoert niemandem -
     * dann steht {@link Blockzeile#NIEMAND} in der Zeile und nicht der Spieler,
     * der zufaellig in der Naehe stand.
     *
     * <p><b>Eine Zeile JE BLOCK</b>, und das ist die teure Entscheidung: Eine
     * Ladung TNT schreibt hunderte Zeilen in einem Augenblick. Billiger waere
     * eine Zeile je Sprengung mit einer Blockliste - aber dann traegt eine Zeile
     * mehrere Orte, und die Abfrage "was ist an DIESEM Block geschehen" muesste
     * jede Liste durchsuchen. Wer die Zeilen nicht will, nimmt {@code sprengen}
     * aus der Auswahl seiner Welt.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void beimSprengen(EntityExplodeEvent ereignis) {
        halteSprengungFest(taeterVon(ereignis.getEntity()), ereignis.blockList(),
                !ereignis.isCancelled());
    }

    /**
     * Eine Sprengung durch einen BLOCK - Bett im Nether, Ankerstein im Oberland.
     *
     * <p>Ein eigenes Ereignis und kein Sonderfall des anderen: Hier gibt es kein
     * Wesen, also auch keinen Zuender - der Taeter ist immer
     * {@link Blockzeile#NIEMAND}. Wer ein Bett im Nether anklickt, ist dieser
     * Wache nicht bekannt; ihn nennt die Schutzwache, wenn sie es verhindert.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void beimBlocksprengen(BlockExplodeEvent ereignis) {
        halteSprengungFest(Blockzeile.NIEMAND, ereignis.blockList(),
                !ereignis.isCancelled());
    }

    /** Je gesprengter Block eine Zeile - durch denselben Hals wie jede Tat. */
    private void halteSprengungFest(java.util.UUID wer, java.util.List<Block> bloecke,
                                    boolean gelungen) {
        for (Block block : bloecke) {
            halteFest(wer, block, Blocktat.SPRENGEN, gelungen, zustandVon(block));
        }
    }

    /**
     * Wer die Sprengung ausgeloest hat - oder {@link Blockzeile#NIEMAND}.
     *
     * <p>Zwei Wege, und beide sind gemessen noetig: Ein Spieler kann SELBST das
     * sprengende Wesen sein (eine Feuerkugel, die er geworfen hat, ist keines -
     * aber ein Spieler mit einem Kristall in der Hand kommt als Wesen daher), und
     * ein geschuerter TNT-Block kennt seinen Zuender.
     *
     * <p>Dazu der ERBAUER [R49 Plan 1.1]: Ein Wither traegt die Marke
     * {@link Farmschutz#ERBAUER} (die UUID dessen, der ihn baute). Gelesen wird sie am
     * Wesen selbst (Erwach-Explosion, Brechen nach Treffer) oder am Schuetzen eines
     * Geschosses (Schaedel - Wither - Erbauer). So steht jeder Krater mit seinem Erbauer
     * im Buch, und der Rueckweg findet ihn.
     */
    static java.util.UUID taeterVon(org.bukkit.entity.Entity wesen) {
        if (wesen instanceof Player spieler) {
            return spieler.getUniqueId();
        }
        if (wesen instanceof org.bukkit.entity.TNTPrimed tnt
                && tnt.getSource() instanceof Player zuender) {
            return zuender.getUniqueId();
        }
        java.util.UUID erbauer = erbauerVon(wesen);
        if (erbauer == null && wesen instanceof org.bukkit.entity.Projectile geschoss
                && geschoss.getShooter() instanceof org.bukkit.entity.Entity schuetze) {
            erbauer = erbauerVon(schuetze);
        }
        return erbauer == null ? Blockzeile.NIEMAND : erbauer;
    }

    /** Die Marke {@link Farmschutz#ERBAUER} an einem Wesen - oder {@code null}. */
    private static java.util.UUID erbauerVon(org.bukkit.entity.Entity wesen) {
        if (wesen == null) {
            return null;
        }
        String text = wesen.getPersistentDataContainer().get(Farmschutz.ERBAUER,
                org.bukkit.persistence.PersistentDataType.STRING);
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            return java.util.UUID.fromString(text.trim());
        } catch (IllegalArgumentException kaputt) {
            return null;
        }
    }

    /**
     * Der gemeinsame Hals - Welt, Regel, Zeile, Stapel.
     *
     * <p>Alle drei Taten gehen durch diese eine Stelle, und sie stellen GENAU EINE Frage
     * ({@link Blockbuchwerte#schreibt}). Drei getrennte Fragen - Welt, Ausgang, Blockliste
     * - waeren drei Verzweigungen an jedem Ereigniszweig, und beim naechsten Zweig
     * vergessen.
     *
     * <p>Der Blockname wird VOR der Frage gebaut, obwohl er bei einer Welt ohne Blockbuch
     * umsonst entsteht. Das ist Absicht und keine Nachlaessigkeit: Er wird fuer die Zeile
     * ohnehin gebraucht, und ein {@code toLowerCase} auf einen kurzen Namen ist bei
     * vierhundert Bloecken je Sekunde nichts gegen den Preis einer zweiten
     * Entscheidungsstelle.
     */
    private void halteFest(Player wer, Block block, Blocktat tat, boolean gelungen,
                           String vorzustand) {
        halteFest(wer.getUniqueId(), block, tat, gelungen, vorzustand);
    }

    /**
     * Derselbe Hals fuer eine Zeile OHNE Spieler - die Weltursachen.
     *
     * <p>Eine zweite Fassung mit der Kennung statt des Spielers, und keine
     * zweite Entscheidungsstelle: Eine Sprengung hat oft keinen
     * {@code Player} ({@link Blockzeile#NIEMAND}), muss aber durch dieselbe
     * Frage gehen wie jede andere Tat.
     */
    private void halteFest(java.util.UUID wer, Block block, Blocktat tat,
                           boolean gelungen, String vorzustand) {
        halteFest(wer, block, tat, gelungen, namenVon(block), vorzustand);
    }

    /** Derselbe Hals mit GEGEBENEM Namen - fuer den Eimer, dessen Block noch nicht dasteht. */
    private void halteFest(java.util.UUID wer, Block block, Blocktat tat,
                           boolean gelungen, String name, String vorzustand) {
        String welt = block.getWorld().key().asString();
        if (!werte.schreibt(welt, tat, gelungen, name)) {
            return;
        }
        // Der Schildtext [A43n, Schritt 117]: nur wenn ein Schild wirklich geht (Abbau,
        // Sprengung, Feuer ...) - bei einer Setzung steht dort das NEUE, leere Schild.
        String schild = gelungen && tat != Blocktat.SETZEN ? Schildtext.vonBlock(block) : "";
        buch.merke(Blockzeile.neu(uhr.instant(), wer,
                new Blockort(welt, block.getX(), block.getY(), block.getZ()),
                tat, gelungen, name, vorzustand).mitSchild(schild));
    }

    /** Der Name des Blocks, kleingeschrieben - wie in der Lohnliste. */
    private static String namenVon(Block block) {
        return block.getType().name().toLowerCase(Locale.ROOT);
    }

    /**
     * Der Zustand, der an dieser Stelle STEHT - fuer Abbau und Sprengung.
     *
     * <p>{@code getAsString()} und nicht {@code getAsString(true)}: Jenes laesst
     * die Eigenschaften weg, die auf dem Werkswert stehen, und spart damit in der
     * groessten Tabelle des Projekts bei jeder zweiten Zeile ein paar Dutzend
     * Zeichen. {@code createBlockData} nimmt beide Formen.
     *
     * <p>IM EREIGNIS gelesen, wie der Name: Nach einem Abbau steht dort Luft, und
     * deren Zustand stellt keine Treppe wieder her.
     *
     * <p>Was hier NICHT mitkommt: der Inhalt von Behaeltern und alles andere, was in
     * Minecraft am Blockzustand (NBT) haengt. Schildzeilen gehen seit Schritt 117 einen
     * eigenen Weg ({@link Schildtext}, Spalte {@code schild}) [A43n]. Der Rueckweg
     * stellt darum eine leere Truhe an der richtigen Stelle wieder her und nicht
     * ihren Inhalt - das ist ausdruecklich entschieden und steht im Bauplan.
     */
    private static String zustandVon(Block block) {
        return block.getBlockData().getAsString();
    }

    /**
     * Der Zustand, der ueberbaut WURDE - nur fuer die Setzung.
     *
     * <p>{@code getBlockReplacedState()} und nicht der Block selbst: Nach dem
     * Ereignis steht dort der NEUE Block, und der ist nicht das, was ein Rueckweg
     * wiederherstellt. Bukkit haelt den alten Zustand in diesem Ereignis bereit,
     * und nur dort - danach ist er weg.
     *
     * <p>In den meisten Faellen ist es Luft. Nicht immer: Wer in Wasser baut,
     * ueberbaut Wasser, und wer eine Blume wegsetzt, ueberbaut die Blume. Mit
     * einem festen "Luft" waere der Rueckweg genau dort falsch, wo ein Griefer
     * baut - in einem fertigen Garten.
     */
    private static String ueberbautenZustandVon(BlockPlaceEvent ereignis) {
        // Bukkit gibt hier nie null - der Zustand ist ein Pflichtwert des
        // Ereignisses. Trotzdem gefragt, und das ist keine Vorsicht ins Blaue:
        // Diese Methode laeuft auf MONITOR, und eine Ausnahme dort reisst den
        // ganzen Zweig ab - mit ihm jede andere Wache, die danach kaeme. Ein
        // leerer Vorzustand ist ein dokumentierter Rueckfall (Rueckrollplan
        // nimmt dann Luft an), ein geworfener MONITOR-Zweig ist keiner.
        var ueberbaut = ereignis.getBlockReplacedState();
        return ueberbaut == null ? "" : ueberbaut.getBlockData().getAsString();
    }

    /** Nur fuer die Proben: wie viele Zeilen noch auf dem Stapel liegen. */
    int imStapel() {
        return buch.imStapel();
    }

    /**
     * Ein Block brennt ab - oder Feuer, Ranken und Pilze breiten sich aus.
     *
     * <p>Zwei Ereignisse, eine Tat: {@code BlockBurnEvent} nimmt den Block weg,
     * {@code BlockSpreadEvent} setzt einen neuen. Fuer die Moderation ist beides
     * "Feuer war hier", und die Weltregel {@code feuer} fasst sie auch zusammen -
     * das Buch folgt ihr darin, damit ein Betreiber nicht zwei Namen fuer eine
     * Sache lernen muss.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void beimAbbrennen(BlockBurnEvent ereignis) {
        halteFest(Blockzeile.NIEMAND, ereignis.getBlock(), Blocktat.FEUER,
                !ereignis.isCancelled(), zustandVon(ereignis.getBlock()));
    }

    /** Feuer, Ranken und Pilze breiten sich aus - siehe {@link #beimAbbrennen}. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void beimAusbreiten(BlockSpreadEvent ereignis) {
        halteFest(Blockzeile.NIEMAND, ereignis.getBlock(), Blocktat.FEUER,
                !ereignis.isCancelled(), zustandVon(ereignis.getBlock()));
    }

    /**
     * Ein Wesen aendert einen Block - Enderman, Ziege, Schaf, Dorfbewohner.
     *
     * <p><b>Der fallende Block ist ausgenommen, und zwar ueber DIESELBE Frage, die
     * auch der Schutz stellt</b> ({@link Weltwache#wesenZaehlt}). Eine zweite Liste
     * hier liefe eines Tages auseinander - und dann stuende im Buch eine Zeile fuer
     * jeden gesetzten Sandblock, waehrend der Schutz ihn durchlaesst.
     *
     * <p>Der Taeter wird GEFRAGT und nicht auf NIEMAND gesetzt: Ein Spieler kann
     * selbst das aendernde Wesen sein.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void beimWesenblock(EntityChangeBlockEvent ereignis) {
        if (!Weltwache.wesenZaehlt(ereignis.getEntityType()) || vomFarmschutz(ereignis)) {
            return;
        }
        halteFest(taeterVon(ereignis.getEntity()), ereignis.getBlock(),
                Blocktat.WESEN, !ereignis.isCancelled(),
                zustandVon(ereignis.getBlock()));
    }

    /**
     * Ein Kolben schiebt - aufgeschrieben wird nur, was ANGEHALTEN wurde.
     *
     * <p>Die Begruendung steht an {@link Blocktat#nurAbgewiesen}: Ein Kolben in einer
     * Farm schaltet alle anderthalb Sekunden. Der Riegel sitzt in
     * {@code Blockbuchwerte.schreibt} und nicht hier - dieser Zweig gibt alles herein
     * und laesst die eine Frage entscheiden.
     *
     * <p>Eine Zeile JE BEWEGTEM BLOCK, wie bei der Sprengung: Eine Zeile mit einer
     * Blockliste traege mehrere Orte, und die Frage "was ist an DIESEM Block
     * geschehen" muesste jede Liste durchsuchen.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void beimKolbenSchieben(BlockPistonExtendEvent ereignis) {
        if (vomFarmschutz(ereignis)) {
            return;
        }
        halteBewegungFest(ereignis.getBlocks(), !ereignis.isCancelled());
    }

    /** Ein Kolben zieht - siehe {@link #beimKolbenSchieben}. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void beimKolbenZiehen(BlockPistonRetractEvent ereignis) {
        if (vomFarmschutz(ereignis)) {
            return;
        }
        halteBewegungFest(ereignis.getBlocks(), !ereignis.isCancelled());
    }

    /**
     * Wasser oder Lava fliesst - aufgeschrieben wird nur, was ANGEHALTEN wurde.
     *
     * <p>Aufgeschrieben wird der ZIELblock und nicht die Quelle: Die Frage der
     * Moderation ist "was ist an dieser Stelle passiert", und passiert ist es dort,
     * wo die Fluessigkeit ankommt. Der Vorzustand nennt, was vorher dort stand.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void beimFliessen(BlockFromToEvent ereignis) {
        if (vomFarmschutz(ereignis)) {
            return;
        }
        halteFest(Blockzeile.NIEMAND, ereignis.getToBlock(),
                Blocktat.FLUESSIGKEIT, !ereignis.isCancelled(),
                zustandVon(ereignis.getToBlock()));
    }

    /** Je bewegtem Block eine Zeile - durch denselben Hals wie jede Tat. */
    private void halteBewegungFest(java.util.List<Block> bloecke,
                                   boolean gelungen) {
        for (Block block : bloecke) {
            halteFest(Blockzeile.NIEMAND, block, Blocktat.KOLBEN, gelungen,
                    zustandVon(block));
        }
    }

    /**
     * Der Schildtext im Blockbuch [A43n, Schritt 117] - beide Seiten, Farbe, Leuchten und
     * Wachs als EIN Text.
     *
     * <p><b>Zwei Lagen:</b> {@link #alsText}/{@link #aus} sind rein (Text rein, Text raus)
     * und ohne Server pruefbar; {@link #vonBlock}/{@link #schreibe} sind die Bukkit-Naht.
     * Jede Zeile als JSON-Komponente (verlustfrei, wie das Spiel sie speichert) - damit
     * kommen Farben und Auszeichnungen eines Schildes mit. Die Felder sind URL-kodiert und mit {@code ;}
     * getrennt: kein Zeichen eines Spielertextes kann das Format brechen.
     *
     * <p><b>Laenger als {@link #HOECHSTENS} Zeichen wird leer</b>: Die Zeile soll im
     * Sammelschreiben nie an der Spalte scheitern; ein so langer Text ist ohnehin kein
     * Schild, das ein Spieler beschriftet hat.
     */
    static final class Schildtext {

        /** Obergrenze des Textes; TEXT fasst 65535 Bytes, UTF-8 hoechstens 4 je Zeichen. */
        static final int HOECHSTENS = 8000;

        /** Kennung der Fassung - eine spaetere Fassung kann die alte noch lesen. */
        static final String FASSUNG = "s1";

        /** Zeilen je Seite - auch beim Haengeschild. */
        static final int ZEILEN = 4;

        /** Eine Seite: Farbe (DyeColor-Name), Leuchten, vier Zeilen als JSON-Komponente. */
        record Seite(String farbe, boolean leuchtet, List<String> zeilen) {
            Seite {
                farbe = farbe == null || farbe.isBlank() ? "BLACK" : farbe;
                List<String> vier = new ArrayList<>();
                for (int i = 0; i < ZEILEN; i++) {
                    String z = zeilen != null && i < zeilen.size() ? zeilen.get(i) : "";
                    vier.add(z == null ? "" : z);
                }
                zeilen = List.copyOf(vier);
            }

            boolean leer() {
                return zeilen.stream().allMatch(String::isBlank);
            }
        }

        /** Das ganze Schild. */
        record Schrift(Seite vorn, Seite hinten, boolean gewachst) {
            boolean leer() {
                return vorn.leer() && hinten.leer() && !gewachst;
            }
        }

        private Schildtext() {
        }

        /** Der Text fuer die Spalte - {@code ""} bei leerem Schild oder ueber der Grenze. */
        static String alsText(Schrift schrift) {
            if (schrift == null || schrift.leer()) {
                return "";
            }
            List<String> felder = new ArrayList<>();
            felder.add(FASSUNG);
            for (Seite seite : List.of(schrift.vorn(), schrift.hinten())) {
                felder.add(seite.farbe());
                felder.add(seite.leuchtet() ? "1" : "0");
                felder.addAll(seite.zeilen());
            }
            felder.add(schrift.gewachst() ? "1" : "0");
            StringBuilder text = new StringBuilder();
            for (String feld : felder) {
                if (!text.isEmpty()) {
                    text.append(';');
                }
                text.append(URLEncoder.encode(feld, StandardCharsets.UTF_8));
            }
            return text.length() > HOECHSTENS ? "" : text.toString();
        }

        /** Das Schild aus der Spalte - oder {@code null}, wenn der Text keins ist. */
        static Schrift aus(String text) {
            if (text == null || text.isBlank()) {
                return null;
            }
            String[] roh = text.split(";", -1);
            int seite = 2 + ZEILEN;
            if (roh.length != 2 + 2 * seite || !FASSUNG.equals(roh[0])) {
                return null;
            }
            try {
                List<String> f = new ArrayList<>();
                for (String teil : roh) {
                    f.add(URLDecoder.decode(teil, StandardCharsets.UTF_8));
                }
                return new Schrift(seite(f, 1), seite(f, 1 + seite),
                        "1".equals(f.get(f.size() - 1)));
            } catch (IllegalArgumentException kaputt) {
                return null;
            }
        }

        private static Seite seite(List<String> f, int ab) {
            return new Seite(f.get(ab), "1".equals(f.get(ab + 1)),
                    f.subList(ab + 2, ab + 2 + ZEILEN));
        }

        /**
         * Der Text des Schildes, das an dieser Stelle STEHT - {@code ""} bei jedem
         * anderen Block. Erst der Name (billig), dann der Zustand.
         */
        static String vonBlock(Block block) {
            if (!block.getType().name().endsWith("_SIGN")
                    || !(block.getState(false) instanceof Sign schild)) {
                return "";
            }
            return alsText(new Schrift(lies(schild.getSide(Side.FRONT)),
                    lies(schild.getSide(Side.BACK)), schild.isWaxed()));
        }

        private static Seite lies(SignSide seite) {
            List<String> zeilen = new ArrayList<>();
            for (Component zeile : seite.lines()) {
                // Leere Zeile bleibt "" - sonst waere jedes leere Schild ein Text.
                zeilen.add(Component.empty().equals(zeile) ? ""
                        : JSONComponentSerializer.json().serialize(zeile));
            }
            DyeColor farbe = seite.getColor();
            return new Seite(farbe == null ? "BLACK" : farbe.name(), seite.isGlowingText(),
                    zeilen);
        }

        /** Schreibt den Text in das Schild an dieser Stelle; {@code false}, wenn keins. */
        static boolean schreibe(Block block, String text) {
            Schrift schrift = aus(text);
            if (schrift == null || !(block.getState() instanceof Sign schild)) {
                return false;
            }
            setze(schild.getSide(Side.FRONT), schrift.vorn());
            setze(schild.getSide(Side.BACK), schrift.hinten());
            schild.setWaxed(schrift.gewachst());
            return schild.update(true, false);
        }

        private static void setze(SignSide seite, Seite gemerkt) {
            for (int i = 0; i < ZEILEN; i++) {
                String zeile = gemerkt.zeilen().get(i);
                seite.line(i, zeile.isBlank() ? Component.empty()
                        : JSONComponentSerializer.json().deserialize(zeile));
            }
            try {
                seite.setColor(DyeColor.valueOf(gemerkt.farbe()));
            } catch (IllegalArgumentException unbekannt) {
                // Eine Farbe aus einer anderen Spielfassung: Text ja, Farbe Werkswert.
            }
            seite.setGlowingText(gemerkt.leuchtet());
        }
    }
}
