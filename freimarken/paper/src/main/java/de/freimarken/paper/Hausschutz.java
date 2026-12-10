package de.freimarken.paper;

import de.freimarken.kern.Haus;
import de.freimarken.kern.Hausbuch;
import de.freimarken.kern.Hausvertrag;
import de.freimarken.kern.Rueckbaujournal;
import de.freimarken.kern.Tat;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.TileState;
import org.bukkit.entity.Player;

/**
 * Der Schutz der Miethaeuser [08.12.2026, B3] - eine Regel in der Ortsregel-Kette.
 *
 * <p><b>Eine {@link Schutzwache.Ortsregel} und keine eigene Wache</b>, aus demselben Grund
 * wie beim {@link Ladenschutz}: Die Schutzwache fragt die Kette an Tueren, Behaeltern und
 * beim Bauen, der {@link Stadtfrieden} und die {@link Einrichtungswache} fragen dieselbe
 * Kette fuer das, was sie selbst sperren. Eine zweite Hauspruefung daneben liefe eines
 * Tages anders.
 *
 * <p><b>Die Lagen</b> (das Teamrecht fragen die Wachen VOR der Kette, hier steht es nicht
 * ein zweites Mal):
 * <ul>
 *   <li>unvermietet: Tueren offen (Besichtigung), Behaelter und Bauen nein;</li>
 *   <li>vermietet: der Mieter darf benutzen und in die Behaelter, seine Gaeste nur
 *       benutzen (Tueren), alle anderen nichts;</li>
 *   <li>gesperrt (Miete offen): das Haus ist fuer Mieter UND Gaeste zu - der Mieter liest
 *       "Miete offen";</li>
 *   <li>BAUEN [B9]: der Mieter (nicht Gast, nicht gesperrt) im Bauraum, wenn
 *       {@code hausmiete.innenausbau} an ist und der Rueckbau steht; Ursprungsausstattung
 *       mit Inhalt oder Text und die Haustuer sind FEST. Sonst nein.</li>
 * </ul>
 *
 * <p><b>Im Zweifel VERBOTEN</b> - schweigt die Ablage, bleibt die Tuer zu.
 */
final class Hausschutz implements Schutzwache.Ortsregel {

    /** So selten wird ein Ausfall der Ablage ins Protokoll geschrieben. */
    private static final long KLAGEPAUSE_MS = 30_000L;

    private final Hausbuch buch;
    private final String weltschluessel;
    private final Sprache sprache;
    private final Logger protokoll;

    /** Wann zuletzt ueber eine stumme Ablage geklagt wurde - 0 heisst: noch nie. */
    private long letzteKlage;

    /** Das Rueckbau-Journal [B9] - null heisst: kein Innenausbau (BAUEN bleibt nein). */
    private volatile Rueckbaujournal journal;
    /** Ob am Ort ein Block mit Inhalt oder Text steht [B9] - die Naht zur Welt. */
    private volatile Predicate<Location> mitInhalt = Hausschutz::mitInhaltImSpiel;
    /** Ob am Ort ein loser Block haengt [B10, Physik (a)] - die Naht zur Welt. */
    private volatile Predicate<Location> lose = Hausschutz::loseImSpiel;

    /**
     * @param weltschluessel die Welt der Haeuser fertig als {@code freimarken:altfurt},
     *                       aus {@code hausmiete.welt}
     */
    Hausschutz(Hausbuch buch, String weltschluessel, Sprache sprache, Logger protokoll) {
        if (buch == null || weltschluessel == null || weltschluessel.isBlank()) {
            throw new IllegalArgumentException("Ohne Hausbuch oder Welt ist der Hausschutz"
                    + " eine Regel, die nichts entscheiden kann");
        }
        this.buch = buch;
        this.weltschluessel = weltschluessel;
        this.sprache = sprache;
        this.protokoll = protokoll;
    }

    @Override
    public boolean zustaendig(Location ort) {
        return hausAn(ort) != null;
    }

    @Override
    public Urteil pruefe(Player spieler, Tat tat, Location ort) {
        Haus haus = hausAn(ort);
        if (haus == null) {
            return Urteil.NICHT_ZUSTAENDIG;
        }
        UUID wer = spieler == null ? null : spieler.getUniqueId();
        if (wer == null) {
            klage(new IllegalStateException("pruefe ohne Spieler"));
            return Urteil.VERBOTEN;
        }
        try {
            return darf(buch.vertragImSpeicher(haus.schluessel()), wer, tat, haus, ort)
                    ? Urteil.ERLAUBT : Urteil.VERBOTEN;
        } catch (RuntimeException fehler) {
            klage(fehler);
            return Urteil.VERBOTEN;
        }
    }

    /**
     * Die Regel ohne Server: wer an einem Haus mit diesem Vertrag was darf.
     *
     * <p>JEDE Tat wird beantwortet (Lehre der Ortsregel: ein Fall, der durchfaellt, ist
     * eine Erlaubnis, die niemand gegeben hat) - darum ein switch ohne default.
     */
    private boolean darf(Hausvertrag vertrag, UUID wer, Tat tat, Haus haus, Location ort) {
        boolean mieter = vertrag != null && wer.equals(vertrag.mieter());
        boolean offen = vertrag != null && !vertrag.gesperrt();
        return switch (tat) {
            case BAUEN -> mieter && offen && baubar(haus, ort);
            case BEHAELTER -> mieter && offen;
            case BENUTZEN -> vertrag == null
                    || offen && (mieter || buch.gaesteImSpeicher(vertrag.haus()).contains(wer));
        };
    }

    /**
     * Den Innenausbau hereingeben [09.12.2026, B9] - einmal beim Start, nur mit Datenbank
     * (ohne sie ginge das Journal beim Neustart verloren). null heisst kein Innenausbau.
     *
     * @param mitInhalt ob am Ort ein Block mit Inhalt oder Text steht; null = die Welt fragen
     */
    void gibAusbau(Rueckbaujournal journal, Predicate<Location> mitInhalt) {
        // Mit einer Attrappe fuer den Inhalt (Proben) haengt nichts lose - sonst die Welt.
        gibAusbau(journal, mitInhalt, mitInhalt == null ? null : ort -> false);
    }

    /**
     * Wie oben, dazu die Naht fuer Physik (a) [B10].
     *
     * @param lose ob am Ort ein Block steht, der an seinem Nachbarn haengt; null = die Welt
     */
    void gibAusbau(Rueckbaujournal journal, Predicate<Location> mitInhalt,
                   Predicate<Location> lose) {
        this.journal = journal;
        this.mitInhalt = mitInhalt == null ? Hausschutz::mitInhaltImSpiel : mitInhalt;
        this.lose = lose == null ? Hausschutz::loseImSpiel : lose;
    }

    /**
     * BAUEN fuer den Mieter [B9]: Schalter an, Journal da, Ort im Bauraum (die Tuer zaehlt
     * nicht) und nicht FEST.
     */
    private boolean baubar(Haus haus, Location ort) {
        Rueckbaujournal j = journal;
        if (j == null || !buch.werte().innenausbau()
                || !haus.enthaelt(ort.getBlockX(), ort.getBlockY(), ort.getBlockZ())) {
            return false;
        }
        return !fest(haus, j, ort);
    }

    /**
     * FEST [B9]: die Haustuer, der Platz des Hauswappens [B17] und jeder Ursprungsblock
     * mit Inhalt oder Text (Behaelter, Lesepult, Schild, Banner, Blumentopf, Plattenspieler
     * ...). Das Journal merkt nur den BlockData-Text - ein Inhalt kaeme beim Rueckbau nicht
     * wieder. Ein gemerkter Ort traegt schon einen Block des Mieters und ist nie fest.
     */
    private boolean fest(Haus haus, Rueckbaujournal j, Location ort) {
        Haus.Punkt p = new Haus.Punkt(ort.getBlockX(), ort.getBlockY(), ort.getBlockZ());
        if (haus.wappen() != null && haus.wappen().traegt(p.x(), p.y(), p.z())) {
            return true;
        }
        for (Haus.Punkt tuer : haus.tueren()) {
            if (tuer.x() == p.x() && tuer.z() == p.z()
                    && (tuer.y() == p.y() || tuer.y() + 1 == p.y())) {
                return true;
            }
        }
        if (j.ursprung(haus.schluessel(), p).isPresent()) {
            return false;
        }
        if (mitInhalt.test(ort)) {
            return true;
        }
        // Physik (a) [B10]: haengt an diesem Block etwas Loses, das NICHT gemerkt ist (Fackel,
        // Schild, Leiter, Teppich, Pflanze, Tuer ...), fiele es beim Abbau mit - und kaeme
        // beim Rueckbau nicht wieder. Dann bleibt der Block stehen.
        for (int[] n : NACHBARN) {
            Haus.Punkt q = new Haus.Punkt(p.x() + n[0], p.y() + n[1], p.z() + n[2]);
            boolean gemerkt = haus.enthaelt(q.x(), q.y(), q.z())
                    && j.ursprung(haus.schluessel(), q).isPresent();
            if (!gemerkt && lose.test(ort.clone().add(n[0], n[1], n[2]))) {
                return true;
            }
        }
        return false;
    }

    /** Die sechs Nachbarn eines Blocks. */
    private static final int[][] NACHBARN = {
        {0, 1, 0}, {0, -1, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}};

    /**
     * Ob ein Block dieser Art an einem Nachbarn haengt und mit ihm faellt [B10] - rein aus
     * dem Namen, ohne Server. Lieber zu viel: ein Abbau zu wenig ist harmlos, ein Block
     * zu wenig im Haus nicht.
     */
    static boolean haengtAn(String materialname) {
        if (materialname == null) {
            return false;
        }
        if (materialname.equals("SNOW")) {
            return true;
        }
        if (VOLLBLOECKE.contains(materialname)) {
            return false;
        }
        for (String teil : LOSE) {
            if (materialname.contains(teil)) {
                return true;
            }
        }
        return false;
    }

    private static final java.util.List<String> LOSE = java.util.List.of("TORCH", "SIGN",
            "LADDER", "CARPET", "DOOR", "BUTTON", "LEVER", "RAIL", "PRESSURE_PLATE", "BANNER",
            "LANTERN", "VINE", "BELL", "CHAIN", "REDSTONE_WIRE", "REPEATER", "COMPARATOR",
            "SAPLING", "FLOWER", "TULIP", "DANDELION", "POPPY", "ORCHID", "ALLIUM", "BLUET",
            "DAISY", "LILY", "ROSE", "PEONY", "LILAC", "SUNFLOWER", "SHORT_GRASS", "TALL_GRASS",
            "FERN", "BUSH",
            "MUSHROOM", "FUNGUS", "ROOTS", "SEAGRASS", "KELP", "CANDLE", "PLAYER_HEAD",
            "SKULL", "CORAL", "PICKLE", "AMETHYST_BUD", "AMETHYST_CLUSTER", "SCAFFOLDING",
            "TRIPWIRE", "CAKE", "POINTED_DRIPSTONE", "LICHEN", "SPORE", "WHEAT", "CARROTS",
            "POTATOES", "BEETROOTS", "MELON_STEM", "PUMPKIN_STEM", "CACTUS", "SUGAR_CANE",
            "BAMBOO", "BERRY",
            "PETALS", "AZALEA", "FROGSPAWN",
            // Gutachten 3 [B12]: was die neueste Version beim Wegfall der Stuetze fallen
            // laesst. DRY_GRASS eigens - SHORT_DRY_GRASS enthaelt weder SHORT_GRASS noch
            // TALL_GRASS.
            "COCOA", "NETHER_WART", "DRIPLEAF", "PITCHER", "LEAF_LITTER", "DRY_GRASS",
            "RESIN_CLUMP", "HANGING_MOSS", "SCULK_VEIN", "CHORUS", "SPROUTS");

    /** Volle Bloecke, deren Name ein Stueck aus {@link #LOSE} enthaelt [B12]. */
    private static final java.util.Set<String> VOLLBLOECKE = java.util.Set.of("SEA_LANTERN",
            "NETHER_WART_BLOCK");

    /** Die Welt gefragt: ein loser Block am Ort [B10]. */
    static boolean loseImSpiel(Location ort) {
        return haengtAn(ort.getBlock().getType().name());
    }

    /** Liegt der Ort in einem Haus (Bauraum oder Tuer)? Die EINE Lohnfrage [B10]. */
    boolean imHaus(Location ort) {
        return hausAn(ort) != null;
    }

    /** Die Welt gefragt: ein Block mit Zustand (Kiste, Schild ...) oder ein Blumentopf. */
    static boolean mitInhaltImSpiel(Location ort) {
        Block block = ort.getBlock();
        String name = block.getType().name();
        return name.equals("FLOWER_POT") || name.startsWith("POTTED_")
                || block.getState(false) instanceof TileState;
    }

    @Override
    public Component grund(Player spieler, Tat tat, Location ort) {
        Haus haus = hausAn(ort);
        if (haus == null) {
            return sprache.eineZeile(HausSatz.STOERUNG, Einsatz.keine());
        }
        Hausvertrag vertrag;
        try {
            vertrag = buch.vertragImSpeicher(haus.schluessel());
        } catch (RuntimeException fehler) {
            klage(fehler);
            return sprache.eineZeile(HausSatz.STOERUNG, Einsatz.keine());
        }
        if (tat == Tat.BAUEN && vertrag != null && !vertrag.gesperrt() && spieler != null
                && spieler.getUniqueId().equals(vertrag.mieter()) && journal != null
                && buch.werte().innenausbau()
                && haus.enthaelt(ort.getBlockX(), ort.getBlockY(), ort.getBlockZ())) {
            // Der Mieter darf hier bauen - also hielt ihn ein FESTER Block auf [B9].
            return sprache.eineZeile(HausSatz.SCHUTZ_FEST, Einsatz.von("haus", haus.anzeigename()));
        }
        if (vertrag == null) {
            return sprache.eineZeile(HausSatz.SCHUTZ_FREI,
                    Einsatz.von("haus", haus.anzeigename()));
        }
        if (vertrag.gesperrt() && spieler != null
                && spieler.getUniqueId().equals(vertrag.mieter())) {
            return sprache.eineZeile(HausSatz.SCHUTZ_GESPERRT,
                    Einsatz.von("haus", haus.anzeigename())
                            .mit("schuld", sprache.betrag(vertrag.schuld())));
        }
        return sprache.eineZeile(HausSatz.SCHUTZ_FREMD, Einsatz.von("haus", haus.anzeigename())
                .mit("spieler", Spielername.von(vertrag.mieter())));
    }

    /**
     * Das Haus an dieser Stelle - oder {@code null}. Ein Hausblock (Haus.hausblock): Bauraum,
     * Tuer (mit ihrer oberen Haelfte, sie darf ausserhalb des Bauraums stehen), Wappenplatz
     * und seine Stuetze. Nur Arbeitsspeicher.
     */
    private Haus hausAn(Location ort) {
        World welt = ort.getWorld();
        if (welt == null || !weltschluessel.equals(welt.key().asString())) {
            return null;
        }
        int x = ort.getBlockX();
        int y = ort.getBlockY();
        int z = ort.getBlockZ();
        for (Haus haus : buch.verzeichnis().alle()) {
            // DIE Hausfrage [B18]: auch Wappenplatz und Stuetze, ausserhalb des Bauraums.
            if (haus.hausblock(x, y, z)) {
                return haus;
            }
        }
        return null;
    }

    private void klage(RuntimeException fehler) {
        long jetzt = System.nanoTime();
        if (letzteKlage != 0L && (jetzt - letzteKlage) / 1_000_000L < KLAGEPAUSE_MS) {
            return;
        }
        letzteKlage = jetzt;
        protokoll.log(Level.WARNING, "Hausvertrag nicht nachsehbar - die Haeuser bleiben"
                + " zu, solange die Ablage schweigt (" + fehler.getClass().getSimpleName()
                + ").", fehler);
    }
}
