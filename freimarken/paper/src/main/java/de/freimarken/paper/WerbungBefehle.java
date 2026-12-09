package de.freimarken.paper;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.LiteralCommandNode;
import de.freimarken.kern.Gravurbuch;
import de.freimarken.kern.Kistenshop;
import de.freimarken.kern.Shopablage;
import de.freimarken.kern.Werbebuch;
import de.freimarken.kern.Werbewerte;
import de.freimarken.kern.Werbung;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

/**
 * {@code /werbung} - die Marktwerbung [07.12.2026, C4]. Der Hauptweg ist der Marktvogt
 * (Ortsmenue {@code werbung}); der Befehl ist der Rueckfall und derselbe Weg, den die
 * Ja-Knoepfe tippen.
 *
 * <p>{@code markt <nr> <tage> [bestaetigen]} hebt den eigenen Shop Nummer {@code nr} (aus der
 * Liste) in {@code /markt} hervor - laeuft schon eine Hervorhebung, verlaengert derselbe Weg
 * sie. {@code aushang <wochen> <text...>} haengt eine Zeile im Kontor aus ("bestaetigen" als
 * letztes Wort), {@code verlaengern <id> <wochen> [bestaetigen]} verlaengert die eigene
 * Aushangzeile. Bestaetigt wird nur das GEMERKTE Angebot und nur einmal: Der Merker faellt
 * beim Bestaetigen, eine zweite Bestaetigung fragt neu. Ob der Shop dem Spieler gehoert,
 * fragt die Bestaetigung die Shopablage selbst - nie die Liste von vorhin.
 *
 * <p>{@code entfernen <id>} nimmt eine anstoessige Aushangzeile ab (Team, ohne Erstattung).
 */
final class WerbungBefehle {

    /** {@code /werbung} - fuer jeden. */
    static final String RECHT = "freimarken.werbung";
    /** {@code /werbung entfernen} - das Team. */
    static final String RECHT_VERWALTEN = "freimarken.werbung.verwalten";
    static final String ARGUMENT = "werbung";
    static final String LISTE = "liste";
    static final String MARKT = "markt";
    static final String AUSHANG = "aushang";
    static final String VERLAENGERN = "verlaengern";
    static final String ENTFERNEN = "entfernen";
    static final String BESTAETIGEN = "bestaetigen";
    /** Die Kennung der Konsole beim Entfernen - das Buch verlangt immer eine. */
    static final UUID KONSOLE = new UUID(0L, 0L);

    /** Ein gemerktes Angebot - die Bestaetigung muss in allem gleich sein. */
    record Angebot(String art, Werbebuch.Stelle stelle, long id, int dauer, String text,
                   long preis) {
    }

    /** Ein eigener Shop mit seiner Listennummer. */
    record Eigener(int nr, Kistenshop shop) {
        Werbebuch.Stelle stelle() {
            return new Werbebuch.Stelle(shop.schildWelt(), shop.schildX(), shop.schildY(),
                    shop.schildZ());
        }

        String ort() {
            return shop.schildX() + " " + shop.schildY() + " " + shop.schildZ();
        }
    }

    private final Werbebuch buch;
    private final Shopablage shops;
    private final Sprache sprache;
    private final Supplier<ZoneId> zone;
    private final Blocktext.Namensgeber namen;
    private final Logger protokoll;
    private final Map<UUID, Angebot> angebote = new ConcurrentHashMap<>();
    /** Die Eckstand-Miete fuer die Menueseite - das Plugin haengt die Wirtschaftswerte an. */
    private volatile java.util.function.LongSupplier eckMiete =
            () -> de.freimarken.kern.Mietwerte.VORGABE_ECK_MIETE;
    /** Nach jeder Aenderung am Aushang - darf leer sein. */
    private Runnable nachAushang = () -> { };

    WerbungBefehle(Werbebuch buch, Shopablage shops, Sprache sprache, Supplier<ZoneId> zone,
                   Blocktext.Namensgeber namen, Logger protokoll) {
        if (buch == null || shops == null || sprache == null || zone == null || namen == null
                || protokoll == null) {
            throw new IllegalArgumentException("/werbung braucht Buch, Shops, Sprache, Zone,"
                    + " Namen und Protokoll");
        }
        this.buch = buch;
        this.shops = shops;
        this.sprache = sprache;
        this.zone = zone;
        this.namen = namen;
        this.protokoll = protokoll;
    }

    Werbebuch buch() {
        return buch;
    }

    /** Der Aushang zeichnet sich nach jeder Aenderung neu. */
    void nachAushang(Runnable was) {
        nachAushang = was == null ? () -> { } : was;
    }

    /** Der Baum - jedes Literal mit eigenem executes. */
    LiteralCommandNode<CommandSourceStack> werbung() {
        return Commands.literal(ARGUMENT)
                .requires(quelle -> quelle.getSender().hasPermission(RECHT))
                .executes(z -> antworte(z, () -> liste(z.getSource().getExecutor(),
                        darfVerwalten(z))))
                .then(Commands.literal(LISTE)
                        .executes(z -> antworte(z, () -> liste(z.getSource().getExecutor(),
                                darfVerwalten(z)))))
                .then(Commands.literal(MARKT)
                        .executes(z -> antworte(z, () -> liste(z.getSource().getExecutor(),
                                false)))
                        .then(Commands.argument("nr", IntegerArgumentType.integer(1))
                                .executes(z -> antworte(z, () -> liste(
                                        z.getSource().getExecutor(), false)))
                                .then(Commands.argument("tage", IntegerArgumentType.integer(1))
                                        .executes(z -> antworte(z, () -> markt(
                                                z.getSource().getExecutor(),
                                                IntegerArgumentType.getInteger(z, "nr"),
                                                IntegerArgumentType.getInteger(z, "tage"),
                                                false)))
                                        .then(Commands.literal(BESTAETIGEN)
                                                .executes(z -> antworte(z, () -> markt(
                                                        z.getSource().getExecutor(),
                                                        IntegerArgumentType.getInteger(z, "nr"),
                                                        IntegerArgumentType.getInteger(z,
                                                                "tage"), true)))))))
                .then(Commands.literal(AUSHANG)
                        .executes(z -> antworte(z, () -> liste(z.getSource().getExecutor(),
                                false)))
                        .then(Commands.argument("wochen", IntegerArgumentType.integer(1))
                                .executes(z -> antworte(z, () -> liste(
                                        z.getSource().getExecutor(), false)))
                                // Ein Restargument: "bestaetigen" am Ende bestaetigt.
                                .then(Commands.argument("text", StringArgumentType.greedyString())
                                        .executes(z -> antworte(z, () -> aushangBefehl(
                                                z.getSource().getExecutor(),
                                                IntegerArgumentType.getInteger(z, "wochen"),
                                                StringArgumentType.getString(z, "text")))))))
                .then(Commands.literal(VERLAENGERN)
                        .executes(z -> antworte(z, () -> liste(z.getSource().getExecutor(),
                                false)))
                        .then(Commands.argument("id", LongArgumentType.longArg(1L))
                                .executes(z -> antworte(z, () -> liste(
                                        z.getSource().getExecutor(), false)))
                                .then(Commands.argument("wochen", IntegerArgumentType.integer(1))
                                        .executes(z -> antworte(z, () -> verlaengern(
                                                z.getSource().getExecutor(),
                                                LongArgumentType.getLong(z, "id"),
                                                IntegerArgumentType.getInteger(z, "wochen"),
                                                false)))
                                        .then(Commands.literal(BESTAETIGEN)
                                                .executes(z -> antworte(z, () -> verlaengern(
                                                        z.getSource().getExecutor(),
                                                        LongArgumentType.getLong(z, "id"),
                                                        IntegerArgumentType.getInteger(z,
                                                                "wochen"), true)))))))
                .then(Commands.literal(ENTFERNEN)
                        .requires(quelle -> quelle.getSender().hasPermission(RECHT_VERWALTEN))
                        .executes(z -> antworte(z, () -> liste(z.getSource().getExecutor(),
                                true)))
                        .then(Commands.argument("id", LongArgumentType.longArg(1L))
                                .executes(z -> antworte(z, () -> entfernen(
                                        z.getSource().getExecutor(),
                                        LongArgumentType.getLong(z, "id"))))))
                .build();
    }

    private static boolean darfVerwalten(CommandContext<CommandSourceStack> z) {
        return z.getSource().getSender().hasPermission(RECHT_VERWALTEN);
    }

    // --- Die Zweige ----------------------------------------------------------------------

    /** {@code /werbung [liste]}: Preise, eigene Shops, laufende Werbung - fuers Team alle Zeilen. */
    List<Component> liste(Entity wer, boolean team) {
        UUID id = wer instanceof Player p ? p.getUniqueId() : null;
        try {
            return listeZeilen(id, team);
        } catch (RuntimeException fehler) {
            return stoerung("Liste", fehler);
        }
    }

    List<Component> listeZeilen(UUID id, boolean team) {
        Werbewerte w = buch.werte();
        List<Component> zeilen = new ArrayList<>(sprache.bau(MarkSatz.WERBUNG_KOPF, 1L,
                Einsatz.von("markt", sprache.betrag(w.marktJeTag()))
                        .mit("aushang", sprache.betrag(w.aushangJeWoche()))));
        if (!w.an()) {
            zeilen.addAll(sprache.bau(MarkSatz.WERBUNG_AUS, 1L, Einsatz.keine()));
        }
        if (id != null) {
            List<Eigener> eigene = eigeneShops(id);
            if (eigene.isEmpty()) {
                zeilen.addAll(sprache.bau(MarkSatz.WERBUNG_KEINE_SHOPS, 1L, Einsatz.keine()));
            }
            for (Eigener e : eigene) {
                zeilen.addAll(sprache.bau(MarkSatz.WERBUNG_SHOP, 1L, Einsatz.von("nr", e.nr())
                        .mit("ort", e.ort())));
            }
            for (Werbung x : buch.eigene(id)) {
                zeilen.addAll(laufendZeile(x));
            }
        }
        if (team) {
            for (Werbung x : buch.aushang()) {
                zeilen.addAll(sprache.bau(MarkSatz.WERBUNG_TEAM_ZEILE, 1L, Einsatz.von("id",
                        x.id()).mit("name", namen.von(x.spieler())).mit("text", x.text())));
            }
        }
        return zeilen;
    }

    private List<Component> laufendZeile(Werbung x) {
        if (Werbebuch.MARKT.equals(x.art())) {
            return sprache.bau(MarkSatz.WERBUNG_LAUFEND_MARKT, 1L, Einsatz.von("ort",
                    x.x() + " " + x.y() + " " + x.z()).mit("tag", tag(x.bis())));
        }
        return sprache.bau(MarkSatz.WERBUNG_LAUFEND_AUSHANG, 1L, Einsatz.von("id", x.id())
                .mit("text", x.text()).mit("tag", tag(x.bis())));
    }

    /** Die eigenen, stehenden Kistenshops - Nummer 1 zuerst, in der Ordnung der Stelle. */
    List<Eigener> eigeneShops(UUID id) {
        List<Kistenshop> l = new ArrayList<>();
        for (Kistenshop s : shops.vonSpieler(id)) {
            if (!s.demBund() && id.equals(s.besitzer())) {
                l.add(s);
            }
        }
        l.sort(Kistenshop.NACH_STELLE);
        List<Eigener> e = new ArrayList<>();
        for (int i = 0; i < l.size(); i++) {
            e.add(new Eigener(i + 1, l.get(i)));
        }
        return e;
    }

    /** Der eigene Shop mit dieser Nummer - oder {@code null}. */
    Eigener eigener(UUID id, int nr) {
        List<Eigener> e = eigeneShops(id);
        return nr >= 1 && nr <= e.size() ? e.get(nr - 1) : null;
    }

    /** {@code /werbung markt <nr> <tage> [bestaetigen]}. */
    List<Component> markt(Entity wer, int nr, int tage, boolean bestaetigt) {
        if (!(wer instanceof Player spieler)) {
            return sprache.bau(MarkSatz.WERBUNG_KONSOLE, 1L, Einsatz.keine());
        }
        try {
            return markt(spieler.getUniqueId(), nr, tage, bestaetigt);
        } catch (RuntimeException fehler) {
            return stoerung("Markt", fehler);
        }
    }

    List<Component> markt(UUID id, int nr, int tage, boolean bestaetigt) {
        Eigener e = eigener(id, nr);
        if (e == null) {
            angebote.remove(id);
            return sprache.bau(MarkSatz.WERBUNG_KEIN_SHOP, 1L, Einsatz.von("nr", nr));
        }
        // Gehoert er noch dem Spieler? Die Ablage am Schild, nicht die Liste von vorhin.
        Kistenshop jetzt = shops.anDemSchild(e.shop().schildWelt(), e.shop().schildX(),
                e.shop().schildY(), e.shop().schildZ());
        boolean eigen = jetzt != null && id.equals(jetzt.besitzer());
        Angebot gefragt = new Angebot(MARKT, e.stelle(), 0L, tage, null, 0L);
        Angebot gemerkt = bestaetigt ? angebote.remove(id) : null;
        if (gemerkt != null && gleich(gemerkt, gefragt)) {
            Werbebuch.Ergebnis r = buch.werbeMarkt(id, e.stelle(), eigen, tage, gemerkt.preis());
            if (r.bescheid() == Werbebuch.Bescheid.NEUES_ANGEBOT) {
                angebote.put(id, new Angebot(MARKT, e.stelle(), 0L, tage, null, r.preis()));
            }
            return ergebnisZeilen(r, nr, 0L);
        }
        Werbebuch.Ergebnis r = buch.bieteMarkt(id, e.stelle(), eigen, tage);
        if (r.bescheid() != Werbebuch.Bescheid.GUT) {
            angebote.remove(id);
            return ergebnisZeilen(r, nr, 0L);
        }
        angebote.put(id, new Angebot(MARKT, e.stelle(), 0L, tage, null, r.preis()));
        return sprache.bau(MarkSatz.WERBUNG_ANGEBOT_MARKT, 1L, Einsatz.von("nr", nr)
                .mit("tage", tage).mit("preis", sprache.betrag(r.preis()))
                .mit("tag", tag(r.bis())));
    }

    /**
     * {@code aushang <wochen> <text...> [bestaetigen]} - ein Restargument, darum steht das
     * Bestaetigen als letztes Wort im Text (wie bei der Gravur).
     */
    List<Component> aushangBefehl(Entity wer, int wochen, String roh) {
        if (!(wer instanceof Player spieler)) {
            return sprache.bau(MarkSatz.WERBUNG_KONSOLE, 1L, Einsatz.keine());
        }
        try {
            String text = Werbebuch.genormt(roh);
            if (text.endsWith(" " + BESTAETIGEN)) {
                return aushang(spieler.getUniqueId(), wochen, Werbebuch.genormt(
                        text.substring(0, text.length() - BESTAETIGEN.length())), true);
            }
            return aushang(spieler.getUniqueId(), wochen, text, false);
        } catch (RuntimeException fehler) {
            return stoerung("Aushang", fehler);
        }
    }

    /**
     * Wer stumm ist, haengt nichts aus [08.12.2026, F3] - leer heisst "darf sprechen". Im
     * Plugin die Strafwache; ab Werk ist niemand stumm.
     */
    private volatile java.util.function.Function<UUID, List<Component>> stumm =
            id -> List.of();

    /** Die Stummfrage hereingeben - einmal beim Start. */
    void gibStummfrage(java.util.function.Function<UUID, List<Component>> frage) {
        if (frage == null) {
            throw new IllegalArgumentException("Ohne Stummfrage gibt es keine");
        }
        this.stumm = frage;
    }

    List<Component> aushang(UUID id, int wochen, String roh, boolean bestaetigt) {
        // Hier und nicht am Befehl: Befehl, Menue und Bestaetigung laufen alle hier durch,
        // und ein Menue-Klick loest kein Befehlsereignis aus.
        List<Component> stummZeilen = stumm.apply(id);
        if (!stummZeilen.isEmpty()) {
            angebote.remove(id);
            return stummZeilen;
        }
        String text = Werbebuch.genormt(roh);
        Angebot gefragt = new Angebot(AUSHANG, null, 0L, wochen, text, 0L);
        Angebot gemerkt = bestaetigt ? angebote.remove(id) : null;
        if (gemerkt != null && gleich(gemerkt, gefragt)) {
            Werbebuch.Ergebnis r = buch.haengeAus(id, text, wochen, gemerkt.preis());
            if (r.bescheid() == Werbebuch.Bescheid.NEUES_ANGEBOT) {
                angebote.put(id, new Angebot(AUSHANG, null, 0L, wochen, text, r.preis()));
            }
            if (r.bescheid() == Werbebuch.Bescheid.GUT) {
                nachAushang.run();
            }
            return ergebnisZeilen(r, 0, 0L);
        }
        Werbebuch.Ergebnis r = buch.bieteAushang(id, text, wochen);
        if (r.bescheid() != Werbebuch.Bescheid.GUT) {
            angebote.remove(id);
            return ergebnisZeilen(r, 0, 0L);
        }
        angebote.put(id, new Angebot(AUSHANG, null, 0L, wochen, text, r.preis()));
        return sprache.bau(MarkSatz.WERBUNG_ANGEBOT_AUSHANG, 1L, Einsatz.von("wochen", wochen)
                .mit("preis", sprache.betrag(r.preis())).mit("text", text)
                .mit("tag", tag(r.bis())));
    }

    /** {@code verlaengern <id> <wochen> [bestaetigen]} - nur die eigene Aushangzeile. */
    List<Component> verlaengern(Entity wer, long nr, int wochen, boolean bestaetigt) {
        if (!(wer instanceof Player spieler)) {
            return sprache.bau(MarkSatz.WERBUNG_KONSOLE, 1L, Einsatz.keine());
        }
        try {
            return verlaengern(spieler.getUniqueId(), nr, wochen, bestaetigt);
        } catch (RuntimeException fehler) {
            return stoerung("Verlaengern", fehler);
        }
    }

    List<Component> verlaengern(UUID id, long nr, int wochen, boolean bestaetigt) {
        Angebot gefragt = new Angebot(VERLAENGERN, null, nr, wochen, null, 0L);
        Angebot gemerkt = bestaetigt ? angebote.remove(id) : null;
        if (gemerkt != null && gleich(gemerkt, gefragt)) {
            Werbebuch.Ergebnis r = buch.verlaengere(id, nr, wochen, gemerkt.preis());
            if (r.bescheid() == Werbebuch.Bescheid.NEUES_ANGEBOT) {
                angebote.put(id, new Angebot(VERLAENGERN, null, nr, wochen, null, r.preis()));
            }
            if (r.bescheid() == Werbebuch.Bescheid.GUT) {
                nachAushang.run();
            }
            return ergebnisZeilen(r, 0, nr);
        }
        Werbebuch.Ergebnis r = buch.bieteVerlaengern(id, nr, wochen);
        if (r.bescheid() != Werbebuch.Bescheid.GUT) {
            angebote.remove(id);
            return ergebnisZeilen(r, 0, nr);
        }
        angebote.put(id, new Angebot(VERLAENGERN, null, nr, wochen, null, r.preis()));
        return sprache.bau(MarkSatz.WERBUNG_ANGEBOT_VERLAENGERN, 1L, Einsatz.von("id", nr)
                .mit("wochen", wochen).mit("preis", sprache.betrag(r.preis()))
                .mit("tag", tag(r.bis())));
    }

    /** {@code entfernen <id>} - Team, ohne Erstattung. */
    List<Component> entfernen(Entity wer, long nr) {
        UUID team = wer instanceof Player p ? p.getUniqueId() : KONSOLE;
        try {
            boolean weg = buch.entferne(nr, team);
            if (weg) {
                protokoll.info("Werbung: " + Werbebuch.AUSHANG + "-Zeile " + nr
                        + " entfernt von " + team + ".");
                nachAushang.run();
            }
            return sprache.bau(weg ? MarkSatz.WERBUNG_ENTFERNT : MarkSatz.WERBUNG_NICHT_ENTFERNT,
                    1L, Einsatz.von("id", nr));
        } catch (RuntimeException fehler) {
            return stoerung("Entfernen", fehler);
        }
    }

    /** Ob die Bestaetigung genau das gemerkte Angebot ist - Preis zaehlt das Buch selbst. */
    static boolean gleich(Angebot gemerkt, Angebot gefragt) {
        return gemerkt.art().equals(gefragt.art())
                && java.util.Objects.equals(gemerkt.stelle(), gefragt.stelle())
                && gemerkt.id() == gefragt.id() && gemerkt.dauer() == gefragt.dauer()
                && java.util.Objects.equals(gemerkt.text(), gefragt.text());
    }

    // --- Fuer das Menue des Marktvogts ---------------------------------------------------

    /** Fragt die Hervorhebung und merkt sie - leer heisst gemerkt und erlaubt. */
    List<Component> frageMarkt(Player wer, int nr, int tage) {
        return frage(wer.getUniqueId(), markt(wer.getUniqueId(), nr, tage, false));
    }

    /** Fragt die Aushangzeile und merkt sie - leer heisst gemerkt und erlaubt. */
    List<Component> frageAushang(Player wer, int wochen, String text) {
        return frage(wer.getUniqueId(), aushang(wer.getUniqueId(), wochen, text, false));
    }

    /** Fragt das Verlaengern und merkt es - leer heisst gemerkt und erlaubt. */
    List<Component> frageVerlaengern(Player wer, long nr, int wochen) {
        return frage(wer.getUniqueId(), verlaengern(wer.getUniqueId(), nr, wochen, false));
    }

    private List<Component> frage(UUID id, List<Component> zeilen) {
        return angebote.containsKey(id) ? List.of() : zeilen;
    }

    /** Das gemerkte Angebot - fuer die Bestaetigungsseite. */
    Angebot gemerkt(UUID id) {
        return angebote.get(id);
    }

    /** Die Lage fuer die Seiten des Marktvogts. */
    Werbemenue.Lage lage(Player wer, String figur) {
        UUID id = wer.getUniqueId();
        Werbewerte w = buch.werte();
        List<Werbemenue.Shop> eigene = new ArrayList<>();
        for (Eigener e : eigeneShops(id)) {
            eigene.add(new Werbemenue.Shop(e.nr(), e.ort()));
        }
        List<Werbemenue.Laufend> laufend = new ArrayList<>();
        for (Werbung x : buch.eigene(id)) {
            boolean markt = Werbebuch.MARKT.equals(x.art());
            int nr = 0;
            if (markt) {
                for (Eigener e : eigeneShops(id)) {
                    if (x.an(e.shop().schildWelt(), e.shop().schildX(), e.shop().schildY(),
                            e.shop().schildZ())) {
                        nr = e.nr();
                    }
                }
            }
            laufend.add(new Werbemenue.Laufend(markt, x.id(), nr, markt ? x.x() + " " + x.y()
                    + " " + x.z() : x.text(), tag(x.bis())));
        }
        List<Werbemenue.Zeile> team = new ArrayList<>();
        if (wer.hasPermission(RECHT_VERWALTEN)) {
            for (Werbung x : buch.aushang()) {
                team.add(new Werbemenue.Zeile(x.id(), namen.von(x.spieler()), x.text()));
            }
        }
        return new Werbemenue.Lage(figur, w.an(), sprache.betrag(w.marktJeTag()),
                sprache.betrag(w.aushangJeWoche()), w.marktTage(), w.aushangWochen(), eigene,
                laufend, wer.hasPermission(RECHT_VERWALTEN), team,
                sprache.betrag(eckMiete.getAsLong()));
    }

    /** Woher die Eckstand-Miete kommt (laeden.eckstand.miete-je-tag, neuladbar). */
    void eckstandAus(java.util.function.LongSupplier quelle) {
        if (quelle != null) {
            eckMiete = quelle;
        }
    }

    /** Die Texteingabe fuer die Aushangzeile - Laenge und Zeichen wie das Buch. */
    Texteingabe aushangEingabe() {
        return aushangEingabe(buch.werte());
    }

    static Texteingabe aushangEingabe(Werbewerte w) {
        return new Texteingabe(MenueSatz.WB_EINGABE_TITEL, MenueSatz.WB_EINGABE_FELD,
                Einsatz.von("laenge", w.textlaenge()), w.textlaenge(),
                text -> Gravurbuch.pruefeText(text, Integer.MAX_VALUE)
                        == Gravurbuch.Bescheid.GUT, "");
    }

    /** Ein Preis als Text - fuer die Knoepfe. */
    String betrag(long preis) {
        return sprache.betrag(preis);
    }

    // --- Die Naht: Zeilen ohne Player --------------------------------------------------

    String tag(Instant wann) {
        return sprache.muster(MarkSatz.BANKFACH_TAG_MUSTER)
                .format(LocalDate.ofInstant(wann, zone.get()));
    }

    List<Component> ergebnisZeilen(Werbebuch.Ergebnis e, int nr, long id) {
        return switch (e.bescheid()) {
            case GUT -> sprache.bau(MarkSatz.WERBUNG_GEBUCHT, 1L, Einsatz.von("preis",
                    sprache.betrag(e.preis())).mit("tag", tag(e.bis())));
            case AUS -> sprache.bau(MarkSatz.WERBUNG_AUS, 1L, Einsatz.keine());
            case UNGUELTIGE_DAUER -> sprache.bau(MarkSatz.WERBUNG_DAUER, 1L,
                    Einsatz.von("tage", buch.werte().marktTage())
                            .mit("wochen", buch.werte().aushangWochen()));
            case NICHT_DEIN_SHOP -> sprache.bau(MarkSatz.WERBUNG_KEIN_SHOP, 1L,
                    Einsatz.von("nr", nr));
            case TAFEL_VOLL -> sprache.bau(MarkSatz.WERBUNG_TAFEL_VOLL, 1L,
                    Einsatz.von("tag", tag(e.bis())));
            case OHNE_TEXT, ZU_LANG, FALSCHE_ZEICHEN -> sprache.bau(MarkSatz.WERBUNG_TEXT, 1L,
                    Einsatz.von("laenge", buch.werte().textlaenge()));
            case KEINE_WERBUNG -> sprache.bau(MarkSatz.WERBUNG_KEINE, 1L, Einsatz.von("id", id));
            case NEUES_ANGEBOT -> sprache.bau(MarkSatz.WERBUNG_NEUES_ANGEBOT, 1L,
                    Einsatz.von("preis", sprache.betrag(e.preis())));
            case ZU_WENIG_GELD -> sprache.bau(MarkSatz.WERBUNG_ZU_WENIG, 1L,
                    Einsatz.von("preis", sprache.betrag(e.preis())));
            case UNGEWISS -> sprache.bau(MarkSatz.WERBUNG_UNGEWISS, 1L, Einsatz.keine());
            case STEUERSCHULD -> Steuerwache.kaufZeilen(sprache);
            case ZU_VIELE -> sprache.bau(MarkSatz.WERBUNG_ZU_VIELE, 1L,
                    Einsatz.von("anzahl", buch.werte().aushangJeSpieler()));
            default -> sprache.bau(MarkSatz.WERBUNG_VERALTET, 1L, Einsatz.keine());
        };
    }

    private List<Component> stoerung(String was, RuntimeException fehler) {
        protokoll.log(Level.WARNING, "Werbung: " + was + " gescheitert ("
                + fehler.getClass().getSimpleName() + ")", fehler);
        return sprache.bau(MarkSatz.WERBUNG_STOERUNG, 1L, Einsatz.keine());
    }

    /** Die Sendestelle der Befehle. */
    private static int antworte(CommandContext<CommandSourceStack> z,
                                Supplier<List<Component>> was) {
        was.get().forEach(z.getSource().getSender()::sendMessage);
        return Command.SINGLE_SUCCESS;
    }
}
