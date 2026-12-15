package de.freimarken.paper;

import de.freimarken.kern.Gegnerablage;
import de.freimarken.kern.Gegnerwerte;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;

/**
 * Ein laufender Kampf [12.12.2026, Q45] - NUR im Speicher. Was Geld betrifft, steht in der
 * Kampfzeile der Ablage (Kennung {@link #id}); endet der Server mitten im Kampf, erstattet
 * der naechste Start das Lockmittel.
 */
final class Gegnerkampf {

    /** Was ein Spieler beigetragen hat. */
    static final class Beitrag {
        double schaden;
        double heilung;
        double abgewehrt;
        int anwesendMinuten;
        long anwesendMs;
        long letzterTrefferMs;
    }

    final UUID id;
    final Gegnerwerte.Art art;
    final Gegnerwerte.Auftritt auftritt;
    final String welt;
    final Gegnerablage.Weg weg;
    final UUID beschwoerer;
    final LivingEntity boss;
    final Location anker;
    final BossBar leiste;
    final boolean netz;
    final Map<UUID, Beitrag> beitraege = new LinkedHashMap<>();
    final Set<UUID> gefolge = new LinkedHashSet<>();
    final Map<UUID, Long> gefolgeBis = new HashMap<>();
    final Map<String, Long> zuletzt = new HashMap<>();
    final Map<UUID, Integer> netzZaehler = new HashMap<>();
    /** Zweitkonten je Teilnehmer, asynchron gefragt [Q45 G4]; fehlt einer: eigene Gruppe. */
    final Map<UUID, Set<UUID>> adressen = new HashMap<>();
    final Set<UUID> angefragt = new LinkedHashSet<>();
    /**
     * Der letzte EIGENE Schlag je Spieler (ms; Nahkampf oder eigenes Geschoss) [G48] - fuer
     * den Brandschaden. Nicht {@link Beitrag#letzterTrefferMs}: den setzt auch Einstecken.
     */
    final Map<UUID, Long> letzterSchlagMs = new LinkedHashMap<>();
    double schadenGesamt;
    double grundleben;
    int teilnehmerFuerLeben = 1;
    long schildBisMs;
    double schildProzent;
    boolean schildNurGeschosse;
    long letzterSpielerMs;
    /** [R49 F] Ob dieser Vanilla-Kampf einen Platz (Topf) haelt. */
    boolean mitPlatz;

    Gegnerkampf(UUID id, Gegnerwerte.Art art, Gegnerwerte.Auftritt auftritt, String welt,
                Gegnerablage.Weg weg, UUID beschwoerer, LivingEntity boss, Location anker,
                BossBar leiste, boolean netz, long jetztMs) {
        this.id = id;
        this.art = art;
        this.auftritt = auftritt;
        this.welt = welt;
        this.weg = weg;
        this.beschwoerer = beschwoerer;
        this.boss = boss;
        this.anker = anker;
        this.leiste = leiste;
        this.netz = netz;
        this.grundleben = art.leben();
        this.letzterSpielerMs = jetztMs;
    }

    Beitrag von(UUID spieler) {
        return beitraege.computeIfAbsent(spieler, k -> new Beitrag());
    }

    /** Der Lebensanteil des Bosses in Prozent seines Hoechstlebens. */
    double lebenProzent(double leben, double hoechst) {
        return hoechst <= 0.0 ? 0.0 : leben * 100.0 / hoechst;
    }
}
