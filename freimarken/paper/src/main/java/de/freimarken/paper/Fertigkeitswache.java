package de.freimarken.paper;

import de.freimarken.kern.Blockort;
import de.freimarken.kern.Fertigkeitsart;
import de.freimarken.kern.Fertigkeitsbuch;
import de.freimarken.kern.Fertigkeitsregel;
import de.freimarken.kern.Fertigkeitswerte;
import de.freimarken.kern.Lohntafel;
import de.freimarken.kern.Taetigkeit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.IntUnaryOperator;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.logging.Logger;
import net.kyori.adventure.audience.Audience;
import org.bukkit.block.Block;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;

/**
 * Die Fertigkeiten [11.12.2026, C39] - Erfahrung je Spieler und Grundberuf, passive
 * Faehigkeiten mit einer Chance, die mit der Fertigkeitsstufe waechst.
 *
 * <p><b>Ein Weg:</b> Erfahrung entsteht NUR an der Zaehlstelle des Lohns
 * ({@link Verdienstbuch#setzeErfahrung}) - hinter Welt, Blockmarke, Reife, Spawngrund,
 * Haustier, Lohnsatz und Stundenmenge. Ein gesetzter Block, ein Spawner-Wesen oder ein Block
 * ohne Satz bringt darum weder Lohn noch Erfahrung noch einen Wurf.
 *
 * <p><b>Doppelter Ertrag ohne Dupe:</b> Der Wurf faellt an derselben Stelle; die
 * {@link Verdienstwache} merkt den Block nur vor, wenn er kein Zusatzblock aus Aderabbau,
 * Ganzem Stamm oder Erntesichel ist ({@link Kettenabbau#imEigenenAbbau}, nicht der
 * Anteil). Beim {@link BlockDropItemEvent} DESSELBEN Ticks
 * und desselben Spielers wird die Menge der schon fallenden Stapel verdoppelt - kein neuer
 * Gegenstand, gedeckelt auf die Stapelgroesse, Glueck ist darin schon enthalten. Mit
 * Behutsamkeit nie (sonst fiele der Erzblock doppelt). Ein Trichter loest kein
 * Spielerabbau-Ereignis aus und bekommt nie etwas dazu.
 *
 * <p><b>Reiche Beute [P44]:</b> der Wurf faellt NICHT an der Zaehlstelle, sondern in
 * {@link #wurfBeute} am Toeten-Hoerer der {@link Faehigkeitshand} - dort entscheidet sich,
 * ob die Saubere Beute aktiv ist (dann gilt nur sie). Ein Stueck mehr, nie das Doppelte.
 *
 * <p><b>Im Ereignis kein Schreibzug:</b> das Buch zaehlt im Speicher; geschrieben wird im
 * eigenen Takt, beim Abgang und beim Abschalten.
 */
final class Fertigkeitswache implements Listener {

    /** So oft schreibt der Takt den offenen Zuwachs - alle 30 Sekunden. */
    static final long TAKT_TICKS = 600L;

    /** Eine Vormerkung: wer, in welchem Tick. */
    private record Vormerkung(UUID wer, long tick) {
    }

    private final Fertigkeitsbuch buch;
    private final Supplier<Fertigkeitswerte> werte;
    private final Supplier<Lohntafel> loehne;
    private final Function<String, String> grundberuf;
    private final IntUnaryOperator zufall;
    private final LongSupplier tick;
    private final Predicate<Player> behutsam;
    private final Function<UUID, Audience> spieler;
    private final Sprache sprache;
    private final Logger protokoll;
    private final Map<UUID, Fertigkeitsart> wuerfe = new HashMap<>();
    private final Map<Blockort, Vormerkung> vorgemerkt = new HashMap<>();

    Fertigkeitswache(Fertigkeitsbuch buch, Supplier<Fertigkeitswerte> werte,
                     Supplier<Lohntafel> loehne, Function<String, String> grundberuf,
                     IntUnaryOperator zufall, LongSupplier tick, Predicate<Player> behutsam,
                     Function<UUID, Audience> spieler, Sprache sprache, Logger protokoll) {
        if (buch == null || werte == null || loehne == null || grundberuf == null
                || zufall == null || tick == null || behutsam == null || spieler == null
                || sprache == null || protokoll == null) {
            throw new IllegalArgumentException("Fertigkeitswache: alles ist Pflicht");
        }
        this.buch = buch;
        this.werte = werte;
        this.loehne = loehne;
        this.grundberuf = grundberuf;
        this.zufall = zufall;
        this.tick = tick;
        this.behutsam = behutsam;
        this.spieler = spieler;
        this.sprache = sprache;
        this.protokoll = protokoll;
    }

    /**
     * Der Haken an der Zaehlstelle des Lohns: Erfahrung, Aufstieg, Wurf. Wirft nie - ein
     * Fehler kostet nur die Erfahrung dieses einen Blocks.
     */
    void erfahre(UUID wer, Set<String> berufe, Taetigkeit taetigkeit, String material) {
        try {
            Fertigkeitswerte w = werte.get();
            if (!w.an()) {
                return;
            }
            String beruf = Fertigkeitsregel.erfahrungsberuf(loehne.get(), berufe, taetigkeit,
                    material, grundberuf);
            if (beruf == null) {
                return;
            }
            int menge = w.erfahrungFuer(taetigkeit);
            if (menge > 0) {
                buch.erfahre(wer, beruf, menge).ifPresent(a -> melde(wer, a, w));
            }
            int stufe = buch.stufe(wer, beruf);
            Optional<Fertigkeitswerte.Faehigkeit> f = w.wirkende(beruf, stufe, taetigkeit,
                    material);
            // Genau ein Wurf je Tat [P44]: die Reiche Beute wuerfelt an ihrer Wirkstelle
            // (wurfBeute), hier nie.
            if (f.isPresent() && f.get().art().wurfAnDerZaehlstelle()
                    && Fertigkeitsregel.trifft(f.get().chance(stufe), zufall)) {
                wuerfe.put(wer, f.get().art());
            }
        } catch (RuntimeException fehler) {
            protokoll.warning("Fertigkeiten: Erfahrung fuer " + wer + " verworfen ("
                    + fehler.getClass().getSimpleName() + ": " + fehler.getMessage() + ")");
        }
    }

    /**
     * Der Wurf der Reichen Beute [13.12.2026, P44] - am Toeten-Hoerer der Faehigkeitshand
     * (HIGH), hinter denselben Riegeln wie der Lohn. Erfahrung entsteht hier NIE (die kommt
     * an der Zaehlstelle). Die Stufe ist die vor diesem Kill.
     *
     * @return die Beuteliste, wenn der Wurf trifft; sonst leer. Wirft nie.
     */
    List<String> wurfBeute(UUID wer, Set<String> berufe, String wesen) {
        try {
            Fertigkeitswerte w = werte.get();
            if (!w.an()) {
                return List.of();
            }
            String beruf = Fertigkeitsregel.erfahrungsberuf(loehne.get(), berufe,
                    Taetigkeit.TOETEN, wesen, grundberuf);
            if (beruf == null) {
                return List.of();
            }
            int stufe = buch.stufe(wer, beruf);
            Optional<Fertigkeitswerte.Faehigkeit> f = w.wirkende(beruf, stufe,
                    Taetigkeit.TOETEN, wesen);
            if (f.isPresent() && f.get().art() == Fertigkeitsart.REICHE_BEUTE
                    && Fertigkeitsregel.trifft(f.get().chance(stufe), zufall)) {
                return f.get().beute();
            }
        } catch (RuntimeException fehler) {
            protokoll.warning("Fertigkeiten: Reiche Beute fuer " + wer + " verworfen ("
                    + fehler.getClass().getSimpleName() + ": " + fehler.getMessage() + ")");
        }
        return List.of();
    }

    /**
     * Der Abklingnachlass einer aktiven Faehigkeit dieses Grundberufs [P44, C3] - aus seiner
     * Fertigkeitsstufe; 0 bei unbekanntem Stand. Wirft nie.
     */
    int abklingNachlass(UUID wer, String beruf) {
        try {
            return werte.get().abklingNachlass(buch.stufe(wer, beruf));
        } catch (RuntimeException fehler) {
            return 0;
        }
    }

    /** Der Wurf dieser Taetigkeit - einmal genommen, dann weg. */
    boolean nimmDoppelt(UUID wer) {
        return wuerfe.remove(wer) == Fertigkeitsart.DOPPELTER_ERTRAG;
    }

    /** Merkt einen Block fuer den doppelten Ertrag vor - nur fuer diesen Tick. */
    void merkeBlock(Blockort ort, UUID wer) {
        long jetzt = tick.getAsLong();
        vorgemerkt.values().removeIf(v -> v.tick() != jetzt);
        vorgemerkt.put(ort, new Vormerkung(wer, jetzt));
    }

    /** Ob dieser Ort gerade vorgemerkt ist - fuer die Proben. */
    boolean vorgemerkt(Blockort ort) {
        return vorgemerkt.containsKey(ort);
    }

    /**
     * Die Riegel des doppelten Ertrags an EINER Stelle: derselbe Spieler (ein Trichter hat
     * keinen - {@code null}), derselbe Tick und keine Behutsamkeit.
     */
    static boolean verdoppeln(UUID vorgemerktFuer, long vorgemerktIm, UUID spieler, long jetzt,
                              boolean behutsam) {
        return vorgemerktFuer != null && spieler != null && vorgemerktFuer.equals(spieler)
                && vorgemerktIm == jetzt && !behutsam;
    }

    /** Verdoppelt einen Fang - die Menge des Stapels, kein neuer Gegenstand. */
    static void verdopple(Item gegenstand) {
        ItemStack stapel = gegenstand.getItemStack();
        int neu = Fertigkeitsregel.verdoppelt(stapel.getAmount(), stapel.getMaxStackSize());
        if (neu != stapel.getAmount()) {
            stapel.setAmount(neu);
            gegenstand.setItemStack(stapel);
        }
    }

    /**
     * Der doppelte Ertrag am fallenden Block - HIGH, damit Sammelbeutel und Geruestwache
     * (HIGHEST) die schon verdoppelten Stapel sehen.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimFallen(BlockDropItemEvent ereignis) {
        Block b = ereignis.getBlock();
        Vormerkung v = vorgemerkt.remove(new Blockort(b.getWorld().key().asString(),
                b.getX(), b.getY(), b.getZ()));
        Player wer = ereignis.getPlayer();
        if (v == null || !verdoppeln(v.wer(), v.tick(), wer == null ? null : wer.getUniqueId(),
                tick.getAsLong(), wer != null && behutsam.test(wer))) {
            return;
        }
        for (Item gegenstand : ereignis.getItems()) {
            verdopple(gegenstand);
        }
    }

    /** Ein Abgang: seinen Zuwachs schreiben, den Stand vergessen. */
    @EventHandler
    public void beimAbgang(PlayerQuitEvent ereignis) {
        UUID wer = ereignis.getPlayer().getUniqueId();
        wuerfe.remove(wer);
        int fehler = buch.abgang(wer);
        if (fehler > 0) {
            protokoll.warning("Fertigkeiten: " + fehler + " Eintraege beim Abgang nicht"
                    + " geschrieben - der naechste Takt versucht es wieder.");
        }
    }

    /** Der Takt: den offenen Zuwachs schreiben. */
    void schreibe() {
        int fehler = buch.schreibe();
        if (fehler > 0) {
            protokoll.warning("Fertigkeiten: " + fehler + " Eintraege nicht geschrieben -"
                    + " der naechste Takt versucht es wieder.");
        }
    }

    private void melde(UUID wer, Fertigkeitsbuch.Aufstieg a, Fertigkeitswerte w) {
        Audience an = spieler.apply(wer);
        if (an == null) {
            return;
        }
        String name = sprache.wort(new Berufsname(a.beruf()), Einsatz.keine());
        sprache.sende(an, BerufSatz.FERTIGKEIT_AUFSTIEG,
                Einsatz.von("name", name).mit("stufe", a.auf()));
        for (Fertigkeitswerte.Faehigkeit f : w.faehigkeiten(a.beruf())) {
            if (f.an() && f.abStufe() > a.von() && f.abStufe() <= a.auf()) {
                sprache.sende(an, BerufSatz.FERTIGKEIT_FREI, Einsatz.von("name", name)
                        .mit("faehigkeit", artwort(f.art())));
            }
        }
    }

    /** Das Wort einer Art - die Zuordnung steht beim Verbraucher. */
    String artwort(Fertigkeitsart art) {
        return sprache.wort(switch (art) {
            case DOPPELTER_ERTRAG -> BerufSatz.FERTIGKEIT_ART_DOPPELTER_ERTRAG;
            case REICHE_BEUTE -> BerufSatz.FERTIGKEIT_ART_REICHE_BEUTE;
        }, Einsatz.keine());
    }

    /** Die Chance in Prozent mit einer Nachkommastelle ("12,5"). */
    static String prozent(int promille) {
        return promille / 10 + (promille % 10 == 0 ? "" : "," + promille % 10);
    }

    /**
     * Eine Zeile des Standes je Grundberuf - EINE Rechnung fuer {@code /beruf fertigkeiten}
     * und das Meisterbuch des Zunftmeisters.
     */
    record Zeile(String beruf, int stufe, long erfahrung, long bis, boolean hoechste,
                 List<Fertigkeitswerte.Faehigkeit> frei,
                 Optional<Fertigkeitswerte.Faehigkeit> naechste) {
    }

    /** Die Zeilen je Grundberuf (doppelte einmal), in der gegebenen Reihenfolge. */
    static List<Zeile> zeilen(Fertigkeitswerte w, Map<String, Long> stand,
                              List<String> grundberufe) {
        List<Zeile> zeilen = new java.util.ArrayList<>();
        for (String beruf : new java.util.LinkedHashSet<>(grundberufe)) {
            long erfahrung = stand.getOrDefault(beruf, 0L);
            int stufe = w.stufe(erfahrung);
            boolean hoechste = stufe >= w.hoechststufe();
            List<Fertigkeitswerte.Faehigkeit> frei = w.faehigkeiten(beruf).stream()
                    .filter(f -> f.an() && stufe >= f.abStufe()).toList();
            zeilen.add(new Zeile(beruf, stufe, erfahrung,
                    hoechste ? erfahrung : w.erfahrungBis(stufe + 1), hoechste, frei,
                    w.naechste(beruf, stufe)));
        }
        return List.copyOf(zeilen);
    }

    /** {@code /beruf fertigkeiten}: je gehaltener Grundberuf Stufe, Faehigkeiten, Naechste. */
    void zeige(Audience an, UUID wer, List<String> grundberufe) {
        Fertigkeitswerte w = werte.get();
        if (!w.an()) {
            sprache.sende(an, BerufSatz.FERTIGKEIT_AUS, Einsatz.keine());
            return;
        }
        if (grundberufe.isEmpty()) {
            sprache.sende(an, BerufSatz.FERTIGKEIT_KEINER, Einsatz.keine());
            return;
        }
        Optional<Map<String, Long>> stand = buch.stand(wer);
        if (stand.isEmpty()) {
            sprache.sende(an, BerufSatz.FERTIGKEIT_UNBEKANNT, Einsatz.keine());
            return;
        }
        sprache.sende(an, BerufSatz.FERTIGKEIT_KOPF, Einsatz.keine());
        for (Zeile z : zeilen(w, stand.get(), grundberufe)) {
            String name = sprache.wort(new Berufsname(z.beruf()), Einsatz.keine());
            if (z.hoechste()) {
                sprache.sende(an, BerufSatz.FERTIGKEIT_ZEILE_HOECHSTE, Einsatz.von("name", name)
                        .mit("stufe", z.stufe()).mit("erfahrung", z.erfahrung()));
            } else {
                sprache.sende(an, BerufSatz.FERTIGKEIT_ZEILE, Einsatz.von("name", name)
                        .mit("stufe", z.stufe()).mit("erfahrung", z.erfahrung())
                        .mit("bis", z.bis()));
            }
            for (Fertigkeitswerte.Faehigkeit f : z.frei()) {
                sprache.sende(an, BerufSatz.FERTIGKEIT_FAEHIGKEIT,
                        Einsatz.von("faehigkeit", artwort(f.art()))
                                .mit("chance", prozent(f.chance(z.stufe()))));
            }
            z.naechste().ifPresent(f -> sprache.sende(an,
                    BerufSatz.FERTIGKEIT_NAECHSTE, Einsatz.von("faehigkeit", artwort(f.art()))
                            .mit("stufe", f.abStufe())));
        }
    }

    /**
     * Der Stand fuers Meisterbuch des Zunftmeisters: je Grundberuf eine Zeile. Leer, wenn die
     * Fertigkeiten ruhen oder der Stand nicht lesbar ist - dann zeigt die Seite keinen Eintrag.
     */
    Map<String, Figurmenue.Meisterfertigkeit> fuerMenue(UUID wer, List<String> grundberufe) {
        Fertigkeitswerte w = werte.get();
        if (!w.an() || grundberufe.isEmpty()) {
            return Map.of();
        }
        Optional<Map<String, Long>> stand = buch.stand(wer);
        if (stand.isEmpty()) {
            return Map.of();
        }
        Map<String, Figurmenue.Meisterfertigkeit> je = new java.util.LinkedHashMap<>();
        for (Zeile z : zeilen(w, stand.get(), grundberufe)) {
            List<String> frei = new java.util.ArrayList<>();
            for (Fertigkeitswerte.Faehigkeit f : z.frei()) {
                frei.add(sprache.wort(MenueSatz.MB_FERTIG_FAEHIGKEIT,
                        Einsatz.von("faehigkeit", artwort(f.art()))
                                .mit("chance", prozent(f.chance(z.stufe())))));
            }
            String text = frei.isEmpty()
                    ? sprache.wort(MenueSatz.MB_FERTIG_KEINE, Einsatz.keine())
                    : String.join(sprache.wort(MenueSatz.MB_FERTIG_TRENNER, Einsatz.keine()),
                            frei);
            je.put(z.beruf(), new Figurmenue.Meisterfertigkeit(z.stufe(), z.erfahrung(),
                    z.bis(), z.hoechste(), text));
        }
        return java.util.Collections.unmodifiableMap(je);
    }
}
