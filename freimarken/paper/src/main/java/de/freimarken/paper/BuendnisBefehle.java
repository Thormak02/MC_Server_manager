package de.freimarken.paper;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.tree.LiteralCommandNode;
import de.freimarken.kern.Befehlszeile;
import de.freimarken.kern.Buendnisablage;
import de.freimarken.kern.Buendnisbuch;
import de.freimarken.kern.Freistadtbuch;
import de.freimarken.kern.Parzelle;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.event.player.AsyncChatEvent;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * {@code /buendnis} [11.12.2026, A39] - Buendnisse zwischen Freistaedten, und der
 * Buendnis-Chat.
 *
 * <p>Gehandelt wird fuer die Stadt, in der der Spieler STEHT - wie bei {@code /freistadt}.
 * Die Regeln stehen im {@link Buendnisbuch}; hier nur Stadt finden, rufen, antworten.
 *
 * <p><b>Der Chat geht ueber EINE Stelle</b>, {@link #sprich}: Befehl und Umschalter. Dort
 * fragt er die Stummschaltung (dieselbe Regel wie der normale Chat, Strafwache) und die
 * Gutscheinwache ({@link Befehlszeile#enthaeltCode}). Der Umschalter hoert auf NORMAL mit
 * {@code ignoreCancelled}: Eine Zeile, die Strafwache oder Gutscheinwache schon abgesagt
 * haben, sieht er gar nicht. Gelesen wird nur im Hauptfaden - die Chatzeile wird abgesagt
 * und einen Tick spaeter verteilt.
 */
final class BuendnisBefehle implements Listener {

    static final String RECHT = "freimarken.buendnis";
    static final String ARGUMENT_NAME = "name";
    static final String ARGUMENT_STADT = "stadt";
    static final String ARGUMENT_TEXT = "text";
    static final String ARGUMENT_BETRAG = "betrag";

    private final Supplier<Buendnisbuch> buch;
    private final Supplier<Freistadtbuch> freistaedte;
    private final Supplier<String> welt;
    private final Sprache sprache;
    private final Function<UUID, List<Component>> stummAbsage;
    private final Consumer<Runnable> naechsterTick;
    private final Supplier<Collection<? extends Player>> online;
    private final Logger protokoll;
    private final Consumer<UUID> gesprochen;
    private final Set<UUID> umgeschaltet = ConcurrentHashMap.newKeySet();

    /**
     * Der Buendnis-Teleporter [C40]: DERSELBE Weg wie {@code /warp freistadt NAME}
     * (WarpBefehle.reiseInStadt) - dieselbe Auflage der Zielstadt (Nutzerentscheid 11.12.2026:
     * sie gilt auch fuer Buendnisbuerger), dieselben Reisekosten. Ohne ihn sagt die Reise
     * GESTOERT.
     */
    private BiConsumer<Player, String> reise;

    /** Das Literal der Rueckfrage - wie bei /freistadt umbenennen. */
    static final String BESTAETIGEN = "bestaetigen";

    /**
     * @param stummAbsage die Zeilen der Strafwache an einen stummgeschalteten Spieler, leer
     *                    wenn er sprechen darf - dieselbe Frage wie im normalen Chat
     * @param naechsterTick fuehrt im Hauptfaden aus
     * @param gesprochen meldet der Messstelle SPRECHEN - nur fuer den Umschalter-Weg; der
     *                   Befehlsweg zaehlt schon ueber die Messwache (beimBefehl)
     */
    BuendnisBefehle(Supplier<Buendnisbuch> buch, Supplier<Freistadtbuch> freistaedte,
                    Supplier<String> welt, Sprache sprache,
                    Function<UUID, List<Component>> stummAbsage,
                    Consumer<Runnable> naechsterTick,
                    Supplier<Collection<? extends Player>> online, Logger protokoll,
                    Consumer<UUID> gesprochen) {
        this.buch = buch;
        this.freistaedte = freistaedte;
        this.welt = welt;
        this.sprache = sprache;
        this.stummAbsage = stummAbsage;
        this.naechsterTick = naechsterTick;
        this.online = online;
        this.protokoll = protokoll;
        this.gesprochen = gesprochen == null ? wer -> { } : gesprochen;
    }

    /** Den Weg des Teleporters - einmal beim Start (siehe das Feld). */
    void gibReise(BiConsumer<Player, String> weg) {
        this.reise = weg;
    }

    LiteralCommandNode<CommandSourceStack> buendnis() {
        return Commands.literal("buendnis")
                .requires(q -> q.getExecutor() instanceof Player
                        && q.getSender().hasPermission(RECHT))
                .executes(z -> mitSpieler(z, this::zeige))
                .then(Commands.literal("liste").executes(z -> mitSpieler(z, this::liste)))
                // RUECKFRAGE [A39, Pruefer]: Gruenden, Umbenennen, Aufloesen und Austreten
                // nennen erst Gebuehr oder Folgen; erst "bestaetigen" ruft das Buch. Jedes
                // Literal hat sein eigenes executes (Literal verdeckt sein Argument).
                .then(Commands.literal("gruenden")
                        .executes(z -> mitSpieler(z, this::zeige))
                        .then(Commands.argument(ARGUMENT_NAME, StringArgumentType.word())
                                .executes(z -> mitSpieler(z, s -> sende(s,
                                        frageGruenden(text(z, ARGUMENT_NAME)))))
                                .then(Commands.literal(BESTAETIGEN)
                                        .executes(z -> mitSpieler(z, s -> antworte(s,
                                                tat(s, (b, stadt) -> b.gruende(stadt,
                                                        s.getUniqueId(),
                                                        text(z, ARGUMENT_NAME)))))))))
                .then(Commands.literal("umbenennen")
                        .executes(z -> mitSpieler(z, this::zeige))
                        .then(Commands.argument(ARGUMENT_NAME, StringArgumentType.word())
                                .executes(z -> mitSpieler(z, s -> sende(s,
                                        frageUmbenennen(text(z, ARGUMENT_NAME)))))
                                .then(Commands.literal(BESTAETIGEN)
                                        .executes(z -> mitSpieler(z, s -> antworte(s,
                                                tat(s, (b, stadt) -> b.benenne(stadt,
                                                        s.getUniqueId(),
                                                        text(z, ARGUMENT_NAME)))))))))
                .then(Commands.literal("einladen")
                        .executes(z -> mitSpieler(z, this::zeige))
                        .then(Commands.argument(ARGUMENT_STADT, StringArgumentType.word())
                                .suggests(staedteVorschlag())
                                .executes(z -> mitSpieler(z, s -> ladeEin(s,
                                        text(z, ARGUMENT_STADT))))))
                .then(Commands.literal("annehmen")
                        .executes(z -> mitSpieler(z, s -> antworte(s, tat(s,
                                (b, stadt) -> b.nimmAn(stadt, s.getUniqueId(), null)))))
                        .then(Commands.argument(ARGUMENT_NAME, StringArgumentType.word())
                                .suggests(einladungsVorschlag())
                                .executes(z -> mitSpieler(z, s -> antworte(s, tat(s,
                                        (b, stadt) -> b.nimmAn(stadt, s.getUniqueId(),
                                                text(z, ARGUMENT_NAME))))))))
                .then(Commands.literal("ablehnen")
                        .executes(z -> mitSpieler(z, s -> antworte(s, tat(s,
                                (b, stadt) -> b.lehneAb(stadt, s.getUniqueId(), null)))))
                        .then(Commands.argument(ARGUMENT_NAME, StringArgumentType.word())
                                .suggests(einladungsVorschlag())
                                .executes(z -> mitSpieler(z, s -> antworte(s, tat(s,
                                        (b, stadt) -> b.lehneAb(stadt, s.getUniqueId(),
                                                text(z, ARGUMENT_NAME))))))))
                .then(Commands.literal("austreten")
                        .executes(z -> mitSpieler(z, s -> sende(s, sprache.bau(
                                BuendnisSatz.FRAGE_AUSTRETEN, 1L, Einsatz.keine()))))
                        .then(Commands.literal(BESTAETIGEN)
                                .executes(z -> mitSpieler(z, s -> antworte(s, tat(s,
                                        (b, stadt) -> b.tritAus(stadt, s.getUniqueId())))))))
                .then(Commands.literal("aufloesen")
                        .executes(z -> mitSpieler(z, s -> sende(s, sprache.bau(
                                BuendnisSatz.FRAGE_AUFLOESEN, 1L, Einsatz.keine()))))
                        .then(Commands.literal(BESTAETIGEN)
                                .executes(z -> mitSpieler(z, s -> antworte(s, tat(s,
                                        (b, stadt) -> b.loeseAuf(stadt, s.getUniqueId())))))))
                .then(Commands.literal("fuehrung")
                        .executes(z -> mitSpieler(z, this::zeige))
                        .then(Commands.argument(ARGUMENT_STADT, StringArgumentType.word())
                                .suggests(staedteVorschlag())
                                .executes(z -> mitSpieler(z, s -> uebergib(s,
                                        text(z, ARGUMENT_STADT))))))
                // DIE BUENDNISKASSE [C40]: einzahlen aus der Stadtkasse (Besitzer), spenden
                // privat, auszahlen nur die Fuehrung in eine Mitgliedsstadtkasse.
                .then(Commands.literal("kasse").executes(z -> mitSpieler(z, this::zeige)))
                .then(Commands.literal("einzahlen")
                        .executes(z -> mitSpieler(z, this::zeige))
                        .then(Commands.argument(ARGUMENT_BETRAG, LongArgumentType.longArg(1L))
                                .executes(z -> mitSpieler(z, s -> antworte(s, tat(s,
                                        (b, stadt) -> b.zahleEin(stadt, s.getUniqueId(),
                                                betrag(z), true)))))))
                .then(Commands.literal("spenden")
                        .executes(z -> mitSpieler(z, this::zeige))
                        .then(Commands.argument(ARGUMENT_BETRAG, LongArgumentType.longArg(1L))
                                .executes(z -> mitSpieler(z, s -> antworte(s, tat(s,
                                        (b, stadt) -> b.zahleEin(stadt, s.getUniqueId(),
                                                betrag(z), false)))))))
                .then(Commands.literal("auszahlen")
                        .executes(z -> mitSpieler(z, this::zeige))
                        .then(Commands.argument(ARGUMENT_STADT, StringArgumentType.word())
                                .suggests(staedteVorschlag())
                                .executes(z -> mitSpieler(z, this::zeige))
                                .then(Commands.argument(ARGUMENT_BETRAG,
                                                LongArgumentType.longArg(1L))
                                        .executes(z -> mitSpieler(z, s -> zahleAus(s,
                                                text(z, ARGUMENT_STADT), betrag(z)))))))
                // DER BUENDNIS-TELEPORTER [C40].
                .then(Commands.literal("reise")
                        .executes(z -> mitSpieler(z, this::zeige))
                        .then(Commands.argument(ARGUMENT_STADT, StringArgumentType.word())
                                .suggests(staedteVorschlag())
                                .executes(z -> mitSpieler(z, s -> reise(s,
                                        text(z, ARGUMENT_STADT))))))
                .then(Commands.literal("chat")
                        .executes(z -> mitSpieler(z, this::schalte))
                        .then(Commands.argument(ARGUMENT_TEXT, StringArgumentType.greedyString())
                                .executes(z -> mitSpieler(z, s -> sprich(s,
                                        text(z, ARGUMENT_TEXT))))))
                .build();
    }

    // --- Der Chat ----------------------------------------------------------------------

    /** Der Umschalter: Chatzeilen gehen ins Buendnis statt an alle. */
    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void beimChat(AsyncChatEvent ereignis) {
        Player spieler = ereignis.getPlayer();
        if (!umgeschaltet.contains(spieler.getUniqueId())) {
            return;
        }
        ereignis.setCancelled(true);
        String text = PlainTextComponentSerializer.plainText().serialize(ereignis.message());
        naechsterTick.accept(() -> {
            // Die Messwache (MONITOR, ignoreCancelled) sieht die abgesagte Zeile nicht -
            // hier zaehlt sie als SPRECHEN [A39, Pruefer].
            gesprochen.accept(spieler.getUniqueId());
            sprich(spieler, text);
        });
    }

    /**
     * Beim Verlassen vergessen [A39, Pruefer]: Wer morgen wiederkommt, schreibt nicht
     * ungewollt ins Buendnis.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void beimVerlassen(PlayerQuitEvent ereignis) {
        vergiss(ereignis.getPlayer().getUniqueId());
    }

    /**
     * Beim Beitritt [C40]: offene Einladungen an eine Stadt dieses Besitzers - eine Einladung
     * an einen Abwesenden steht dauerhaft in der Ablage [J42] und im Abbild des Buchs;
     * die Zeile beim Einladen erreicht ihn nicht.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void beimBeitritt(PlayerJoinEvent ereignis) {
        Player spieler = ereignis.getPlayer();
        sende(spieler, einladungenBeimBeitritt(spieler.getUniqueId()));
    }

    /**
     * Die Zeilen beim Beitritt - eine je offener Einladung an eine Stadt, die ihm JETZT
     * gehoert [J42 Nacharbeit]: der Besitzer kommt aus der Stadt, nicht aus der Einladung.
     * Nur ohne lesbare Staedte gilt der Besitzer beim Einladen.
     */
    List<Component> einladungenBeimBeitritt(UUID wer) {
        Buendnisbuch b = buch.get();
        List<Component> zeilen = new ArrayList<>();
        if (b == null || !b.werte().an() || !b.hatEinladungen()) {
            return zeilen;
        }
        Optional<List<UUID>> eigene = eigeneStaedte(wer);
        // Besitzerwechsel seit dem Einladen [B43]: die Einladung gilt fuer den JETZIGEN
        // Besitzer - auch in der Vervollstaendigung von annehmen und ablehnen.
        eigene.ifPresent(staedte -> b.besitzerNachziehen(staedte, wer));
        List<String> namen = eigene.isPresent() ? b.einladungsnamenAn(eigene.get())
                : b.einladungsnamen(wer);
        for (String name : namen) {
            zeilen.addAll(sprache.bau(BuendnisSatz.EINLADUNG_WARTET, 1L,
                    Einsatz.von("buendnis", name)));
        }
        return zeilen;
    }

    /** Die Kassen der Staedte, die diesem Spieler jetzt gehoeren - leer, wenn nicht lesbar. */
    private Optional<List<UUID>> eigeneStaedte(UUID wer) {
        Freistadtbuch f = freistaedte.get();
        String w = welt.get();
        if (f == null || w == null || w.isEmpty()) {
            return Optional.empty();
        }
        try {
            return Optional.of(f.staedte(w).stream().filter(s -> s.gehoert(wer))
                    .map(Parzelle::kasse).toList());
        } catch (RuntimeException fehler) {
            protokoll.warning("Buendnis: Staedte beim Beitritt nicht lesbar - "
                    + fehler.getClass().getSimpleName() + ": " + fehler.getMessage());
            return Optional.empty();
        }
    }

    /** Schaltet den Buendnis-Chat fuer diesen Spieler an oder aus. */
    void schalte(Player spieler) {
        UUID wer = spieler.getUniqueId();
        if (umgeschaltet.remove(wer)) {
            sende(spieler, sprache.bau(BuendnisSatz.CHAT_AUS, 1L, Einsatz.keine()));
            return;
        }
        Optional<Buendnisbuch.Buendnis> eigenes;
        try {
            eigenes = buendnisVon(wer);
        } catch (RuntimeException fehler) {
            gestoert(spieler, fehler);
            return;
        }
        if (eigenes.isEmpty()) {
            sende(spieler, sprache.bau(BuendnisSatz.CHAT_KEIN_BUENDNIS, 1L, Einsatz.keine()));
            return;
        }
        umgeschaltet.add(wer);
        sende(spieler, sprache.bau(BuendnisSatz.CHAT_AN, 1L,
                Einsatz.von("buendnis", eigenes.get().name())));
    }

    /** Ob dieser Spieler gerade ins Buendnis schreibt. */
    boolean umgeschaltet(UUID wer) {
        return umgeschaltet.contains(wer);
    }

    /** Beim Verlassen vergessen. */
    void vergiss(UUID wer) {
        umgeschaltet.remove(wer);
    }

    /**
     * DIE EINE STELLE DES BUENDNIS-CHATS - im Hauptfaden. Stumm heisst: nichts geht hinaus,
     * er liest die Zeilen der Strafwache. Ein Gutscheincode geht nie hinaus.
     */
    void sprich(Player spieler, String text) {
        UUID wer = spieler.getUniqueId();
        List<Component> absage = stummAbsage.apply(wer);
        if (absage != null && !absage.isEmpty()) {
            sende(spieler, absage);
            return;
        }
        if (Befehlszeile.enthaeltCode(text)) {
            sende(spieler, sprache.bau(GutscheinSatz.IM_CHAT, 1L, Einsatz.keine()));
            return;
        }
        Optional<Buendnisbuch.Buendnis> eigenes;
        List<Player> empfaenger;
        try {
            eigenes = buendnisVon(wer);
            empfaenger = eigenes.isEmpty() ? List.of() : empfaenger(eigenes.get());
        } catch (RuntimeException fehler) {
            // STOERUNG IST NICHT "KEIN BUENDNIS" [A39, Pruefer]: Der Umschalter bleibt an -
            // sonst ginge die naechste vertrauliche Zeile an den ganzen Server.
            gestoert(spieler, fehler);
            return;
        }
        if (eigenes.isEmpty()) {
            umgeschaltet.remove(wer);
            sende(spieler, sprache.bau(BuendnisSatz.CHAT_KEIN_BUENDNIS, 1L, Einsatz.keine()));
            return;
        }
        // Ins Protokoll wie jede Chatzeile - sonst kann das Team eine Meldung nicht
        // nachpruefen [A39, Pruefer].
        protokoll.info("[Buendnis " + eigenes.get().name() + "] " + spieler.getName() + ": "
                + text);
        List<Component> zeile = sprache.bau(BuendnisSatz.CHAT_ZEILE, 1L,
                Einsatz.von("buendnis", eigenes.get().name()).mit("name", spieler.getName())
                        .mit("nachricht", text));
        for (Player e : empfaenger) {
            sende(e, zeile);
        }
    }

    private void gestoert(Player spieler, RuntimeException fehler) {
        protokoll.warning("Buendnis-Chat: Buendnis nicht lesbar - "
                + fehler.getClass().getSimpleName() + ": " + fehler.getMessage());
        sende(spieler, sprache.bau(BuendnisSatz.GESTOERT, 1L, Einsatz.keine()));
    }

    /** Wer die Zeile liest: jeder Buerger einer Mitgliedsstadt, der online ist. */
    List<Player> empfaenger(Buendnisbuch.Buendnis buendnis) {
        List<Parzelle> staedte = mitgliedsstaedte(buendnis);
        List<Player> liste = new ArrayList<>();
        for (Player p : online.get()) {
            for (Parzelle stadt : staedte) {
                if (buerger(stadt, p.getUniqueId())) {
                    liste.add(p);
                    break;
                }
            }
        }
        return liste;
    }

    /**
     * Das Buendnis eines Spielers: die Stadt, in der er Buerger ist - zuerst die eigene, dann
     * nach Stadtname. Leer heisst wirklich "kein Buendnis"; eine Stoerung WIRFT - der Aufrufer
     * unterscheidet beides [A39, Pruefer].
     */
    Optional<Buendnisbuch.Buendnis> buendnisVon(UUID wer) {
        Buendnisbuch b = buch.get();
        Freistadtbuch f = freistaedte.get();
        String w = welt.get();
        if (b == null || f == null || w == null || w.isEmpty() || !b.werte().an()) {
            return Optional.empty();
        }
        List<Parzelle> staedte = new ArrayList<>(f.staedte(w));
        staedte.sort((x, y) -> Boolean.compare(!x.gehoert(wer), !y.gehoert(wer)));
        for (Parzelle stadt : staedte) {
            if (buerger(stadt, wer)) {
                Optional<Buendnisbuch.Buendnis> eines = b.vonStadt(stadt.kasse());
                if (eines.isPresent()) {
                    return eines;
                }
            }
        }
        return Optional.empty();
    }

    private boolean buerger(Parzelle stadt, UUID wer) {
        return stadt.gehoert(wer) || stadt.mitbauer().contains(wer)
                || freistaedte.get().istStadtbuerger(stadt.welt(), stadt, wer);
    }

    private List<Parzelle> mitgliedsstaedte(Buendnisbuch.Buendnis buendnis) {
        Set<UUID> kassen = new LinkedHashSet<>();
        for (Buendnisablage.Mitglied m : buendnis.mitglieder()) {
            kassen.add(m.stadt());
        }
        return freistaedte.get().staedte(welt.get()).stream()
                .filter(s -> kassen.contains(s.kasse())).toList();
    }

    // --- Die Taten ---------------------------------------------------------------------

    private interface Tat {
        Buendnisbuch.Entscheid fuer(Buendnisbuch buch, Parzelle stadt);
    }

    private Buendnisbuch.Entscheid tat(Player spieler, Tat tat) {
        Buendnisbuch b = buch.get();
        if (b == null || freistaedte.get() == null || welt.get() == null
                || welt.get().isEmpty()) {
            return keine(Buendnisbuch.Bescheid.KEINE_STADT);
        }
        Optional<Parzelle> stadt;
        try {
            stadt = hier(spieler);
        } catch (RuntimeException fehler) {
            return keine(Buendnisbuch.Bescheid.GESTOERT);
        }
        return tat.fuer(b, stadt.orElse(null));
    }

    private Optional<Parzelle> hier(Player spieler) {
        return freistaedte.get().stadtAn(welt.get(), spieler.getLocation().getBlockX(),
                spieler.getLocation().getBlockZ());
    }

    private Optional<Parzelle> stadtNamens(String name) {
        Freistadtbuch f = freistaedte.get();
        if (f == null || name == null || welt.get() == null) {
            return Optional.empty();
        }
        return f.staedte(welt.get()).stream().filter(s -> s.name().equalsIgnoreCase(name))
                .findFirst();
    }

    private void ladeEin(Player spieler, String zielname) {
        Optional<Parzelle> ziel;
        try {
            ziel = stadtNamens(zielname);
        } catch (RuntimeException fehler) {
            antworte(spieler, keine(Buendnisbuch.Bescheid.GESTOERT));
            return;
        }
        Buendnisbuch.Entscheid e = tat(spieler, (b, stadt) -> b.ladeEin(stadt,
                spieler.getUniqueId(), ziel.orElse(null)));
        if (e.bescheid() == Buendnisbuch.Bescheid.EINGELADEN) {
            sende(spieler, sprache.bau(BuendnisSatz.EINGELADEN, 1L,
                    Einsatz.von("stadt", ziel.get().name())
                            .mit("buendnis", e.buendnis().get().name())
                            .mit("tage", buch.get().werte().einladungTage())));
            for (Player p : online.get()) {
                if (ziel.get().gehoert(p.getUniqueId())) {
                    sende(p, sprache.bau(BuendnisSatz.EINLADUNG, 1L,
                            Einsatz.von("stadt", ziel.get().name())
                                    .mit("buendnis", e.buendnis().get().name())));
                }
            }
            return;
        }
        antworte(spieler, e);
    }

    private void uebergib(Player spieler, String zielname) {
        Optional<Parzelle> ziel;
        try {
            ziel = stadtNamens(zielname);
        } catch (RuntimeException fehler) {
            antworte(spieler, keine(Buendnisbuch.Bescheid.GESTOERT));
            return;
        }
        Buendnisbuch.Entscheid e = tat(spieler, (b, stadt) -> b.uebergib(stadt,
                spieler.getUniqueId(), ziel.orElse(null)));
        if (e.bescheid() == Buendnisbuch.Bescheid.FUEHRUNG_UEBERGEBEN) {
            sende(spieler, sprache.bau(BuendnisSatz.FUEHRUNG, 1L,
                    Einsatz.von("stadt", ziel.get().name())
                            .mit("buendnis", e.buendnis().get().name())));
            return;
        }
        antworte(spieler, e);
    }

    /** Auszahlen: die Zielstadt beim Namen, dann das Buch [C40]. */
    private void zahleAus(Player spieler, String zielname, long betrag) {
        Optional<Parzelle> ziel;
        try {
            ziel = stadtNamens(zielname);
        } catch (RuntimeException fehler) {
            antworte(spieler, keine(Buendnisbuch.Bescheid.GESTOERT));
            return;
        }
        Buendnisbuch.Entscheid e = tat(spieler, (b, stadt) -> b.zahleAus(stadt,
                spieler.getUniqueId(), ziel.orElse(null), betrag));
        if (e.bescheid() == Buendnisbuch.Bescheid.AUSGEZAHLT) {
            sende(spieler, sprache.bau(BuendnisSatz.AUSGEZAHLT, 1L,
                    Einsatz.von("stadt", ziel.get().name())
                            .mit("buendnis", e.buendnis().map(Buendnisbuch.Buendnis::name)
                                    .orElse(""))
                            .mit("betrag", sprache.betrag(e.kosten()))));
            return;
        }
        antworte(spieler, e);
    }

    /**
     * Der Buendnis-Teleporter [C40]: nur Buerger einer Mitgliedsstadt, nur in eine Stadt
     * DESSELBEN Buendnisses; die Reise selbst ist {@code /warp freistadt} - mit der Auflage
     * der Zielstadt (sie gilt auch fuer Buendnisbuerger, Nutzerentscheid 11.12.2026).
     */
    void reise(Player spieler, String zielname) {
        Optional<Buendnisbuch.Buendnis> eigenes;
        Optional<Parzelle> ziel;
        try {
            eigenes = buendnisVon(spieler.getUniqueId());
            ziel = stadtNamens(zielname);
        } catch (RuntimeException fehler) {
            gestoert(spieler, fehler);
            return;
        }
        if (eigenes.isEmpty()) {
            sende(spieler, sprache.bau(BuendnisSatz.CHAT_KEIN_BUENDNIS, 1L, Einsatz.keine()));
            return;
        }
        if (ziel.isEmpty() || !eigenes.get().hat(ziel.get().kasse())) {
            sende(spieler, sprache.bau(BuendnisSatz.REISE_FREMD, 1L,
                    Einsatz.von("stadt", zielname).mit("buendnis", eigenes.get().name())));
            return;
        }
        BiConsumer<Player, String> weg = reise;
        if (weg == null) {
            antworte(spieler, keine(Buendnisbuch.Bescheid.GESTOERT));
            return;
        }
        weg.accept(spieler, ziel.get().name());
    }

    /** Was {@code /buendnis} ohne Weiteres zeigt: das Buendnis der Stadt hier. */
    void zeige(Player spieler) {
        Buendnisbuch b = buch.get();
        if (b == null || freistaedte.get() == null || welt.get() == null) {
            antworte(spieler, keine(Buendnisbuch.Bescheid.KEINE_STADT));
            return;
        }
        if (!b.werte().an()) {
            antworte(spieler, keine(Buendnisbuch.Bescheid.AUS));
            return;
        }
        try {
            Optional<Parzelle> stadt = hier(spieler);
            if (stadt.isEmpty()) {
                antworte(spieler, keine(Buendnisbuch.Bescheid.KEINE_STADT));
                return;
            }
            sende(spieler, infoZeilen(sprache, b, stadt.get(),
                    freistaedte.get().staedte(welt.get())));
        } catch (RuntimeException fehler) {
            antworte(spieler, keine(Buendnisbuch.Bescheid.GESTOERT));
        }
    }

    /** Die Auskunft ueber das Buendnis einer Stadt - auch fuer den Ratsherrn. */
    static List<Component> infoZeilen(Sprache sprache, Buendnisbuch b, Parzelle stadt,
                                      List<Parzelle> staedte) {
        List<Component> zeilen = new ArrayList<>();
        Optional<Buendnisbuch.Buendnis> eigenes = b.vonStadt(stadt.kasse());
        if (eigenes.isEmpty()) {
            zeilen.addAll(sprache.bau(BuendnisSatz.INFO_KEINS, 1L,
                    Einsatz.von("kosten", sprache.betrag(b.werte().gruendung()))));
            for (Buendnisbuch.Buendnis offen : b.einladungenAn(stadt.kasse())) {
                zeilen.addAll(sprache.bau(BuendnisSatz.INFO_OFFEN, 1L,
                        Einsatz.von("buendnis", offen.name())));
            }
            return zeilen;
        }
        Buendnisbuch.Buendnis bund = eigenes.get();
        zeilen.addAll(sprache.bau(BuendnisSatz.INFO_KOPF, 1L,
                Einsatz.von("buendnis", bund.name()).mit("anzahl", bund.mitglieder().size())
                        .mit("hoechstens", b.werte().hoechstens())));
        // Die Buendniskasse [C40] - lesen darf, wer hier steht (wie die Stadtkasse).
        zeilen.addAll(sprache.bau(BuendnisSatz.KASSE_STAND, 1L,
                Einsatz.von("stand", sprache.betrag(b.kassenstand(bund.kennung())))));
        for (Buendnisablage.Mitglied m : bund.mitglieder()) {
            String name = staedte.stream().filter(s -> m.stadt().equals(s.kasse()))
                    .map(Parzelle::name).findFirst().orElse("?");
            zeilen.addAll(sprache.bau(m.fuehrt() ? BuendnisSatz.INFO_FUEHRT
                    : BuendnisSatz.INFO_STADT, 1L, Einsatz.von("stadt", name)));
        }
        return zeilen;
    }

    private void liste(Player spieler) {
        Buendnisbuch b = buch.get();
        if (b == null) {
            antworte(spieler, keine(Buendnisbuch.Bescheid.KEINE_STADT));
            return;
        }
        try {
            List<Buendnisbuch.Buendnis> alle = b.alle();
            if (alle.isEmpty()) {
                sende(spieler, sprache.bau(BuendnisSatz.LISTE_LEER, 1L, Einsatz.keine()));
                return;
            }
            for (Buendnisbuch.Buendnis eines : alle) {
                sende(spieler, sprache.bau(BuendnisSatz.LISTE_ZEILE, 1L,
                        Einsatz.von("buendnis", eines.name())
                                .mit("anzahl", eines.mitglieder().size())));
            }
        } catch (RuntimeException fehler) {
            antworte(spieler, keine(Buendnisbuch.Bescheid.GESTOERT));
        }
    }

    /** Die Antwort auf jeden Bescheid - die EINE Stelle, die sie waehlt. */
    void antworte(Player spieler, Buendnisbuch.Entscheid e) {
        sende(spieler, antwortZeilen(sprache, e, buch.get() == null
                ? de.freimarken.kern.Buendniswerte.VORGABE : buch.get().werte()));
        if (e.fehler().isPresent()) {
            Throwable f = e.fehler().get();
            protokoll.warning("Buendnis: " + e.bescheid() + " bei " + spieler.getName()
                    + " - " + f.getClass().getSimpleName() + ": " + f.getMessage());
        }
    }

    static List<Component> antwortZeilen(Sprache sprache, Buendnisbuch.Entscheid e,
                                         de.freimarken.kern.Buendniswerte w) {
        String name = e.buendnis().map(Buendnisbuch.Buendnis::name).orElse("");
        Einsatz mitName = Einsatz.von("buendnis", name);
        return switch (e.bescheid()) {
            case GEGRUENDET -> sprache.bau(BuendnisSatz.GEGRUENDET, 1L,
                    mitName.mit("kosten", sprache.betrag(e.kosten())));
            case UMBENANNT -> sprache.bau(BuendnisSatz.UMBENANNT, 1L,
                    mitName.mit("kosten", sprache.betrag(e.kosten())));
            case EINGELADEN, FUEHRUNG_UEBERGEBEN -> sprache.bau(BuendnisSatz.INFO_KOPF, 1L,
                    mitName.mit("anzahl", e.buendnis().map(b -> b.mitglieder().size())
                            .orElse(0)).mit("hoechstens", w.hoechstens()));
            case BEIGETRETEN -> sprache.bau(BuendnisSatz.BEIGETRETEN, 1L,
                    mitName);
            case ABGELEHNT -> sprache.bau(BuendnisSatz.ABGELEHNT, 1L, mitName);
            case AUSGETRETEN -> sprache.bau(BuendnisSatz.AUSGETRETEN, 1L,
                    mitName);
            case AUFGELOEST -> sprache.bau(BuendnisSatz.AUFGELOEST, 1L, mitName);
            case EINGEZAHLT -> sprache.bau(BuendnisSatz.EINGEZAHLT, 1L,
                    mitName.mit("betrag", sprache.betrag(e.kosten())));
            // Der Befehl nennt die Zielstadt selbst (zahleAus); hier ohne sie.
            case AUSGEZAHLT -> sprache.bau(BuendnisSatz.AUSGEZAHLT, 1L,
                    mitName.mit("stadt", "").mit("betrag", sprache.betrag(e.kosten())));
            case KASSE_REICHT_NICHT -> sprache.bau(BuendnisSatz.KASSE_REICHT_NICHT, 1L,
                    Einsatz.von("betrag", sprache.betrag(e.kosten())));
            case BETRAG_UNGUELTIG -> sprache.bau(BuendnisSatz.BETRAG_UNGUELTIG, 1L,
                    Einsatz.keine());
            case AUS -> sprache.bau(BuendnisSatz.AUS, 1L, Einsatz.keine());
            case KEINE_STADT -> sprache.bau(BuendnisSatz.KEINE_STADT, 1L, Einsatz.keine());
            case NICHT_BESITZER -> sprache.bau(BuendnisSatz.NICHT_BESITZER, 1L,
                    Einsatz.keine());
            case SCHON_IM_BUENDNIS -> sprache.bau(BuendnisSatz.SCHON_IM_BUENDNIS, 1L,
                    Einsatz.keine());
            case KEIN_BUENDNIS -> sprache.bau(BuendnisSatz.KEIN_BUENDNIS, 1L, Einsatz.keine());
            case NICHT_FUEHRUNG -> sprache.bau(BuendnisSatz.NICHT_FUEHRUNG, 1L,
                    Einsatz.keine());
            case NAME_UNGUELTIG -> sprache.bau(BuendnisSatz.NAME_UNGUELTIG, 1L,
                    Einsatz.von("min", w.nameMin()).mit("max", w.nameMax()));
            case NAME_VERGEBEN -> sprache.bau(BuendnisSatz.NAME_VERGEBEN, 1L,
                    Einsatz.keine());
            // Der Betrag DIESER Tat - das Buch traegt ihn im Entscheid [A39, Pruefer].
            case ZU_WENIG_GELD -> sprache.bau(BuendnisSatz.ZU_WENIG_GELD, 1L,
                    Einsatz.von("kosten", sprache.betrag(e.kosten())));
            case STEUERSPERRE -> sprache.bau(BuendnisSatz.STEUERSPERRE, 1L, Einsatz.keine());
            case VOLL -> sprache.bau(BuendnisSatz.VOLL, 1L,
                    Einsatz.von("hoechstens", w.hoechstens()));
            case KEINE_EINLADUNG -> sprache.bau(BuendnisSatz.KEINE_EINLADUNG, 1L,
                    Einsatz.keine());
            case NICHT_MITGLIED -> sprache.bau(BuendnisSatz.NICHT_MITGLIED, 1L,
                    Einsatz.keine());
            case SELBST -> sprache.bau(BuendnisSatz.SELBST, 1L, Einsatz.keine());
            case GESTOERT -> sprache.bau(BuendnisSatz.GESTOERT, 1L, Einsatz.keine());
            case UNGEWISS -> sprache.bau(BuendnisSatz.UNGEWISS, 1L, Einsatz.keine());
        };
    }

    private static Buendnisbuch.Entscheid keine(Buendnisbuch.Bescheid bescheid) {
        return new Buendnisbuch.Entscheid(bescheid, Optional.empty(), 0L, Optional.empty());
    }

    // --- Vervollstaendigung ------------------------------------------------------------

    private SuggestionProvider<CommandSourceStack> staedteVorschlag() {
        return (z, bauer) -> {
            try {
                // NUR das Stadtverzeichnis im Speicher: Vorschlaege laufen ausserhalb des
                // Hauptfadens, und die Ablage gehoert ihm.
                Freistadtbuch f = freistaedte.get();
                if (f != null) {
                    for (String name : f.verzeichnis().vorschlaege(bauer.getRemaining())) {
                        bauer.suggest(name);
                    }
                }
            } catch (RuntimeException fehler) {
                // Ohne Vorschlag geht es auch.
            }
            return bauer.buildFuture();
        };
    }

    /**
     * Die Namen der Buendnisse, die eine Stadt des Spielers eingeladen haben - nur aus dem
     * Speicher des Buchs, nie aus der Ablage (Vorschlaege laufen im Nebenfaden).
     */
    private SuggestionProvider<CommandSourceStack> einladungsVorschlag() {
        return (z, bauer) -> {
            try {
                Buendnisbuch b = buch.get();
                if (b != null && z.getSource().getExecutor() instanceof Player spieler) {
                    String anfang = bauer.getRemaining().toLowerCase(java.util.Locale.ROOT);
                    for (String name : b.einladungsnamen(spieler.getUniqueId())) {
                        if (name.toLowerCase(java.util.Locale.ROOT).startsWith(anfang)) {
                            bauer.suggest(name);
                        }
                    }
                }
            } catch (RuntimeException fehler) {
                // Ohne Vorschlag geht es auch.
            }
            return bauer.buildFuture();
        };
    }

    // --- Rueckfragen -------------------------------------------------------------------

    /** Was das Gruenden kostet - vor dem bestaetigen. */
    List<Component> frageGruenden(String name) {
        return frage(sprache, BuendnisSatz.FRAGE_GRUENDEN, name, werte().gruendung());
    }

    /** Was das Umbenennen kostet - vor dem bestaetigen. */
    List<Component> frageUmbenennen(String name) {
        return frage(sprache, BuendnisSatz.FRAGE_UMBENENNEN, name, werte().umbenennen());
    }

    private static List<Component> frage(Sprache sprache, BuendnisSatz satz, String name,
                                         long kosten) {
        return sprache.bau(satz, 1L, Einsatz.von("buendnis", name)
                .mit("kosten", sprache.betrag(kosten)));
    }

    /**
     * Ob ein Name sich als EIN Wort tippen laesst [C40] - das Eingabefenster beim Ratsherrn
     * fuehrt zu {@code /buendnis gruenden NAME bestaetigen}, und das Argument ist ein
     * Brigadier-Wort. Ob der Name taugt, prueft danach das Buch (Klartext, Laenge).
     */
    static boolean nameTippbar(String text) {
        return text != null && text.trim().matches("[0-9A-Za-z_.+-]+");
    }

    /**
     * Die Rueckfrage nach dem Eingabefenster beim Ratsherrn [C40]: gruenden, wenn die Stadt in
     * keinem Buendnis ist, sonst umbenennen - mit DERSELBEN Rueckfrage wie der Befehl. Wirft
     * die Ablage, GESTOERT.
     */
    static List<Component> rueckfrageName(Sprache sprache, Buendnisbuch buch, Parzelle stadt,
                                          String name) {
        try {
            if (buch.vonStadt(stadt.kasse()).isEmpty()) {
                return frage(sprache, BuendnisSatz.FRAGE_GRUENDEN, name,
                        buch.werte().gruendung());
            }
            return frage(sprache, BuendnisSatz.FRAGE_UMBENENNEN, name,
                    buch.werte().umbenennen());
        } catch (RuntimeException fehler) {
            return sprache.bau(BuendnisSatz.GESTOERT, 1L, Einsatz.keine());
        }
    }

    private de.freimarken.kern.Buendniswerte werte() {
        Buendnisbuch b = buch.get();
        return b == null ? de.freimarken.kern.Buendniswerte.VORGABE : b.werte();
    }

    // --- Hilfen ------------------------------------------------------------------------

    private static String text(CommandContext<CommandSourceStack> z, String name) {
        return StringArgumentType.getString(z, name);
    }

    private static long betrag(CommandContext<CommandSourceStack> z) {
        return LongArgumentType.getLong(z, ARGUMENT_BETRAG);
    }

    private static int mitSpieler(CommandContext<CommandSourceStack> z,
                                  Consumer<Player> tat) {
        if (z.getSource().getExecutor() instanceof Player spieler) {
            tat.accept(spieler);
        }
        return Command.SINGLE_SUCCESS;
    }

    private static void sende(Player wer, List<Component> zeilen) {
        for (Component zeile : zeilen) {
            wer.sendMessage(zeile);
        }
    }
}
