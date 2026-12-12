package de.freimarken.paper;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.tree.LiteralCommandNode;
import de.freimarken.kern.Ehebuch;
import de.freimarken.kern.Eheablage;
import de.freimarken.kern.Ehewerte;
import de.freimarken.kern.Heimatablage;
import de.freimarken.kern.Heimatwerte;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

/**
 * {@code /heirat} [11.12.2026, B39, Plan Anhang B] - Antrag, Annahme, Trauung, Scheidung und
 * der gemeinsame Heimatpunkt. Die Regeln stehen alle im {@link Ehebuch}; hier wird nur
 * gefragt, wer online ist, und der Satz gewaehlt. Die Trauung ist ein Ortsmenue beim Pfarrer
 * ({@link Trauungmenue}, {@code menue: trauung}); dessen Knopf tippt
 * {@code /heirat trauung bestaetigen <preis>}. Seit dem 12.12.2026 [41f, Nutzer] bestaetigt
 * nur, wer in Reichweite des Pfarrers steht ({@code heirat.pfarrer-bloecke}); die Frage
 * stellt das Plugin ({@link #gibTrauort}). Ohne Pfarrer-Figur oder bei Reichweite 0 gilt
 * ueberall. Nach einer Trauung hoeren alle anderen Anwesenden eine Ansage
 * ({@code heirat.ansage}, ab Werk an).
 *
 * <p>Beim Beitritt [optional, {@code heirat.partner-beitritt}]: Der Partner hoert, dass der
 * andere da ist; wer beitritt, hoert einen offenen Scheidungsantrag des Partners - der Antrag
 * steht in der Ablage, nicht als Zeile an einen Abwesenden.
 */
final class HeiratBefehle implements Listener {

    /** Wer heiraten darf. Vorgabe: jeder. */
    static final String RECHT = "freimarken.heirat";

    /** Die Reise zum gemeinsamen Heimatpunkt - ueber die Heimatreise (Preis, Riegel). */
    @FunctionalInterface
    interface Heimreise {
        void fahre(Player spieler, Heimatablage.Punkt punkt, String aufschrift);
    }

    private final Ehebuch buch;
    private final Sprache sprache;
    private final Supplier<Instant> uhr;
    private final Supplier<ZoneId> zone;
    private final Function<UUID, String> namen;
    private final Function<String, Player> perName;
    private final Function<UUID, Player> online;
    private final Logger protokoll;
    private volatile Heimreise heimreise;
    /** Ob er beim Pfarrer steht [41f]; {@code null} = ueberall (Proben ohne Welt). */
    private volatile Predicate<UUID> trauort;
    /** Wer die Ansage einer Trauung hoert [41f]; {@code null} = niemand. */
    private volatile Supplier<Collection<? extends Player>> alle;

    /**
     * @param namen   der heutige Name zu einer Kennung (auch abwesend)
     * @param perName ein ANWESENDER Spieler zu einem genau getippten Namen, sonst null
     * @param online  ein anwesender Spieler zu einer Kennung, sonst null
     */
    HeiratBefehle(Ehebuch buch, Sprache sprache, Supplier<Instant> uhr, Supplier<ZoneId> zone,
                  Function<UUID, String> namen, Function<String, Player> perName,
                  Function<UUID, Player> online, Logger protokoll) {
        if (buch == null || sprache == null || uhr == null || zone == null || namen == null
                || perName == null || online == null || protokoll == null) {
            throw new IllegalArgumentException("/heirat braucht alle Teile");
        }
        this.buch = buch;
        this.sprache = sprache;
        this.uhr = uhr;
        this.zone = zone;
        this.namen = namen;
        this.perName = perName;
        this.online = online;
        this.protokoll = protokoll;
    }

    /** Die Heimreise anschliessen [Block 2] - einmal beim Start. */
    void gibHeimreise(Heimreise reise) {
        this.heimreise = reise;
    }

    /**
     * Die Ortsfrage der Trauung anschliessen [41f] - einmal beim Start. Die Frage selbst ist
     * {@link Meisterbuchpult#inReichweite} ueber die Figuren mit {@code menue: trauung}.
     */
    void gibTrauort(Predicate<UUID> frage) {
        this.trauort = frage;
    }

    /** Die Anwesenden fuer die Ansage einer Trauung anschliessen [41f] - einmal beim Start. */
    void gibAlle(Supplier<Collection<? extends Player>> anwesende) {
        this.alle = anwesende;
    }

    /** Ob er in Reichweite des Pfarrers steht - ohne Ortsfrage ueberall. */
    boolean beimPfarrer(UUID wer) {
        Predicate<UUID> t = trauort;
        return t == null || t.test(wer);
    }

    Ehebuch buch() {
        return buch;
    }

    LiteralCommandNode<CommandSourceStack> heirat() {
        return Commands.literal("heirat")
                .requires(quelle -> quelle.getSender().hasPermission(RECHT))
                .executes(z -> antworte(z.getSource(), this::stand))
                .then(Commands.literal("antrag")
                        .then(Commands.argument("spieler", StringArgumentType.word())
                                .executes(z -> antworte(z.getSource(), wer -> antrag(wer,
                                        StringArgumentType.getString(z, "spieler"))))))
                .then(Commands.literal("annehmen")
                        .executes(z -> antworte(z.getSource(), this::annehmen)))
                .then(Commands.literal("ablehnen")
                        .executes(z -> antworte(z.getSource(), this::ablehnen)))
                .then(Commands.literal("trauung")
                        .executes(z -> antworte(z.getSource(), this::trauungsangebot))
                        .then(Commands.literal("bestaetigen")
                                .then(Commands.argument("preis", LongArgumentType.longArg(0L))
                                        .executes(z -> antworte(z.getSource(), wer -> traue(
                                                wer, LongArgumentType.getLong(z,
                                                        "preis")))))))
                .then(Commands.literal("scheidung")
                        .executes(z -> antworte(z.getSource(), this::reicheEin))
                        .then(Commands.literal("bestaetigen")
                                .then(Commands.argument("preis", LongArgumentType.longArg(0L))
                                        .executes(z -> antworte(z.getSource(), wer ->
                                                vollziehe(wer, LongArgumentType.getLong(z,
                                                        "preis"))))))
                        .then(Commands.literal("zuruecknehmen")
                                .executes(z -> antworte(z.getSource(), this::nimmZurueck))))
                .then(Commands.literal("zuhause")
                        .executes(z -> antworte(z.getSource(), this::reiseHeim))
                        .then(Commands.literal("setzen")
                                .executes(z -> antworte(z.getSource(), this::setzeHeim))))
                .build();
    }

    /** Fuehrt eine Tat fuer einen Spieler aus; jede Stoerung wird EIN Satz und eine Zeile. */
    private int antworte(CommandSourceStack quelle,
                         Function<Player, List<Component>> tat) {
        if (!(quelle.getExecutor() instanceof Player spieler)) {
            sprache.bau(HeiratSatz.NUR_SPIELER, 1L, Einsatz.keine())
                    .forEach(quelle.getSender()::sendMessage);
            return Command.SINGLE_SUCCESS;
        }
        sicher(spieler, tat).forEach(spieler::sendMessage);
        return Command.SINGLE_SUCCESS;
    }

    /** Die Tat, oder bei einem Wurf der Stoerungssatz - der Typ steht im Protokoll. */
    List<Component> sicher(Player spieler, Function<Player, List<Component>> tat) {
        try {
            return tat.apply(spieler);
        } catch (RuntimeException fehler) {
            protokoll.warning("Heirat: " + spieler.getName() + " - "
                    + fehler.getClass().getSimpleName() + ": " + fehler.getMessage());
            return sprache.bau(HeiratSatz.GESTOERT, 1L, Einsatz.keine());
        }
    }

    private String name(UUID wer) {
        return namen.apply(wer);
    }

    private String zeit(Instant wann) {
        return sprache.muster(HeiratSatz.ZEIT_MUSTER).withZone(zone.get()).format(wann);
    }

    /** Sendet dem anderen, falls er da ist. */
    private void anDen(UUID wer, HeiratSatz satz, Einsatz einsatz) {
        Player p = online.apply(wer);
        if (p != null) {
            sprache.bau(satz, 1L, einsatz).forEach(p::sendMessage);
        }
    }

    /** {@code /heirat} - der Stand. */
    List<Component> stand(Player spieler) {
        return stand(spieler.getUniqueId());
    }

    /** Der Stand fuer diese Kennung - auch fuer die Probe. */
    List<Component> stand(UUID wer) {
        Instant jetzt = uhr.get();
        Optional<Eheablage.Ehe> ehe = buch.ehe(wer);
        if (ehe.isPresent()) {
            Eheablage.Ehe e = ehe.get();
            List<Component> zeilen = new ArrayList<>(sprache.bau(HeiratSatz.STATUS_VERHEIRATET,
                    1L, Einsatz.von("name", name(e.partner())).mit("seit", zeit(e.seit()))));
            zeilen.addAll(scheidungsstand(e));
            return zeilen;
        }
        Optional<Ehebuch.Verlobung> v = buch.verlobung(wer, jetzt);
        if (v.isPresent()) {
            return sprache.bau(HeiratSatz.STATUS_VERLOBT, 1L,
                    Einsatz.von("name", name(v.get().anderer(wer))));
        }
        List<Component> zeilen = new ArrayList<>();
        buch.antragAn(wer, jetzt).ifPresent(a -> zeilen.addAll(sprache.bau(
                HeiratSatz.STATUS_ANTRAG_AN, 1L, Einsatz.von("name", name(a.von())))));
        buch.antragVon(wer, jetzt).ifPresent(a -> zeilen.addAll(sprache.bau(
                HeiratSatz.STATUS_ANTRAG_VON, 1L, Einsatz.von("name", name(a.an())))));
        if (zeilen.isEmpty()) {
            zeilen.addAll(sprache.bau(buch.werte().an() ? HeiratSatz.STATUS_LEDIG
                    : HeiratSatz.AUS, 1L, Einsatz.keine()));
        }
        return zeilen;
    }

    /** Der offene Scheidungsantrag - leer ohne. */
    private List<Component> scheidungsstand(Eheablage.Ehe e) {
        if (e.scheidungAb() == null) {
            return List.of();
        }
        if (e.scheidungVon().equals(e.spieler())) {
            return sprache.bau(HeiratSatz.STATUS_SCHEIDUNG, 1L,
                    Einsatz.von("ab", zeit(e.scheidungAb())).mit("preis",
                            sprache.betrag(buch.werte().scheidungGebuehr())));
        }
        return sprache.bau(HeiratSatz.STATUS_SCHEIDUNG_PARTNER, 1L,
                Einsatz.von("name", name(e.partner())).mit("ab", zeit(e.scheidungAb())));
    }

    /** {@code /heirat antrag <spieler>} - nur an einen, der gerade online ist. */
    List<Component> antrag(Player spieler, String getippt) {
        Player an = perName.apply(getippt);
        if (an == null) {
            return sprache.bau(HeiratSatz.ANTRAG_NICHT_DA, 1L, Einsatz.von("name", getippt));
        }
        Ehebuch.Antwort a = buch.antrag(spieler.getUniqueId(), an.getUniqueId(), uhr.get());
        Einsatz name = Einsatz.von("name", name(an.getUniqueId()));
        Ehewerte w = buch.werte();
        int minuten = w.antragMinuten();
        return switch (a.bescheid()) {
            case GESTELLT -> {
                Player gefragt = online.apply(an.getUniqueId());
                if (gefragt != null) {
                    // Der Gefragte waere der Annehmende - er hoert seinen Anteil gleich mit.
                    sprache.bau(HeiratSatz.ANTRAG_ERHALTEN, minuten, Einsatz.von("name",
                            name(spieler.getUniqueId())).mit("minuten", minuten)
                            .mit("preis", sprache.betrag(w.trauungGebuehr()))
                            .mit("anteil", sprache.betrag(w.anteile()[1])))
                            .forEach(gefragt::sendMessage);
                }
                yield sprache.bau(HeiratSatz.ANTRAG_GESTELLT, minuten,
                        name.mit("minuten", minuten));
            }
            case AUS -> sprache.bau(HeiratSatz.AUS, 1L, Einsatz.keine());
            case SELBST -> sprache.bau(HeiratSatz.ANTRAG_SELBST, 1L, Einsatz.keine());
            case SCHON_VERHEIRATET -> sprache.bau(HeiratSatz.ANTRAG_SCHON_VERHEIRATET, 1L,
                    Einsatz.keine());
            case PARTNER_VERHEIRATET -> sprache.bau(HeiratSatz.ANTRAG_PARTNER_VERHEIRATET, 1L,
                    name);
            case SCHON_VERLOBT -> sprache.bau(HeiratSatz.ANTRAG_SCHON_VERLOBT, 1L,
                    Einsatz.keine());
            case PARTNER_VERLOBT -> sprache.bau(HeiratSatz.ANTRAG_PARTNER_VERLOBT, 1L, name);
            case PARTNER_HAT_ANTRAG -> sprache.bau(HeiratSatz.ANTRAG_BELEGT, 1L, name);
            case GEGENANTRAG -> sprache.bau(HeiratSatz.ANTRAG_GEGEN, 1L, name);
        };
    }

    /** {@code /heirat annehmen}. */
    List<Component> annehmen(Player spieler) {
        Ehebuch.Annahme a = buch.annehmen(spieler.getUniqueId(), uhr.get());
        Ehewerte w = buch.werte();
        int minuten = w.verlobungMinuten();
        return switch (a.bescheid()) {
            case VERLOBT -> {
                Ehebuch.Verlobung v = a.verlobung().orElseThrow();
                UUID anderer = v.antragsteller();
                Player p = online.apply(anderer);
                if (p != null) {
                    sprache.bau(HeiratSatz.VERLOBT, minuten, verlobtEinsatz(w,
                            name(spieler.getUniqueId()), minuten, anteil(w, v, anderer)))
                            .forEach(p::sendMessage);
                }
                yield sprache.bau(HeiratSatz.VERLOBT, minuten, verlobtEinsatz(w,
                        name(anderer), minuten, anteil(w, v, spieler.getUniqueId())));
            }
            case KEIN_ANTRAG -> sprache.bau(HeiratSatz.KEIN_ANTRAG, 1L, Einsatz.keine());
            case SCHON_VERHEIRATET -> sprache.bau(HeiratSatz.SCHON_VERHEIRATET, 1L,
                    Einsatz.keine());
            case AUS -> sprache.bau(HeiratSatz.AUS, 1L, Einsatz.keine());
        };
    }

    /** {@code /heirat ablehnen}. */
    List<Component> ablehnen(Player spieler) {
        Optional<Ehebuch.Antrag> a = buch.ablehnen(spieler.getUniqueId(), uhr.get());
        if (a.isEmpty()) {
            return sprache.bau(HeiratSatz.KEIN_ANTRAG, 1L, Einsatz.keine());
        }
        anDen(a.get().von(), HeiratSatz.ABGELEHNT_PARTNER,
                Einsatz.von("name", name(spieler.getUniqueId())));
        return sprache.bau(HeiratSatz.ABGELEHNT, 1L, Einsatz.von("name", name(a.get().von())));
    }

    private Einsatz verlobtEinsatz(Ehewerte w, String name, int minuten, long anteil) {
        return Einsatz.von("name", name).mit("minuten", minuten)
                .mit("preis", sprache.betrag(w.trauungGebuehr()))
                .mit("anteil", sprache.betrag(anteil));
    }

    /** Was dieser Verlobte an der Trauung zahlt - aus der EINEN Teilung in Ehewerte. */
    static long anteil(Ehewerte w, Ehebuch.Verlobung v, UUID wer) {
        long[] anteile = w.anteile();
        return v.antragsteller().equals(wer) ? anteile[0] : anteile[1];
    }

    /** {@code /heirat trauung} - das Angebot (der Knopf beim Pfarrer bestaetigt). */
    List<Component> trauungsangebot(Player spieler) {
        UUID wer = spieler.getUniqueId();
        if (buch.ehe(wer).isPresent()) {
            return sprache.bau(HeiratSatz.SCHON_VERHEIRATET, 1L, Einsatz.keine());
        }
        Optional<Ehebuch.Verlobung> v = buch.verlobung(wer, uhr.get());
        if (v.isEmpty()) {
            return sprache.bau(HeiratSatz.NICHT_VERLOBT, 1L, Einsatz.keine());
        }
        Ehewerte w = buch.werte();
        if (!w.an()) {
            return sprache.bau(HeiratSatz.AUS, 1L, Einsatz.keine());
        }
        return sprache.bau(HeiratSatz.TRAUUNG_ANGEBOT, 1L,
                Einsatz.von("name", name(v.get().anderer(wer)))
                        .mit("preis", sprache.betrag(w.trauungGebuehr()))
                        .mit("anteil", sprache.betrag(anteil(w, v.get(), wer))));
    }

    /**
     * Ob der Partner zur Trauung da ist - online und, bei {@code bloecke} ueber 0, in derselben
     * Welt hoechstens so weit entfernt.
     */
    static boolean partnerDa(Location hier, Location dort, int bloecke) {
        if (dort == null) {
            return false;
        }
        if (bloecke == 0) {
            return true;
        }
        return hier != null && hier.getWorld() != null && hier.getWorld().equals(dort.getWorld())
                && hier.distanceSquared(dort) <= (double) bloecke * bloecke;
    }

    /** {@code /heirat trauung bestaetigen <preis>}. */
    List<Component> traue(Player spieler, long erwartet) {
        UUID wer = spieler.getUniqueId();
        Instant jetzt = uhr.get();
        Optional<Ehebuch.Verlobung> v = buch.verlobung(wer, jetzt);
        // Nur beim Pfarrer [41f] - erst mit Verlobung gefragt, sonst verdeckte der Riegel
        // die Antwort "nicht verlobt".
        if (v.isPresent() && !beimPfarrer(wer)) {
            return sprache.bau(HeiratSatz.TRAUUNG_NUR_BEIM_PFARRER, 1L, Einsatz.keine());
        }
        Player partner = v.map(x -> online.apply(x.anderer(wer))).orElse(null);
        int bloecke = buch.werte().anwesendBloecke();
        boolean da = partner != null && partnerDa(spieler.getLocation(), partner.getLocation(),
                bloecke);
        Ehebuch.Trauung t = buch.traue(wer, da, erwartet, jetzt);
        return switch (t.bescheid()) {
            case GETRAUT -> {
                anDen(t.partner(), HeiratSatz.GETRAUT, Einsatz.von("name", name(wer)));
                protokoll.info("Heirat: " + wer + " und " + t.partner() + " getraut, Gebuehr "
                        + t.betrag() + ".");
                sageAn(wer, t.partner());
                yield sprache.bau(HeiratSatz.GETRAUT, 1L, Einsatz.von("name",
                        name(t.partner())));
            }
            case AUS -> sprache.bau(HeiratSatz.AUS, 1L, Einsatz.keine());
            case NICHT_VERLOBT -> sprache.bau(HeiratSatz.NICHT_VERLOBT, 1L, Einsatz.keine());
            case PARTNER_FEHLT -> bloecke == 0
                    ? sprache.bau(HeiratSatz.PARTNER_OFFLINE, 1L,
                            Einsatz.von("name", name(t.partner())))
                    : sprache.bau(HeiratSatz.PARTNER_FEHLT, bloecke,
                            Einsatz.von("name", name(t.partner())).mit("bloecke", bloecke));
            case WARTET -> {
                // Der Partner ist da (sonst PARTNER_FEHLT) - er hoert Preis und SEINEN Anteil.
                anDen(t.partner(), HeiratSatz.TRAUUNG_ZUSAGE_PARTNER, Einsatz.von("name",
                        name(wer)).mit("preis", sprache.betrag(buch.werte().trauungGebuehr()))
                        .mit("anteil", sprache.betrag(t.betrag())));
                yield sprache.bau(HeiratSatz.TRAUUNG_WARTET, 1L, Einsatz.von("name",
                        name(t.partner())).mit("anteil", sprache.betrag(t.betrag())));
            }
            case STEUERSCHULD -> sprache.bau(HeiratSatz.STEUERSCHULD, 1L,
                    Einsatz.von("name", name(t.betroffen())));
            case ZU_WENIG_GELD -> sprache.bau(HeiratSatz.ZU_WENIG_GELD, 1L,
                    Einsatz.von("name", name(t.betroffen())).mit("betrag",
                            sprache.betrag(t.betrag())));
            case PREIS_GEAENDERT -> sprache.bau(HeiratSatz.PREIS_GEAENDERT, 1L,
                    Einsatz.von("anteil", sprache.betrag(t.betrag())));
            case SCHON_VERHEIRATET -> sprache.bau(HeiratSatz.SCHON_VERHEIRATET, 1L,
                    Einsatz.keine());
            case UNGEWISS -> sprache.bau(HeiratSatz.UNGEWISS, 1L, Einsatz.keine());
        };
    }

    /**
     * Die Ansage an alle anderen Anwesenden nach einer Trauung [41f, {@code heirat.ansage}].
     * Die Ehe ist schon geschlossen und gebucht: Ein Wurf beim Senden wird nur eine Zeile im
     * Protokoll und nie die Antwort an den Spieler.
     */
    void sageAn(UUID a, UUID b) {
        Supplier<Collection<? extends Player>> wer = alle;
        if (wer == null || !buch.werte().ansage()) {
            return;
        }
        try {
            List<Player> an = new ArrayList<>();
            for (Player p : wer.get()) {
                if (!p.getUniqueId().equals(a) && !p.getUniqueId().equals(b)) {
                    an.add(p);
                }
            }
            Festansage.sende(an, sprache.bau(HeiratSatz.TRAUUNG_ANSAGE, 1L,
                    Einsatz.von("name", name(a)).mit("partner", name(b))), "Trauungsansage",
                    "Sie wird nicht nachgeholt.", protokoll::warning);
        } catch (RuntimeException fehler) {
            protokoll.warning("Heirat: Trauungsansage nicht gesendet ("
                    + fehler.getClass().getSimpleName() + ": " + fehler.getMessage() + ").");
        }
    }

    /** {@code /heirat scheidung} - einreichen, oder den offenen Antrag zeigen. */
    List<Component> reicheEin(Player spieler) {
        UUID wer = spieler.getUniqueId();
        Ehebuch.Scheidung s = buch.reicheEin(wer, uhr.get());
        return switch (s.bescheid()) {
            case EINGEREICHT -> {
                anDen(s.partner(), HeiratSatz.SCHEIDUNG_EINGEREICHT_PARTNER,
                        Einsatz.von("name", name(wer)).mit("ab", zeit(s.ab())));
                yield sprache.bau(HeiratSatz.SCHEIDUNG_EINGEREICHT, 1L,
                        Einsatz.von("ab", zeit(s.ab())).mit("preis",
                                sprache.betrag(s.preis())));
            }
            case SCHON_EINGEREICHT -> scheidungsstand(buch.ehe(wer).orElseThrow());
            default -> sprache.bau(HeiratSatz.NICHT_VERHEIRATET, 1L, Einsatz.keine());
        };
    }

    /** {@code /heirat scheidung zuruecknehmen}. */
    List<Component> nimmZurueck(Player spieler) {
        UUID wer = spieler.getUniqueId();
        Ehebuch.Scheidung s = buch.nimmZurueck(wer);
        return switch (s.bescheid()) {
            case ZURUECKGENOMMEN -> {
                anDen(s.partner(), HeiratSatz.SCHEIDUNG_ZURUECK_PARTNER,
                        Einsatz.von("name", name(wer)));
                yield sprache.bau(HeiratSatz.SCHEIDUNG_ZURUECK, 1L, Einsatz.keine());
            }
            case KEIN_ANTRAG -> sprache.bau(HeiratSatz.SCHEIDUNG_KEIN_ANTRAG, 1L,
                    Einsatz.keine());
            case NICHT_DEIN_ANTRAG -> sprache.bau(HeiratSatz.SCHEIDUNG_NICHT_DEIN, 1L,
                    Einsatz.von("name", name(s.partner())));
            default -> sprache.bau(HeiratSatz.NICHT_VERHEIRATET, 1L, Einsatz.keine());
        };
    }

    /** {@code /heirat scheidung bestaetigen <preis>}. */
    List<Component> vollziehe(Player spieler, long erwartet) {
        UUID wer = spieler.getUniqueId();
        Ehebuch.Scheidung s = buch.vollziehe(wer, erwartet, uhr.get());
        return switch (s.bescheid()) {
            case GESCHIEDEN -> {
                // Der Vermerk liegt in der Ablage; ist der Partner da, bekommt er ihn jetzt.
                Player p = online.apply(s.partner());
                if (p != null) {
                    liefereVermerk(p);
                }
                protokoll.info("Heirat: " + wer + " und " + s.partner() + " geschieden,"
                        + " Gebuehr " + s.preis() + ".");
                yield sprache.bau(HeiratSatz.GESCHIEDEN, 1L, Einsatz.von("name",
                        name(s.partner())).mit("preis", sprache.betrag(s.preis())));
            }
            case KEIN_ANTRAG -> sprache.bau(HeiratSatz.SCHEIDUNG_KEIN_ANTRAG, 1L,
                    Einsatz.keine());
            case ZU_FRUEH -> sprache.bau(HeiratSatz.SCHEIDUNG_ZU_FRUEH, 1L,
                    Einsatz.von("ab", zeit(s.ab())));
            case ZU_WENIG_GELD -> sprache.bau(HeiratSatz.SCHEIDUNG_ZU_WENIG, 1L,
                    Einsatz.von("preis", sprache.betrag(s.preis())));
            case STEUERSCHULD -> sprache.bau(HeiratSatz.SCHEIDUNG_STEUERSCHULD, 1L,
                    Einsatz.keine());
            case PREIS_GEAENDERT -> sprache.bau(HeiratSatz.SCHEIDUNG_PREIS, 1L,
                    Einsatz.von("preis", sprache.betrag(s.preis())));
            case UNGEWISS -> sprache.bau(HeiratSatz.SCHEIDUNG_UNGEWISS, 1L, Einsatz.keine());
            default -> sprache.bau(HeiratSatz.NICHT_VERHEIRATET, 1L, Einsatz.keine());
        };
    }

    /** {@code /heirat zuhause setzen} [Block 2] - jeder der beiden, hier wo er steht. */
    List<Component> setzeHeim(Player spieler) {
        UUID wer = spieler.getUniqueId();
        Location ort = spieler.getLocation();
        Ehebuch.Heimbescheid b = buch.setzeHeim(wer, ort.getWorld().key().asString(),
                ort.getX(), ort.getY(), ort.getZ(), ort.getYaw(), ort.getPitch(), uhr.get());
        return heimAntwort(wer, b);
    }

    /** Der Satz zum Setzen - der Partner hoert es auch. */
    List<Component> heimAntwort(UUID wer, Ehebuch.Heimbescheid b) {
        if (b == Ehebuch.Heimbescheid.NICHT_VERHEIRATET) {
            return sprache.bau(HeiratSatz.NICHT_VERHEIRATET, 1L, Einsatz.keine());
        }
        HeiratSatz satz = b == Ehebuch.Heimbescheid.GESETZT ? HeiratSatz.HEIM_GESETZT
                : HeiratSatz.HEIM_ERSETZT;
        buch.ehe(wer).ifPresent(e -> anDen(e.partner(), satz, Einsatz.von("name", name(wer))));
        return sprache.bau(satz, 1L, Einsatz.von("name", name(wer)));
    }

    /**
     * {@code /heirat zuhause} [Block 2] - ueber die Heimatreise: kostet wie ein Heimatpunkt
     * ({@code reisekosten.heim}) und fragt dieselben Riegel (Freistadt, Wolke).
     */
    List<Component> reiseHeim(Player spieler) {
        UUID wer = spieler.getUniqueId();
        if (buch.ehe(wer).isEmpty()) {
            return sprache.bau(HeiratSatz.NICHT_VERHEIRATET, 1L, Einsatz.keine());
        }
        Optional<Eheablage.Heim> heim = buch.heim(wer);
        Heimreise reise = heimreise;
        if (heim.isEmpty() || reise == null) {
            return sprache.bau(HeiratSatz.HEIM_KEINS, 1L, Einsatz.keine());
        }
        // Name und Aufschrift aus der Sprachdatei: Der Name fuellt {name} in den Saetzen
        // der Heimatreise (fremde Wolke, Welt fehlt).
        String aufschrift = sprache.wort(HeiratSatz.HEIM_AUFSCHRIFT, Einsatz.keine());
        reise.fahre(spieler, punkt(heim.get(), aufschrift), aufschrift);
        return List.of();
    }

    /** Der gemeinsame Punkt als Heimatpunkt seines Setzers - fuer die Riegel der Reise. */
    static Heimatablage.Punkt punkt(Eheablage.Heim h, String name) {
        return new Heimatablage.Punkt(h.setzer(), Heimatwerte.Art.HEIM, name, h.welt(),
                h.x(), h.y(), h.z(), h.yaw(), h.pitch(), h.gesetzt());
    }

    /**
     * Lesen, senden, vermerken: den wartenden Scheidungsvermerk ausliefern und ERST DANACH
     * wegnehmen - bricht das Wegnehmen ab, kommt er beim naechsten Beitritt wieder.
     */
    void liefereVermerk(Player spieler) {
        UUID wer = spieler.getUniqueId();
        try {
            Optional<Eheablage.Vermerk> v = buch.vermerk(wer);
            if (v.isEmpty()) {
                return;
            }
            sprache.bau(HeiratSatz.GESCHIEDEN_PARTNER, 1L, Einsatz.von("name",
                    name(v.get().von()))).forEach(spieler::sendMessage);
            buch.quittiere(wer);
        } catch (RuntimeException fehler) {
            protokoll.warning("Heirat, Scheidungsvermerk: " + spieler.getName() + " - "
                    + fehler.getClass().getSimpleName() + ": " + fehler.getMessage());
        }
    }

    /** Beim Beitritt: der Partner hoert es, der Beitretende hoert einen offenen Antrag. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void beimBeitritt(PlayerJoinEvent ereignis) {
        Player spieler = ereignis.getPlayer();
        beitritt(spieler).forEach(spieler::sendMessage);
    }

    /** Was der Beitretende sieht - und der Partner bekommt seine Zeile. */
    List<Component> beitritt(Player spieler) {
        UUID wer = spieler.getUniqueId();
        // Zuerst eine Scheidung, die er verpasst hat - auch wenn er inzwischen neu heiratete.
        liefereVermerk(spieler);
        try {
            Optional<Eheablage.Ehe> ehe = buch.ehe(wer);
            if (ehe.isEmpty()) {
                return List.of();
            }
            if (buch.werte().partnerBeitritt()) {
                anDen(ehe.get().partner(), HeiratSatz.PARTNER_DA, Einsatz.von("name",
                        name(wer)));
            }
            Eheablage.Ehe e = ehe.get();
            return e.scheidungVon() != null && !e.scheidungVon().equals(wer)
                    ? scheidungsstand(e) : List.of();
        } catch (RuntimeException fehler) {
            protokoll.warning("Heirat beim Beitritt: " + spieler.getName() + " - "
                    + fehler.getClass().getSimpleName() + ": " + fehler.getMessage());
            return List.of();
        }
    }
}
