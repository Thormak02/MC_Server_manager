package de.freimarken.paper;

import de.freimarken.kern.Haus;
import de.freimarken.kern.Hausvertrag;
import de.freimarken.kern.Wappen;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.logging.Logger;

/**
 * Das Hauswappen [09.12.2026, B17, Plan D1]: Ist der Mieter mit eingetragenem Wappen
 * eingezogen, haengt am Platz {@code hausmiete.haeuser.<haus>.wappen} ein Wandbanner mit
 * seinem Wappen. Ohne Wappen, frei oder gesperrt bleibt der Platz leer. Keine Kosten und
 * keine Wappenbanner-Marke (sonst ein Dupe): Der Block traegt nur {@link #MARKE}
 * ({@code freimarken:hauswappen}). Platz und Stuetze sind Hausbloecke (Haus.hausblock -
 * {@link Hausschutz} und {@link Ausbauwache}).
 *
 * <p>EINE Methode {@link #zeige}: gerufen von {@link Hausschildwache#setzeSchildtext} -
 * also an denselben Stellen wie das Tuerschild (Start, Einzug, Ende, Raeumung, Sperre,
 * Entsperren). Ein neu eingetragenes oder geaendertes Wappen zieht sofort nach [B18]: der
 * Rueckruf des Wappenbuchs ruft setzeSchildtext fuer jedes Haus des Traegers. Der Stand
 * wird gemerkt; ein ungeladener Chunk bekommt ihn beim Laden ({@link #nachLaden}), ohne die Ablagen zu fragen.
 *
 * @param <B> das Bild des Banners - im Spiel der Gegenstand aus {@code Wappenbanner.gegenstand}
 */
final class Hauswappen<B> {

    /** Die Naht zur Welt - im Spiel {@link #imSpiel}, in den Proben eine Mitschrift. */
    interface Welt<B> {

        /** Ob der Chunk des Platzes geladen ist. */
        boolean geladen(Haus.Wappenort ort);

        /** Setzt das Wandbanner mit diesem Bild. */
        void setze(Haus.Wappenort ort, B bild);

        /** Nimmt ein Banner am Platz weg - sonst nichts. */
        void leere(Haus.Wappenort ort);

        /** Was am Platz steht [B18, Pruefer 17] - gefragt vor jedem Setzen und Leeren. */
        Platz platz(Haus.Wappenort ort);
    }

    private final Function<String, Hausvertrag> vertragVon;
    private final Function<UUID, Optional<Wappen>> wappenVon;
    private final BiFunction<Wappen, UUID, B> bildVon;
    private final Welt<B> welt;
    private final Logger protokoll;
    /** Plaetze, ueber die schon geklagt wurde [B18] - einmal je Platz, bis er wieder geht. */
    private final java.util.Set<Haus.Wappenort> beklagt = ConcurrentHashMap.newKeySet();
    /** Der zuletzt gelesene Stand je Haus: leer heisst "kein Banner". */
    private final Map<String, Optional<B>> gemerkt = new ConcurrentHashMap<>();

    /**
     * @param vertragVon der Vertrag eines Hauses - null, wenn es frei ist
     * @param wappenVon  das eingetragene Wappen eines Spielers
     * @param bildVon    das Bild zu Wappen und Traeger
     */
    Hauswappen(Function<String, Hausvertrag> vertragVon,
               Function<UUID, Optional<Wappen>> wappenVon, BiFunction<Wappen, UUID, B> bildVon,
               Welt<B> welt, Logger protokoll) {
        this.vertragVon = vertragVon;
        this.wappenVon = wappenVon;
        this.bildVon = bildVon;
        this.welt = welt;
        this.protokoll = protokoll;
    }

    /**
     * DIE EINE Stelle: liest den Stand, merkt ihn und setzt oder leert den Platz, wenn der
     * Chunk geladen ist. Ein Haus ohne Platz bleibt unberuehrt. Wirft nie.
     */
    void zeige(Haus haus) {
        if (haus == null || haus.wappen() == null) {
            return;
        }
        try {
            Optional<B> bild = stand(haus);
            gemerkt.put(haus.schluessel(), bild);
            wende(haus.wappen(), bild);
        } catch (RuntimeException fehler) {
            protokoll.warning("Hausmiete: Hauswappen von Haus " + haus.schluessel()
                    + " nicht gesetzt (" + fehler.getClass().getSimpleName() + ") - es zieht"
                    + " beim naechsten Chunk-Laden oder Neustart nach.");
        }
    }

    /** Ein Chunk mit dem Platz laedt: den gemerkten Stand setzen (keine Ablage). */
    void nachLaden(Haus haus) {
        if (haus == null || haus.wappen() == null) {
            return;
        }
        Optional<B> bild = gemerkt.get(haus.schluessel());
        if (bild == null) {
            return;
        }
        try {
            wende(haus.wappen(), bild);
        } catch (RuntimeException fehler) {
            protokoll.warning("Hausmiete: Hauswappen von Haus " + haus.schluessel()
                    + " beim Laden nicht gesetzt (" + fehler.getClass().getSimpleName() + ").");
        }
    }

    /** Frei oder gesperrt: kein Banner; sonst das Wappen des Mieters, wenn er eins hat. */
    private Optional<B> stand(Haus haus) {
        Hausvertrag v = vertragVon.apply(haus.schluessel());
        if (v == null || v.gesperrt()) {
            return Optional.empty();
        }
        Optional<Wappen> wappen = wappenVon.apply(v.mieter());
        if (wappen == null || wappen.isEmpty()) {
            return Optional.empty();
        }
        try {
            return Optional.of(bildVon.apply(wappen.get(), v.mieter()));
        } catch (RuntimeException fehler) {
            // Ohne Bild kein Banner - nie das alte eines Vormieters stehen lassen.
            protokoll.warning("Hausmiete: kein Bild fuer das Wappen von " + v.mieter()
                    + " an Haus " + haus.schluessel() + " (" + fehler.getClass().getSimpleName()
                    + ") - der Platz bleibt leer.");
            return Optional.empty();
        }
    }

    private void wende(Haus.Wappenort ort, Optional<B> bild) {
        if (!welt.geladen(ort)) {
            return;
        }
        Platz platz = welt.platz(ort);
        if (bild.isEmpty()) {
            if (darfLeeren(platz)) {
                welt.leere(ort);
            }
            return;
        }
        if (!darfSetzen(platz)) {
            if (beklagt.add(ort)) {
                protokoll.warning("Hausmiete: Wappenplatz " + ort.x() + " " + ort.y() + " "
                        + ort.z() + " - " + (platz.stuetzeFest() ? "dort steht ein fremder"
                        + " Block" : "dahinter ist kein fester Block") + "; das Hauswappen"
                        + " bleibt weg, bis der Platz frei ist (hausmiete.haeuser.*.wappen).");
            }
            return;
        }
        welt.setze(ort, bild.get());
        beklagt.remove(ort);
    }

    /**
     * Was am Platz steht [09.12.2026, B18, Pruefer 17].
     *
     * @param luft          der Platz ist leer
     * @param eigenesBanner dort haengt ein Banner mit der Hauswappen-Marke (von hier gesetzt)
     * @param stuetzeFest   der Block hinter dem Banner ist fest
     */
    record Platz(boolean luft, boolean eigenesBanner, boolean stuetzeFest) {
    }

    /** DIE Setzregel: nur auf Luft oder das eigene Banner, und nur vor fester Stuetze. */
    static boolean darfSetzen(Platz p) {
        return (p.luft() || p.eigenesBanner()) && p.stuetzeFest();
    }

    /** DIE Leerregel: nur das eigene Banner - nie Fassade, Truhe oder ein fremdes Banner. */
    static boolean darfLeeren(Platz p) {
        return p.eigenesBanner();
    }

    /** Die Marke im Block des gesetzten Banners - NICHT die Wappenbanner-Marke (Dupe). */
    static final String MARKE = "freimarken:hauswappen";

    /** Die Seite, auf die die Vorderseite zeigt - ein Name aus {@code BlockFace}. */
    static String seite(int blick) {
        return switch (blick) {
            case 0 -> "SOUTH";
            case 90 -> "WEST";
            case 180 -> "NORTH";
            case 270 -> "EAST";
            default -> throw new IllegalArgumentException("blick " + blick);
        };
    }

    /**
     * Die Welt im Spiel: ein Wandbanner der Grundfarbe mit den Mustern des Gegenstands,
     * gesetzt ohne Physik und mit {@link #MARKE} im Block; gesetzt und geleert wird nur, was
     * {@link #darfSetzen}/{@link #darfLeeren} erlauben (nie ein anderer Block).
     */
    static Welt<org.bukkit.inventory.ItemStack> imSpiel(org.bukkit.World w) {
        org.bukkit.NamespacedKey marke = java.util.Objects.requireNonNull(
                org.bukkit.NamespacedKey.fromString(MARKE));
        return new Welt<>() {
            @Override
            public boolean geladen(Haus.Wappenort ort) {
                return w.isChunkLoaded(ort.x() >> 4, ort.z() >> 4);
            }

            @Override
            public Platz platz(Haus.Wappenort ort) {
                org.bukkit.block.Block block = w.getBlockAt(ort.x(), ort.y(), ort.z());
                Haus.Punkt s = ort.stuetze();
                boolean eigen = block.getType().name().endsWith("_WALL_BANNER")
                        && block.getState(false) instanceof org.bukkit.block.TileState t
                        && t.getPersistentDataContainer().has(marke,
                                org.bukkit.persistence.PersistentDataType.BYTE);
                return new Platz(block.getType().isAir(), eigen,
                        w.getBlockAt(s.x(), s.y(), s.z()).getType().isSolid());
            }

            @Override
            public void setze(Haus.Wappenort ort, org.bukkit.inventory.ItemStack bild) {
                org.bukkit.Material wand = org.bukkit.Material.matchMaterial(
                        bild.getType().name().replace("_BANNER", "_WALL_BANNER"));
                if (wand == null) {
                    throw new IllegalStateException("Kein Wandbanner zu " + bild.getType());
                }
                org.bukkit.block.Block block = w.getBlockAt(ort.x(), ort.y(), ort.z());
                org.bukkit.block.data.BlockData daten = wand.createBlockData();
                if (daten instanceof org.bukkit.block.data.Directional gerichtet) {
                    gerichtet.setFacing(org.bukkit.block.BlockFace.valueOf(seite(ort.blick())));
                }
                block.setBlockData(daten, false);
                if (block.getState(false) instanceof org.bukkit.block.Banner banner) {
                    if (bild.getItemMeta() instanceof org.bukkit.inventory.meta.BannerMeta m) {
                        banner.setPatterns(m.getPatterns());
                    }
                    banner.getPersistentDataContainer().set(marke,
                            org.bukkit.persistence.PersistentDataType.BYTE, (byte) 1);
                    banner.update(true, false);
                }
            }

            @Override
            public void leere(Haus.Wappenort ort) {
                org.bukkit.block.Block block = w.getBlockAt(ort.x(), ort.y(), ort.z());
                if (block.getType().name().toUpperCase(Locale.ROOT).endsWith("_WALL_BANNER")) {
                    block.setType(org.bukkit.Material.AIR, false);
                }
            }
        };
    }
}
