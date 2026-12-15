package de.freimarken.paper;

import de.freimarken.kern.Bausteinrechnung;
import de.freimarken.kern.Gegnerwerte;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Registry;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Fireball;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.LlamaSpit;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.ShulkerBullet;
import org.bukkit.entity.SmallFireball;
import org.bukkit.entity.Snowball;
import org.bukkit.entity.WindCharge;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

/**
 * DIE BAUSTEINTAFEL [12.12.2026, Q45]: Typ -> Wirkung. Jeder Gegner setzt seine
 * Faehigkeiten aus diesen Bausteinen zusammen (15 aus dem Entwurf, 6 Einzelfaehigkeiten
 * aus G47: schwaeche, rueckschlag, unsichtbar, gelassen, knall, boot); kein Gegnername steht
 * im Code, und es gibt keinen Zweig je Boss. Ein neuer Baustein ist ein Eintrag hier.
 *
 * <p>OB ein Baustein feuert, entscheidet {@link de.freimarken.kern.Bausteintakt} (rein,
 * gepruefte Regel); hier steht nur die duenne Bukkit-Wirkung. <b>Kein Baustein veraendert
 * einen Block</b>: Blitz nur als Effekt, Geschosse ohne Brand und ohne Krater (die
 * Gegnerwache haelt den Riegel fuer jedes markierte Wesen und seine Geschosse).
 */
final class Bausteintafel {

    /** Was die Gegnerwache den Bausteinen anbietet. */
    interface Kampfhand {
        /** Die Spieler im Kampf (im Radius, am Leben, im Ueberlebensmodus). */
        List<Player> teilnehmer(Gegnerkampf k);

        /** Fuehrt das spaeter aus (Ticks). */
        void spaeter(long ticks, Runnable tat);

        /** Ruft ein Gefolge-Wesen - markiert, gezaehlt, mit Lebensdauer. */
        LivingEntity rufe(Gegnerkampf k, EntityType typ, Location wo, double groesse,
                          int lebensdauerSekunden);

        /** Die Uhr der Wache in Millisekunden. */
        long jetztMs();
    }

    /**
     * Ein Treffer auf den Gegner [G47]: die Ursache (klein, wie {@code immun:}), ob ein
     * Geschoss traf, ob es ein ZURUECKGESCHLAGENER Feuerball war (Marke des Gegners, Schuetze
     * jetzt ein Spieler; Aufprall oder Explosion - die Ursache trennt), und die Uhr.
     */
    record Schlag(String ursache, boolean geschoss, boolean zurueckgeschlagen, long jetztMs) {
    }

    /** Eine Wirkung. Jede Methode ist ein Anlass; die meisten Bausteine kennen nur einen. */
    interface Wirkung {
        default void takt(Kampfhand h, Gegnerkampf k, Gegnerwerte.Baustein b) {
        }

        /** Der Gegner (oder sein Geschoss) trifft dieses Ziel. */
        default void treffer(LivingEntity quelle, Gegnerwerte.Baustein b, LivingEntity ziel) {
        }

        /**
         * Der Boss oder ein besonderer Mob wird getroffen - gibt den Schaden zurueck, den er
         * nimmt. Bei besonderen Mobs ist {@code k} ihr Takt-Eintrag (ohne Kampfzeile).
         */
        default double getroffen(Gegnerkampf k, Gegnerwerte.Baustein b, double schaden,
                                 Schlag schlag) {
            return schaden;
        }

        /**
         * Dieser Treffer zaehlt gar nicht - die Wache sagt das Ereignis ab, VOR
         * {@link #getroffen} [G48]. Eine Absage statt Schaden 0: Paper setzte nach einem
         * Treffer mit 0 Schaden {@code lastHurt} auf 0, und der Trefferschutz fiele fuer den
         * Rest des Fensters weg.
         */
        default boolean sagtAb(Gegnerwerte.Baustein b, Schlag schlag) {
            return false;
        }

        /**
         * Ersetzt die Vanilla-Explosion dieses Wesens [G47] - dann sagt die Wache sie ab,
         * ruft {@link #explosion} und entfernt das Wesen.
         */
        default boolean ersetztExplosion() {
            return false;
        }

        /** Die eigene Explosion (nur wenn {@link #ersetztExplosion}). Nie ein Block. */
        default void explosion(LivingEntity wesen, Gegnerwerte.Baustein b) {
        }

        /** Das Wesen verlaesst den Takt (Entladen, Abschalten) - Reste der Wirkung weg. */
        default void ende(LivingEntity wesen, Gegnerwerte.Baustein b) {
        }

        /** Wird beim Ansehen nicht wuetend (Enderman) [G47]. */
        default boolean gelassen() {
            return false;
        }

        /** Ein Boot, das dieser Gegner zerstoert, kommt als Gegenstand zurueck [G47]. */
        default boolean schuetztBoot() {
            return false;
        }

        /** Ruft Gefolge - nur Bosse; im Takt der besonderen Mobs uebersprungen [G47]. */
        default boolean ruftGefolge() {
            return false;
        }

        /** Der Gegner stirbt. */
        default void tod(LivingEntity wesen, Gegnerwerte.Baustein b) {
        }

        /** Ob der Baustein im Takt laeuft (sonst nur ueber Ereignisse). */
        default boolean imTakt() {
            return true;
        }
    }

    /** Die Tafel. Ein neuer Typ ist EINE Zeile. */
    static final Map<String, Wirkung> TAFEL = Map.ofEntries(
            Map.entry("nahkampf", new Nahkampf()),
            Map.entry("treffer", new Treffer()),
            Map.entry("sprung", new Sprung()),
            Map.entry("kreis", new Kreis()),
            Map.entry("wurf", new Wurf()),
            Map.entry("aura", new Aura()),
            Map.entry("ruf", new Ruf()),
            Map.entry("blink", new Blink()),
            Map.entry("zug", new Zug()),
            Map.entry("stoss", new Stoss()),
            Map.entry("zorn", new Zorn()),
            Map.entry("heilung", new Heilung()),
            Map.entry("schild", new Schild()),
            Map.entry("flucht", new Flucht()),
            Map.entry("beimtod", new BeimTod()),
            // Die Einzelfaehigkeiten [G47].
            Map.entry("schwaeche", new Schwaeche()),
            Map.entry("rueckschlag", new Rueckschlag()),
            Map.entry("unsichtbar", new Unsichtbar()),
            Map.entry("gelassen", new Gelassen()),
            Map.entry("knall", new Knall()),
            Map.entry("boot", new Boot()));

    private Bausteintafel() {
    }

    // ------------------------------------------- [R49b F49c] Drachen-Bausteine

    /**
     * Der Mittelpunkt eines Rufs [R49b F49c]: {@code mitte: portal} = ueber dem Ausgangsportal
     * des Endes ({@code getEndPortalLocation}, ein Block hoeher), sonst - und ohne Drachenkampf
     * in der Welt - der Boss selbst.
     */
    static Location rufmitte(Gegnerkampf k, Gegnerwerte.Baustein b) {
        if ("portal".equals(b.text("mitte", "selbst")) && k.boss.getWorld() != null
                && k.boss.getWorld().getEnderDragonBattle() != null) {
            Location portal = k.boss.getWorld().getEnderDragonBattle().getEndPortalLocation();
            if (portal != null) {
                return portal.clone().add(0.5, 1.0, 0.5);
            }
        }
        return k.boss.getLocation();
    }

    /**
     * Ob ein Baustein in dieser Drachenphase feuern darf [R49b F49c] - rein. Ohne
     * {@code bei-phase} immer; mit {@code bei-phase} nur in einer der Phasen (klein). Ein
     * Wesen ohne Drachenphase ({@code phase} null) feuert einen solchen Baustein nie.
     */
    static boolean phasePasst(Gegnerwerte.Baustein b, String phase) {
        List<String> phasen = liste(b, "bei-phase");
        if (phasen.isEmpty() && !b.werte().containsKey("bei-phase")) {
            return true;
        }
        return phase != null && phasen.contains(phase);
    }

    /** Die Phase eines Enderdrachen (klein) - sonst null [R49b F49c]. */
    static String drachenphase(org.bukkit.entity.Entity wesen) {
        if (wesen instanceof org.bukkit.entity.EnderDragon drache && drache.getPhase() != null) {
            return drache.getPhase().name().toLowerCase(Locale.ROOT);
        }
        return null;
    }

    /** Der erste Baustein dieser Art, dessen Wirkung das kann - oder null [G47]. */
    static Gegnerwerte.Baustein erster(Gegnerwerte.Art art, Predicate<Wirkung> kann) {
        if (art == null) {
            return null;
        }
        for (Gegnerwerte.Baustein b : art.bausteine()) {
            Wirkung w = TAFEL.get(b.typ());
            if (w != null && kann.test(w)) {
                return b;
            }
        }
        return null;
    }

    /** Die Typen, die Gefolge rufen - fuer die Klagen des Lesers [G48]. */
    static java.util.Set<String> gefolgeTypen() {
        java.util.Set<String> aus = new java.util.TreeSet<>();
        TAFEL.forEach((typ, w) -> {
            if (w.ruftGefolge()) {
                aus.add(typ);
            }
        });
        return aus;
    }

    /** Die Takt-Bausteine dieser Art (ohne Ereignis-Bausteine) [G47]. */
    static List<Gegnerwerte.Baustein> imTakt(Gegnerwerte.Art art) {
        List<Gegnerwerte.Baustein> aus = new java.util.ArrayList<>();
        for (Gegnerwerte.Baustein b : art.bausteine()) {
            Wirkung w = TAFEL.get(b.typ());
            if (w != null && w.imTakt()) {
                aus.add(b);
            }
        }
        return aus;
    }

    /** Eine Textliste der Zeile, klein - sonst leer [G47]. */
    static List<String> liste(Gegnerwerte.Baustein b, String schluessel) {
        Object roh = b.werte().get(schluessel);
        if (!(roh instanceof List<?> l)) {
            return List.of();
        }
        List<String> aus = new java.util.ArrayList<>();
        for (Object o : l) {
            if (o != null) {
                aus.add(String.valueOf(o).trim().toLowerCase(Locale.ROOT));
            }
        }
        return aus;
    }

    // ------------------------------------------------------------------ Helfer

    /** Eine Trankwirkung nach Namen - oder null. */
    static PotionEffectType wirkung(String name) {
        if (name == null) {
            return null;
        }
        NamespacedKey k = NamespacedKey.fromString(name.toLowerCase(Locale.ROOT));
        return k == null ? null : Registry.EFFECT.get(k);
    }

    /**
     * Ein Partikel nach Namen - oder null. Auch null fuer einen Partikel mit DATENPFLICHT
     * [Q45 G4] (dust, block, item ...): {@code spawnParticle} ohne Daten wirft, und im Takt
     * haette ein Wurf den ganzen Durchlauf abgebrochen.
     */
    static Particle partikel(String name) {
        if (name == null) {
            return null;
        }
        try {
            Particle p = Particle.valueOf(name.toUpperCase(Locale.ROOT));
            return p.getDataType() == Void.class ? p : null;
        } catch (IllegalArgumentException fehler) {
            return null;
        }
    }

    /** Ein Attribut nach Namen - oder null. */
    static Attribute attribut(String name) {
        NamespacedKey k = NamespacedKey.fromString(name.toLowerCase(Locale.ROOT));
        return k == null ? null : Registry.ATTRIBUTE.get(k);
    }

    /** Setzt ein Grundattribut, wenn das Wesen es hat. */
    static void setze(LivingEntity e, String name, double wert) {
        Attribute a = attribut(name);
        if (a == null) {
            return;
        }
        AttributeInstance i = e.getAttribute(a);
        if (i != null) {
            i.setBaseValue(wert);
        }
    }

    /** Der naechste (oder entfernteste) Teilnehmer in Reichweite - oder null. */
    static Player ziel(Kampfhand h, Gegnerkampf k, int reichweite, boolean entferntester) {
        Location hier = k.boss.getLocation();
        double r2 = (double) reichweite * reichweite;
        Comparator<Player> nach = Comparator.comparingDouble(
                p -> p.getLocation().distanceSquared(hier));
        return h.teilnehmer(k).stream()
                .filter(p -> p.getLocation().distanceSquared(hier) <= r2)
                .max(entferntester ? nach : nach.reversed()).orElse(null);
    }

    private static void wirke(LivingEntity ziel, Gegnerwerte.Baustein b) {
        PotionEffectType typ = wirkung(b.text("wirkung", null));
        if (typ != null) {
            ziel.addPotionEffect(new PotionEffect(typ, 20 * Math.max(1,
                    b.zahl("dauer-sekunden", 2)), Math.max(0, b.zahl("staerke", 0))));
        }
        int feuer = b.zahl("feuer-sekunden", 0);
        if (feuer > 0) {
            ziel.setFireTicks(Math.max(ziel.getFireTicks(), 20 * feuer));
        }
    }

    /** Ob unter diesem Ort Boden ist (bis 6 Bloecke tief) - gegen Ziehen ueber Abgruende. */
    static boolean bodenUnter(Location wo) {
        World w = wo.getWorld();
        for (int dy = 1; dy <= 6; dy++) {
            Block b = w.getBlockAt(wo.getBlockX(), wo.getBlockY() - dy, wo.getBlockZ());
            if (b.getType().isSolid()) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ Die 15

    /** Greift an - auch als friedliches Grundwesen (Pferd, Schwein). */
    static final class Nahkampf implements Wirkung {
        @Override
        public void takt(Kampfhand h, Gegnerkampf k, Gegnerwerte.Baustein b) {
            Player p = ziel(h, k, b.reichweite(), false);
            if (p == null) {
                return;
            }
            if (k.boss instanceof Mob mob) {
                mob.setTarget(p);
            }
            if (p.getLocation().distanceSquared(k.boss.getLocation()) <= 6.25) {
                p.damage(b.kommazahl("schaden", 4.0), k.boss);
            }
        }
    }

    /** Wirkung beim Schlag oder Geschoss. */
    static final class Treffer implements Wirkung {
        @Override
        public void treffer(LivingEntity quelle, Gegnerwerte.Baustein b, LivingEntity ziel) {
            wirke(ziel, b);
        }

        @Override
        public boolean imTakt() {
            return false;
        }
    }

    /** Ansprung auf das Ziel. */
    static final class Sprung implements Wirkung {
        @Override
        public void takt(Kampfhand h, Gegnerkampf k, Gegnerwerte.Baustein b) {
            Player p = ziel(h, k, b.reichweite(), false);
            if (p == null) {
                return;
            }
            Vector richtung = p.getLocation().toVector().subtract(k.boss.getLocation().toVector());
            if (richtung.lengthSquared() < 0.01) {
                return;
            }
            k.boss.setVelocity(richtung.normalize().multiply(b.kommazahl("staerke", 1.0))
                    .setY(0.45));
        }
    }

    /** Angekuendigter Flaechentreffer: erst der Partikelring, dann der Schlag. */
    static final class Kreis implements Wirkung {
        @Override
        public void takt(Kampfhand h, Gegnerkampf k, Gegnerwerte.Baustein b) {
            Location mitte;
            if ("selbst".equals(b.text("mitte", "ziel"))) {
                mitte = k.boss.getLocation();
            } else {
                Player p = ziel(h, k, b.reichweite(), false);
                if (p == null) {
                    return;
                }
                mitte = p.getLocation();
            }
            double radius = b.kommazahl("radius", 4.0);
            World w = mitte.getWorld();
            for (int i = 0; i < 24; i++) {
                double winkel = Math.PI * 2.0 * i / 24.0;
                w.spawnParticle(Particle.FLAME, mitte.clone().add(Math.cos(winkel) * radius,
                        0.2, Math.sin(winkel) * radius), 1, 0, 0, 0, 0);
            }
            int vorwarnung = Math.max(10, b.zahl("vorwarnung-ticks", 40));
            Location fest = mitte.clone();
            h.spaeter(vorwarnung, () -> {
                if (!k.boss.isValid()) {
                    return;
                }
                if (b.jaNein("blitz", false)) {
                    w.strikeLightningEffect(fest);
                }
                w.spawnParticle(Particle.EXPLOSION, fest, 2, radius / 2, 0.2, radius / 2, 0);
                double r2 = radius * radius;
                for (Player p : h.teilnehmer(k)) {
                    if (p.getLocation().distanceSquared(fest) <= r2) {
                        p.damage(b.kommazahl("schaden", 6.0), k.boss);
                        wirke(p, b);
                    }
                }
            });
        }
    }

    /** Geschosse - ohne Brand und Krater (Riegel in der Gegnerwache). */
    static final class Wurf implements Wirkung {
        @Override
        public void takt(Kampfhand h, Gegnerkampf k, Gegnerwerte.Baustein b) {
            Player p = ziel(h, k, b.reichweite(), "entferntester".equals(b.text("ziel",
                    "naechster")));
            if (p == null) {
                return;
            }
            Class<? extends Projectile> art = switch (b.text("geschoss", "snowball")) {
                case "small_fireball" -> SmallFireball.class;
                case "fireball" -> Fireball.class;
                case "wind_charge" -> WindCharge.class;
                case "arrow" -> Arrow.class;
                case "shulker_bullet" -> ShulkerBullet.class;
                case "llama_spit" -> LlamaSpit.class;
                case "dragon_fireball" -> org.bukkit.entity.DragonFireball.class; // [R49b F49c]
                default -> Snowball.class;
            };
            int anzahl = Math.max(1, Math.min(5, b.zahl("anzahl", 1)));
            for (int i = 0; i < anzahl; i++) {
                Vector richtung = p.getEyeLocation().toVector()
                        .subtract(k.boss.getEyeLocation().toVector());
                if (richtung.lengthSquared() < 0.01) {
                    return;
                }
                Projectile g = k.boss.launchProjectile(art, richtung.normalize().multiply(1.2));
                Gegnermarke.markiereGeschoss(g);
                if (g instanceof Fireball f) {
                    f.setIsIncendiary(false);
                    f.setYield(0.0F);
                }
                if (g instanceof ShulkerBullet s) {
                    s.setTarget(p);
                }
            }
        }
    }

    /** Trankwirkung im Umkreis - auf Spieler oder auf das eigene Gefolge. */
    static final class Aura implements Wirkung {
        @Override
        public void takt(Kampfhand h, Gegnerkampf k, Gegnerwerte.Baustein b) {
            double r2 = Math.pow(b.kommazahl("radius", 6.0), 2);
            Location hier = k.boss.getLocation();
            if ("gefolge".equals(b.text("auf", "spieler"))) {
                for (org.bukkit.entity.Entity e : k.boss.getNearbyEntities(16, 8, 16)) {
                    if (e instanceof LivingEntity l && k.gefolge.contains(e.getUniqueId())
                            && e.getLocation().distanceSquared(hier) <= r2) {
                        wirke(l, b);
                    }
                }
                return;
            }
            hier.getWorld().spawnParticle(Particle.WITCH, hier, 20, 2, 1, 2, 0);
            for (Player p : h.teilnehmer(k)) {
                if (p.getLocation().distanceSquared(hier) <= r2) {
                    wirke(p, b);
                }
            }
        }
    }

    /** Gefolge rufen - gezaehlt, mit Lebensdauer. */
    static final class Ruf implements Wirkung {
        @Override
        public boolean ruftGefolge() {
            return true;
        }

        @Override
        public void takt(Kampfhand h, Gegnerkampf k, Gegnerwerte.Baustein b) {
            EntityType typ = EntityType.fromName(b.text("wesen", "zombie"));
            if (typ == null || !typ.isAlive()) {
                return;
            }
            int hoechstens = b.zahl("hoechstens", 6);
            int anzahl = Math.max(1, b.zahl("anzahl", 1));
            Location mitte = rufmitte(k, b); // [R49b F49c] mitte: selbst | portal
            double abstand = Math.max(0.0, b.kommazahl("abstand", 2.0));
            for (int i = 0; i < anzahl && k.gefolge.size() < hoechstens; i++) {
                double winkel = Math.PI * 2.0 * i / anzahl;
                Location wo = mitte.clone().add(Math.cos(winkel) * abstand, 0.0,
                        Math.sin(winkel) * abstand);
                h.rufe(k, typ, wo, b.kommazahl("groesse", 1.0),
                        b.zahl("lebensdauer-sekunden", 90));
            }
        }
    }

    /** Sprung hinter das Ziel - nur auf freien Raum, nur innerhalb der Leine. */
    static final class Blink implements Wirkung {
        @Override
        public void takt(Kampfhand h, Gegnerkampf k, Gegnerwerte.Baustein b) {
            Player p = ziel(h, k, b.reichweite(), false);
            if (p == null) {
                return;
            }
            Vector blick = p.getLocation().getDirection().setY(0);
            if (blick.lengthSquared() < 0.01) {
                return;
            }
            Location dort = p.getLocation().clone().subtract(blick.normalize().multiply(2.0));
            if (!dort.getBlock().isPassable()
                    || !dort.clone().add(0, 1, 0).getBlock().isPassable()
                    || !bodenUnter(dort.clone().add(0, 1, 0))) {
                return;
            }
            dort.setDirection(p.getLocation().toVector().subtract(dort.toVector()));
            k.boss.getWorld().spawnParticle(Particle.PORTAL, k.boss.getLocation(), 30, 0.5, 1,
                    0.5, 0.1);
            k.boss.teleport(dort);
        }
    }

    /** Heranziehen - mit Rettungsnetz nie ueber einem Abgrund. */
    static final class Zug implements Wirkung {
        @Override
        public void takt(Kampfhand h, Gegnerkampf k, Gegnerwerte.Baustein b) {
            Player p = ziel(h, k, b.reichweite(), false);
            if (p == null) {
                return;
            }
            Vector hin = k.boss.getLocation().toVector().subtract(p.getLocation().toVector());
            if (hin.lengthSquared() < 4.0) {
                return;
            }
            if (k.netz) {
                Location mitte = p.getLocation().clone().add(hin.clone().multiply(0.5));
                if (!bodenUnter(mitte.add(0, 1, 0))) {
                    return;
                }
            }
            p.setVelocity(hin.normalize().multiply(b.kommazahl("staerke", 0.6)).setY(0.2));
        }
    }

    /** Wegstossen - in Welten mit Rettungsnetz gesperrt (nie Richtung Leere). */
    static final class Stoss implements Wirkung {
        @Override
        public void takt(Kampfhand h, Gegnerkampf k, Gegnerwerte.Baustein b) {
            if (k.netz) {
                return;
            }
            Player p = ziel(h, k, b.reichweite(), false);
            if (p == null) {
                return;
            }
            Vector weg = p.getLocation().toVector().subtract(k.boss.getLocation().toVector());
            if (weg.lengthSquared() < 0.01) {
                return;
            }
            p.setVelocity(weg.normalize().multiply(b.kommazahl("staerke", 0.8)).setY(0.3));
        }
    }

    /** Staerkere Werte ab einem Lebensanteil (einmal je Kampf, ueber die Takt-Regel). */
    static final class Zorn implements Wirkung {
        @Override
        public void takt(Kampfhand h, Gegnerkampf k, Gegnerwerte.Baustein b) {
            Object roh = b.werte().get("attribute");
            if (roh instanceof Map<?, ?> attribute) {
                attribute.forEach((name, wert) -> {
                    if (wert instanceof Number n) {
                        setze(k.boss, String.valueOf(name), n.doubleValue());
                    }
                });
            }
            k.boss.getWorld().spawnParticle(Particle.ANGRY_VILLAGER, k.boss.getEyeLocation(),
                    8, 0.6, 0.4, 0.6, 0);
        }
    }

    /** Heilt sich selbst. */
    static final class Heilung implements Wirkung {
        @Override
        public void takt(Kampfhand h, Gegnerkampf k, Gegnerwerte.Baustein b) {
            AttributeInstance max = k.boss.getAttribute(Attribute.MAX_HEALTH);
            double hoechst = max == null ? k.boss.getHealth() : max.getValue();
            k.boss.setHealth(Math.min(hoechst, k.boss.getHealth() + b.kommazahl("menge", 10.0)));
            k.boss.getWorld().spawnParticle(Particle.HEART, k.boss.getEyeLocation(), 5, 0.5,
                    0.5, 0.5, 0);
        }
    }

    /** Panzer, Abtauchen, gedaempfte Geschosse - eine Zeit lang. */
    static final class Schild implements Wirkung {
        @Override
        public void takt(Kampfhand h, Gegnerkampf k, Gegnerwerte.Baustein b) {
            k.schildBisMs = h.jetztMs() + 1000L * b.zahl("dauer-sekunden", 4);
            k.schildProzent = Math.max(0, Math.min(100, b.zahl("prozent", 50)));
            k.schildNurGeschosse = b.jaNein("nur-geschosse", false);
            k.boss.getWorld().spawnParticle(Particle.ENCHANTED_HIT, k.boss.getEyeLocation(),
                    20, 0.6, 0.6, 0.6, 0);
        }

        @Override
        public double getroffen(Gegnerkampf k, Gegnerwerte.Baustein b, double schaden,
                                Schlag schlag) {
            if (schlag.jetztMs() >= k.schildBisMs || (k.schildNurGeschosse && !schlag.geschoss())) {
                return schaden;
            }
            return schaden * (100.0 - k.schildProzent) / 100.0;
        }
    }

    /** Flieht vor dem naechsten Spieler - fuer Glueckstiere (im Takt der Gegnerwache). */
    static final class Flucht implements Wirkung {
        @Override
        public void takt(Kampfhand h, Gegnerkampf k, Gegnerwerte.Baustein b) {
            Player p = ziel(h, k, b.reichweite(), false);
            if (p == null) {
                return;
            }
            Vector weg = k.boss.getLocation().toVector().subtract(p.getLocation().toVector());
            if (weg.lengthSquared() < 0.01) {
                return;
            }
            k.boss.setVelocity(weg.normalize().multiply(b.kommazahl("staerke", 0.5)).setY(0.1));
        }
    }

    /** Wirkung beim Tod - Partikel, auf Wunsch eine Trankwirkung im Umkreis. */
    static final class BeimTod implements Wirkung {
        @Override
        public void tod(LivingEntity wesen, Gegnerwerte.Baustein b) {
            Particle art = partikel(b.text("partikel", "cloud"));
            double radius = b.kommazahl("radius", 3.0);
            if (art != null) {
                wesen.getWorld().spawnParticle(art, wesen.getLocation(), 40, radius / 2, 0.5,
                        radius / 2, 0);
            }
            if (wirkung(b.text("wirkung", null)) != null) {
                for (org.bukkit.entity.Entity e : wesen.getNearbyEntities(radius, radius, radius)) {
                    if (e instanceof Player p) {
                        wirke(p, b);
                    }
                }
            }
        }

        @Override
        public boolean imTakt() {
            return false;
        }
    }

    // ------------------------------------------------------------------ Die 6 aus G47

    /**
     * "Brennt leichter" [G47, Erntewaechter]: Schaden der Ursachen aus {@code ursachen} (klein,
     * wie {@code immun:}) mal {@code prozent}/100. Nur Ereignis, kein Takt.
     */
    static final class Schwaeche implements Wirkung {
        @Override
        public double getroffen(Gegnerkampf k, Gegnerwerte.Baustein b, double schaden,
                                Schlag schlag) {
            return Bausteinrechnung.schwaeche(schaden, schlag.ursache(), liste(b, "ursachen"),
                    b.zahl("prozent", 150));
        }

        @Override
        public boolean imTakt() {
            return false;
        }
    }

    /**
     * Ein zurueckgeschlagener Feuerball trifft doppelt [G47, Glutmutter]: statt der 1000
     * Vanilla-Schaden (Ghast sofort tot) genau {@code grund} mal {@code prozent}/100. Seine
     * Explosion danach traegt bei Vanilla ebenfalls 1000 - sie zaehlt nicht noch einmal: Die
     * Wache sagt sie ab ({@link #sagtAb}, G48), der Trefferschutz des Aufpralls bleibt.
     */
    static final class Rueckschlag implements Wirkung {
        /** Die Ursache der Explosion, klein wie {@link Schlag#ursache()}. */
        static final String EXPLOSION = "entity_explosion";

        @Override
        public boolean sagtAb(Gegnerwerte.Baustein b, Schlag schlag) {
            return schlag.zurueckgeschlagen() && EXPLOSION.equals(schlag.ursache());
        }

        @Override
        public double getroffen(Gegnerkampf k, Gegnerwerte.Baustein b, double schaden,
                                Schlag schlag) {
            if (!schlag.zurueckgeschlagen()) {
                return schaden;
            }
            if (sagtAb(b, schlag)) {
                // Nie erreicht - die Wache hat abgesagt; zaehlt ein Aufrufer doch: nichts.
                return 0.0;
            }
            return Bausteinrechnung.rueckschlag(b.kommazahl("grund", 6.0), b.zahl("prozent", 200));
        }

        @Override
        public boolean imTakt() {
            return false;
        }
    }

    /**
     * Unsichtbar, solange kein Spieler naeher als {@code abstand} ist [G47,
     * Schattenwanderer]. Eine KURZE Trankwirkung ohne Partikel und ohne Anzeige, je Takt neu
     * gesetzt - endet der Takt, laeuft sie von selbst ab (nichts bleibt am gespeicherten
     * Wesen haengen). Verraten wird es von seinen Partikeln.
     */
    static final class Unsichtbar implements Wirkung {
        @Override
        public void takt(Kampfhand h, Gegnerkampf k, Gegnerwerte.Baustein b) {
            Player p = ziel(h, k, b.reichweite(), false);
            double naechster = p == null ? -1.0
                    : p.getLocation().distance(k.boss.getLocation());
            if (Bausteinrechnung.verborgen(naechster, b.kommazahl("abstand", 6.0))) {
                k.boss.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY,
                        20 * Math.max(1, b.zahl("dauer-sekunden", 3)), 0, true, false, false));
            } else {
                k.boss.removePotionEffect(PotionEffectType.INVISIBILITY);
            }
        }

        @Override
        public void ende(LivingEntity wesen, Gegnerwerte.Baustein b) {
            wesen.removePotionEffect(PotionEffectType.INVISIBILITY);
        }
    }

    /** Wird beim Ansehen nicht wuetend [G47, Schattenwanderer] - die Wache sagt ab. */
    static final class Gelassen implements Wirkung {
        @Override
        public boolean gelassen() {
            return true;
        }

        @Override
        public boolean imTakt() {
            return false;
        }
    }

    /**
     * Der Knall ohne Rueckstoss [G47, Sturmkriecher]: Die Vanilla-Explosion wird abgesagt;
     * statt ihrer Schaden an Spielern im {@code radius} (voll in der Mitte, linear bis 0 am
     * Rand), als Explosionsschaden OHNE Explosion - kein Block, kein Rueckstoss, niemand
     * faellt in die Leere.
     */
    static final class Knall implements Wirkung {
        @Override
        public boolean ersetztExplosion() {
            return true;
        }

        @Override
        public void explosion(LivingEntity wesen, Gegnerwerte.Baustein b) {
            Location mitte = wesen.getLocation();
            World w = mitte.getWorld();
            double radius = b.kommazahl("radius", 4.0);
            double schaden = b.kommazahl("schaden", 8.0);
            w.spawnParticle(Particle.EXPLOSION, mitte, 3, radius / 3, 0.3, radius / 3, 0);
            Particle funken = partikel(b.text("partikel", "electric_spark"));
            if (funken != null) {
                w.spawnParticle(funken, mitte, 40, radius / 2, 0.6, radius / 2, 0.05);
            }
            DamageSource quelle = DamageSource.builder(DamageType.EXPLOSION)
                    .withCausingEntity(wesen).withDirectEntity(wesen).build();
            for (Player p : w.getPlayers()) {
                if (p.isDead() || p.getGameMode() == GameMode.SPECTATOR
                        || p.getGameMode() == GameMode.CREATIVE) {
                    continue;
                }
                double s = Bausteinrechnung.knall(schaden, radius,
                        p.getLocation().distance(mitte));
                if (s > 0.0) {
                    p.damage(s, quelle);
                }
            }
        }

        @Override
        public boolean imTakt() {
            return false;
        }
    }

    /**
     * Zerstoert dieser Gegner (oder sein Gefolge, oder ihr Geschoss) ein Boot, kommt es als
     * Gegenstand zum Fahrer zurueck [G47, Hafenwerder] - die Wache haelt das Ereignis.
     */
    static final class Boot implements Wirkung {
        @Override
        public boolean schuetztBoot() {
            return true;
        }

        @Override
        public boolean imTakt() {
            return false;
        }
    }
}
