package de.freimarken.paper;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Projectile;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.projectiles.ProjectileSource;

/**
 * DIE MARKEN DER GEGNER [12.12.2026, Q45] - EINE Stelle fuer die Frage "ist dieses Wesen
 * ein Gegner, und welcher Art".
 *
 * <p>{@code freimarken:gegner} = {@code art:generation} fuer Bosse und ihr Gefolge (Gefolge
 * mit Art {@code +gefolge}): Die Generation ist je Serverlauf neu gewuerfelt, ein Boss aus
 * einem frueheren Lauf ist eine Waise und wird beim Laden entfernt. {@code freimarken:elite}
 * = Art fuer besondere Mobs und Glueckstiere - sie sind gewoehnliche, gespeicherte Wesen.
 * {@code freimarken:lockmittel} = Art auf einem Lockmittel.
 *
 * <p>Die Lohnregel haengt hier ({@link #lohnfaktor}): Boss und Gefolge zahlen NIE
 * Jaegerlohn (der Topf zahlt), ein besonderer Mob zahlt den Faktor seiner Art. So kann
 * nichts zweimal zahlen.
 */
final class Gegnermarke {

    static final NamespacedKey GEGNER = new NamespacedKey("freimarken", "gegner");
    static final NamespacedKey ELITE = new NamespacedKey("freimarken", "elite");
    static final NamespacedKey FAKTOR = new NamespacedKey("freimarken", "elite_faktor");
    static final NamespacedKey LOCKMITTEL = new NamespacedKey("freimarken", "lockmittel");
    /** Die Vorsilbe der Gefolge-Marke hinter der Art. */
    static final String GEFOLGE = "+gefolge";
    /**
     * Ein Geschoss eines markierten Wesens [G47] - beim Abschuss gesetzt. Ein
     * zurueckgeschlagener Feuerball wechselt seinen Schuetzen zum Spieler; die Marke bleibt,
     * und damit der Riegel "kein Block" und der Rueckschlag-Baustein.
     */
    static final NamespacedKey GESCHOSS = new NamespacedKey("freimarken", "gegner_geschoss");

    private Gegnermarke() {
    }

    /** Boss oder Gefolge dieses Laufs oder eines frueheren? */
    static boolean istGegner(Entity e) {
        return e != null && e.getPersistentDataContainer().has(GEGNER, PersistentDataType.STRING);
    }

    /** Besonderer Mob oder Glueckstier? */
    static boolean istElite(Entity e) {
        return e != null && e.getPersistentDataContainer().has(ELITE, PersistentDataType.STRING);
    }

    /** Irgendein markiertes Wesen - die Frage der Zaehm-, Zucht- und Blocksperren. */
    static boolean markiert(Entity e) {
        return istGegner(e) || istElite(e);
    }

    /** Das Wesen hinter einem Geschoss (oder das Wesen selbst) - markiert? */
    static boolean markiertOderGeschoss(Entity e) {
        if (markiert(e)) {
            return true;
        }
        if (e instanceof Projectile p) {
            if (istGeschoss(p)) {
                return true;
            }
            ProjectileSource quelle = p.getShooter();
            return quelle instanceof Entity schuetze && markiert(schuetze);
        }
        return false;
    }

    /** Traegt das Geschoss die Marke eines Gegners [G47] - auch nach dem Zurueckschlagen? */
    static boolean istGeschoss(Entity e) {
        return e instanceof Projectile
                && e.getPersistentDataContainer().has(GESCHOSS, PersistentDataType.BYTE);
    }

    /** Markiert ein Geschoss eines markierten Wesens [G47]. */
    static void markiereGeschoss(Projectile p) {
        p.getPersistentDataContainer().set(GESCHOSS, PersistentDataType.BYTE, (byte) 1);
    }

    /** Der Wert der Gegnermarke - oder null. */
    static String gegner(Entity e) {
        return e == null ? null
                : e.getPersistentDataContainer().get(GEGNER, PersistentDataType.STRING);
    }

    /** Die Generation aus einem Markenwert {@code art:generation}. */
    static String generation(String wert) {
        if (wert == null) {
            return null;
        }
        int i = wert.lastIndexOf(':');
        return i < 0 ? null : wert.substring(i + 1);
    }

    /** Markiert einen Boss (oder mit {@code gefolge} sein Gefolge). */
    static void markiereGegner(Entity e, String art, String generation, boolean gefolge) {
        e.getPersistentDataContainer().set(GEGNER, PersistentDataType.STRING,
                art + (gefolge ? GEFOLGE : "") + ":" + generation);
    }

    /** Markiert einen besonderen Mob oder ein Glueckstier mit seinem Lohnfaktor. */
    static void markiereElite(Entity e, String art, int faktor) {
        PersistentDataContainer pdc = e.getPersistentDataContainer();
        pdc.set(ELITE, PersistentDataType.STRING, art);
        pdc.set(FAKTOR, PersistentDataType.INTEGER, Math.max(0, faktor));
    }

    /**
     * DIE LOHNREGEL - die eine Stelle, die die Verdienstwache fragt: wie oft der Jaegerlohn
     * der Grundart zaehlt. 1 fuer gewoehnliche Wesen, 0 fuer Boss und Gefolge, der Faktor
     * der Art fuer besondere Mobs (0 fuer Glueckstiere).
     */
    static int lohnfaktor(Entity e) {
        if (istGegner(e)) {
            return 0;
        }
        if (istElite(e)) {
            Integer f = e.getPersistentDataContainer().get(FAKTOR, PersistentDataType.INTEGER);
            return f == null ? 0 : Math.max(0, f);
        }
        return 1;
    }

    /** Der bezahlte Preis eines Lockmittels [Q45 G3] - Grundlage der Neustart-Erstattung. */
    static final NamespacedKey LOCKMITTEL_PREIS = new NamespacedKey("freimarken",
            "lockmittel_preis");

    /**
     * Ein Lockmittel als Gegenstand [Q45 G3]: Art und bezahlter Preis in der PDC - ein
     * Spieler kann sie nicht setzen (nicht faelschbar), und ein Stapel nimmt nur ein
     * Lockmittel derselben Art zum selben Preis auf (nicht stapelbar mit Fremdem).
     */
    static ItemStack lockmittelStueck(Material grund, String art, String name, long preis) {
        ItemStack s = new ItemStack(grund, 1);
        s.editMeta(meta -> {
            meta.displayName(net.kyori.adventure.text.Component.text(name));
            meta.getPersistentDataContainer().set(LOCKMITTEL, PersistentDataType.STRING, art);
            meta.getPersistentDataContainer().set(LOCKMITTEL_PREIS, PersistentDataType.LONG,
                    preis);
        });
        return s;
    }

    /** Der bezahlte Preis - ohne Angabe die Vorgabe (der heutige Preis der Art). */
    static long lockmittelPreis(ItemStack stueck, long vorgabe) {
        if (stueck == null || !stueck.hasItemMeta()) {
            return vorgabe;
        }
        Long p = stueck.getItemMeta().getPersistentDataContainer().get(LOCKMITTEL_PREIS,
                PersistentDataType.LONG);
        return p == null || p <= 0L ? vorgabe : p;
    }

    /** Die Art eines Lockmittels - oder null. */
    static String lockmittel(ItemStack stueck) {
        if (stueck == null || !stueck.hasItemMeta()) {
            return null;
        }
        return stueck.getItemMeta().getPersistentDataContainer().get(LOCKMITTEL,
                PersistentDataType.STRING);
    }
}
