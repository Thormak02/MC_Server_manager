package de.freimarken.paper;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.LiteralCommandNode;
import de.freimarken.kern.Abholgut;
import de.freimarken.kern.Auktion;
import de.freimarken.kern.Auktionshaus;
import de.freimarken.kern.Auktionskopf;
import de.freimarken.kern.Auktionswerte;
import de.freimarken.kern.Steuersperre;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * {@code /auktion} - die einfache Auktion [12.12.2026, H44b]: Stand, {@code liste [seite]},
 * {@code einstellen <stunden> [startgebot [sofortkauf]]}, {@code bieten <nr> [betrag]} und
 * {@code zurueckziehen <nr>}. Der Hauptweg ist das Menue beim Auktionator
 * ({@link Auktionmenue}); seine Knoepfe tippen genau diese Befehle - EIN Weg je Tat
 * (alle-wege-zur-selben-tat), und alle Riegel (Leihgabe, Steuerschuld, Verbotsliste) stehen
 * HIER.
 *
 * <p><b>Einstellen und der Stapel:</b> Erst wird geprueft, ohne zu nehmen; dann wird die
 * Gestalt gemerkt (Lehre vorlage-vor-dem-nehmen), die Hand geleert und
 * {@link Auktionshaus#stelleEin} gerufen. Zurueck in die Hand geht der Stapel NUR bei
 * {@link Auktionshaus.Einstellung#gibZurueck()} - nie bei EINGESTELLT, ABGELEGT (Ware im
 * Abholfach) oder UNGEWISS (Ware beim Haus, Protokollzeile mit dem Inhalt).
 *
 * <p>Die Steuerschuld ({@link Steuersperre#bundkaufGesperrt}) sperrt Einstellen und Bieten (auch den Sofortkauf), nicht das
 * Zurueckziehen und nicht das Abholen [Nachtlauf-Entscheid H44b].
 */
final class AuktionBefehle {

    /** Wer /auktion nutzen darf - jeder (plugin.yml, default true). */
    static final String RECHT = "freimarken.auktion.nutzen";
    /** Zeilen je Seite der Chatliste. */
    static final int JE_SEITE = 8;
    /** So viele laufende Koepfe sieht die Suche nach einer kurzen Nummer hoechstens durch. */
    static final int SUCHE_HOECHSTENS = 2000;
    /** Laenge der kurzen Nummer - die ersten Zeichen der Kennung. */
    static final int NR_LAENGE = 8;

    /** Was in der Hand liegt - die Gestalt VOR dem Nehmen. */
    record Handstapel(String art, Abholgut gut, boolean nehmbar) {
    }

    /** Die Naht zur Hand des Spielers - ohne Server pruefbar. */
    interface Stapelhand {
        /** Der Stapel in der Hand, {@code null} bei leerer Hand. Darf werfen. */
        Handstapel sieh();

        /** Leert die Hand. */
        void nimm();

        /** Legt genau den gesehenen Stapel zurueck. */
        void gibZurueck();
    }

    private final Supplier<Auktionshaus> haus;
    private final Sprache sprache;
    private final Logger protokoll;
    private final Supplier<Instant> uhr;
    private final Steuersperre sperre;
    private volatile Dialogeingabe fenster;
    private volatile Spaeter spaeter;

    AuktionBefehle(Supplier<Auktionshaus> haus, Sprache sprache, Logger protokoll,
                   Supplier<Instant> uhr, Steuersperre sperre) {
        if (haus == null || sprache == null || protokoll == null || uhr == null
                || sperre == null) {
            throw new IllegalArgumentException("/auktion braucht Haus, Sprache, Protokoll,"
                    + " Uhr und Steuersperre");
        }
        this.haus = haus;
        this.sprache = sprache;
        this.protokoll = protokoll;
        this.uhr = uhr;
        this.sperre = sperre;
    }

    /** Das Eingabefenster fuer das Startgebot - einmal beim Start. */
    AuktionBefehle gibFenster(Dialogeingabe fenster, Spaeter spaeter) {
        this.fenster = fenster;
        this.spaeter = spaeter;
        return this;
    }

    LiteralCommandNode<CommandSourceStack> auktion() {
        return Commands.literal("auktion")
                .requires(quelle -> quelle.getSender().hasPermission(RECHT))
                .executes(z -> antworte(z, this::stand))
                .then(Commands.literal("liste")
                        .executes(z -> antworte(z, wer -> liste(0)))
                        .then(Commands.argument("seite", IntegerArgumentType.integer(1))
                                .executes(z -> antworte(z, wer -> liste(
                                        IntegerArgumentType.getInteger(z, "seite") - 1)))))
                .then(Commands.literal("einstellen")
                        .executes(z -> antworte(z, wer -> nutzung()))
                        .then(Commands.argument("stunden", IntegerArgumentType.integer(1))
                                .executes(this::fragePreis)
                                .then(Commands.argument("startgebot",
                                                LongArgumentType.longArg(1L))
                                        .executes(z -> stelleEin(z, 0L))
                                        .then(Commands.argument("sofortkauf",
                                                        LongArgumentType.longArg(0L))
                                                .executes(z -> stelleEin(z,
                                                        LongArgumentType.getLong(z,
                                                                "sofortkauf")))))))
                .then(Commands.literal("bieten")
                        .executes(z -> antworte(z, wer -> nutzung()))
                        .then(Commands.argument("nr", StringArgumentType.word())
                                .executes(z -> antworte(z, wer -> zeige(
                                        StringArgumentType.getString(z, "nr"))))
                                .then(Commands.argument("betrag", LongArgumentType.longArg(1L))
                                        .executes(z -> antworte(z, wer -> biete(wer,
                                                StringArgumentType.getString(z, "nr"),
                                                LongArgumentType.getLong(z, "betrag")))))))
                .then(Commands.literal("zurueckziehen")
                        .executes(z -> antworte(z, wer -> nutzung()))
                        .then(Commands.argument("nr", StringArgumentType.word())
                                .executes(z -> antworte(z, wer -> ziehZurueck(wer,
                                        StringArgumentType.getString(z, "nr"))))))
                .build();
    }

    // --- Stand und Liste ------------------------------------------------------------------

    List<Component> nutzung() {
        return sprache.bau(AuktionSatz.NUTZUNG, 1L, Einsatz.keine());
    }

    /** Die eigenen Auktionen und die eigenen Hoechstgebote. */
    List<Component> stand(UUID wer) {
        Auktionshaus h = haus.get();
        if (h == null) {
            return sprache.bau(AuktionSatz.GESTOERT, 1L, Einsatz.keine());
        }
        try {
            Instant jetzt = uhr.get();
            List<Auktionskopf> eigene = h.koepfe(jetzt, wer, null, 0, JE_SEITE);
            List<Auktionskopf> gebote = h.koepfe(jetzt, null, wer, 0, JE_SEITE);
            List<Component> zeilen = new ArrayList<>();
            if (eigene.isEmpty() && gebote.isEmpty()) {
                zeilen.addAll(sprache.bau(AuktionSatz.STAND_LEER, 1L, Einsatz.keine()));
            }
            if (!eigene.isEmpty()) {
                zeilen.addAll(sprache.bau(AuktionSatz.STAND_EIGENE, 1L, Einsatz.keine()));
                eigene.forEach(k -> zeilen.addAll(zeile(h, k, jetzt)));
            }
            if (!gebote.isEmpty()) {
                zeilen.addAll(sprache.bau(AuktionSatz.STAND_GEBOTE, 1L, Einsatz.keine()));
                gebote.forEach(k -> zeilen.addAll(zeile(h, k, jetzt)));
            }
            zeilen.addAll(nutzung());
            return zeilen;
        } catch (RuntimeException fehler) {
            protokolliere("Stand", fehler);
            return sprache.bau(AuktionSatz.GESTOERT, 1L, Einsatz.keine());
        }
    }

    /** Eine Seite der laufenden Auktionen (von 0 an). */
    List<Component> liste(int seite) {
        Auktionshaus h = haus.get();
        if (h == null) {
            return sprache.bau(AuktionSatz.GESTOERT, 1L, Einsatz.keine());
        }
        try {
            Instant jetzt = uhr.get();
            List<Auktionskopf> koepfe = h.koepfe(jetzt, null, null,
                    Math.max(0, seite) * JE_SEITE, JE_SEITE);
            if (koepfe.isEmpty()) {
                return sprache.bau(AuktionSatz.LISTE_LEER, 1L, Einsatz.keine());
            }
            List<Component> zeilen = new ArrayList<>(sprache.bau(AuktionSatz.LISTE_KOPF, 1L,
                    Einsatz.von("seite", Math.max(0, seite) + 1L)));
            koepfe.forEach(k -> zeilen.addAll(zeile(h, k, jetzt)));
            return zeilen;
        } catch (RuntimeException fehler) {
            protokolliere("Liste", fehler);
            return sprache.bau(AuktionSatz.GESTOERT, 1L, Einsatz.keine());
        }
    }

    /** {@code bieten <nr>} ohne Betrag: die Zeile der Auktion mit dem naechsten Gebot. */
    List<Component> zeige(String nr) {
        Auktionshaus h = haus.get();
        if (h == null) {
            return sprache.bau(AuktionSatz.GESTOERT, 1L, Einsatz.keine());
        }
        try {
            Instant jetzt = uhr.get();
            Optional<Auktionskopf> k = finde(h, nr, null, jetzt);
            if (k.isEmpty()) {
                return sprache.bau(AuktionSatz.UNBEKANNT, 1L, Einsatz.von("nr", nr));
            }
            return zeile(h, k.get(), jetzt);
        } catch (RuntimeException fehler) {
            protokolliere("Anzeige", fehler);
            return sprache.bau(AuktionSatz.GESTOERT, 1L, Einsatz.keine());
        }
    }

    private List<Component> zeile(Auktionshaus h, Auktionskopf k, Instant jetzt) {
        Einsatz e = Einsatz.von("nr", nr(k.kennung())).mit("ware", k.beschriftung())
                .mit("gebot", k.bieter() == null ? "-" : sprache.betrag(k.gebot()))
                .mit("naechstes", sprache.betrag(h.naechstesGebot(k)))
                .mit("stunden", reststunden(k.ende(), jetzt));
        if (k.sofortkauf() > 0L) {
            return sprache.bau(AuktionSatz.ZEILE_SOFORT, 1L,
                    e.mit("sofort", sprache.betrag(k.sofortkauf())));
        }
        return sprache.bau(AuktionSatz.ZEILE, 1L, e);
    }

    /** Die angebrochenen Reststunden - aufgerundet, mindestens 1, solange sie laeuft. */
    static long reststunden(Instant ende, Instant jetzt) {
        long sekunden = Duration.between(jetzt, ende).getSeconds();
        return Math.max(1L, (sekunden + 3599L) / 3600L);
    }

    /** Die kurze Nummer einer Auktion - die ersten Zeichen ihrer Kennung. */
    static String nr(UUID kennung) {
        return kennung.toString().substring(0, NR_LAENGE);
    }

    /**
     * Die laufende Auktion zu einer Nummer: die ganze Kennung oder die kurze Nummer. Eine
     * kurze Nummer, die zwei Auktionen trifft, trifft keine.
     */
    static Optional<Auktionskopf> finde(Auktionshaus h, String nr, UUID einsteller,
                                        Instant jetzt) {
        if (nr == null) {
            return Optional.empty();
        }
        String klein = nr.trim().toLowerCase(java.util.Locale.ROOT);
        if (!klein.matches("[0-9a-f-]{" + NR_LAENGE + ",36}")) {
            return Optional.empty();
        }
        List<Auktionskopf> treffer = h.koepfe(jetzt, einsteller, null, 0, SUCHE_HOECHSTENS)
                .stream().filter(k -> k.kennung().toString().startsWith(klein)).toList();
        return treffer.size() == 1 ? Optional.of(treffer.getFirst()) : Optional.empty();
    }

    // --- Einstellen ----------------------------------------------------------------------

    /** {@code einstellen <stunden>} ohne Preis (der Menueknopf): das Eingabefenster. */
    private int fragePreis(CommandContext<CommandSourceStack> z) {
        var sender = z.getSource().getSender();
        if (!(sender instanceof Player spieler)) {
            sprache.bau(AuktionSatz.NUR_SPIELER, 1L, Einsatz.keine())
                    .forEach(sender::sendMessage);
            return Command.SINGLE_SUCCESS;
        }
        int stunden = IntegerArgumentType.getInteger(z, "stunden");
        Auktionshaus h = haus.get();
        Dialogeingabe f = fenster;
        Spaeter s = spaeter;
        if (h == null || f == null || s == null) {
            nutzung().forEach(spieler::sendMessage);
            return Command.SINGLE_SUCCESS;
        }
        Texteingabe eingabe = preiseingabe(h.werte(), stunden, sprache);
        spieler.closeInventory();
        s.in(1L, () -> {
            if (spieler.isOnline()) {
                f.frage(spieler, eingabe, List.of(), text -> beantwortePreis(spieler, stunden,
                        text).forEach(spieler::sendMessage), p -> { });
            }
        });
        return Command.SINGLE_SUCCESS;
    }

    /**
     * Die Antwort aus dem Eingabefenster [44h-n-8]. Genommen wird nur, wenn {@code spieler}
     * noch DAS Objekt ist, das der Server zu seiner Kennung fuehrt. Die Frage "noch
     * angemeldet?" reicht hier nicht: Sie kann ueber die Kennung gehen, dann heisst ein
     * altes Objekt nach Ab- und Anmelden wieder angemeldet. Sein Inventar ist aber nicht
     * mehr das des Spielers - nimm() leerte das falsche, und der Stapel stuende zweimal da.
     * Der Vergleich der Objekte haengt nicht daran, wie der Server das beantwortet.
     * Leere Liste: nichts zu sagen.
     */
    List<Component> beantwortePreis(Player spieler, int stunden, String text) {
        if (anwesend.apply(spieler.getUniqueId()) != spieler) {
            return List.of();
        }
        String[] teile = Texteingabe.genormt(text).trim().split(" +");
        long start = Long.parseLong(teile[0]);
        long sofort = teile.length > 1 ? Long.parseLong(teile[1]) : 0L;
        return stelleEin(spieler.getUniqueId(), hand(spieler), stunden, start, sofort);
    }

    /** Das Eingabefenster: "Startgebot" oder "Startgebot Sofortkauf", nur Ziffern. */
    static Texteingabe preiseingabe(Auktionswerte w, int stunden, Sprache sprache) {
        return new Texteingabe(AuktionSatz.EINGABE_TITEL, AuktionSatz.EINGABE_PREIS,
                Einsatz.von("mindestens", sprache.betrag(w.mindestStartgebot()))
                        .mit("stunden", stunden), 21,
                text -> text.trim().matches("[0-9]{1,10}( +[0-9]{1,10})?"), "");
    }

    private int stelleEin(CommandContext<CommandSourceStack> z, long sofort) {
        var sender = z.getSource().getSender();
        if (!(sender instanceof Player spieler)) {
            sprache.bau(AuktionSatz.NUR_SPIELER, 1L, Einsatz.keine())
                    .forEach(sender::sendMessage);
            return Command.SINGLE_SUCCESS;
        }
        stelleEin(spieler.getUniqueId(), hand(spieler),
                IntegerArgumentType.getInteger(z, "stunden"),
                LongArgumentType.getLong(z, "startgebot"), sofort)
                .forEach(spieler::sendMessage);
        return Command.SINGLE_SUCCESS;
    }

    /**
     * Stellt den Stapel aus der Hand ein - die EINE Stelle mit allen Riegeln. Geprueft wird
     * VOR dem Nehmen; zurueck geht der Stapel nur bei {@code gibZurueck()}.
     */
    List<Component> stelleEin(UUID wer, Stapelhand hand, int stunden, long start,
                              long sofort) {
        Auktionshaus h = haus.get();
        if (h == null) {
            return sprache.bau(AuktionSatz.GESTOERT, 1L, Einsatz.keine());
        }
        Auktionswerte w = h.werte();
        if (!w.an()) {
            return sprache.bau(AuktionSatz.AUS, 1L, Einsatz.keine());
        }
        Handstapel stapel;
        try {
            if (sperre.bundkaufGesperrt(wer)) {
                return sprache.bau(AuktionSatz.STEUERSCHULD, 1L, Einsatz.keine());
            }
            stapel = hand.sieh();
        } catch (RuntimeException fehler) {
            protokolliere("Einstellen (vor dem Nehmen)", fehler);
            return sprache.bau(AuktionSatz.NICHT_EINGESTELLT, 1L, Einsatz.keine());
        }
        if (stapel == null) {
            return sprache.bau(AuktionSatz.LEERE_HAND, 1L, Einsatz.keine());
        }
        if (!stapel.nehmbar()) {
            return sprache.bau(AuktionSatz.NICHT_NEHMBAR, 1L, Einsatz.keine());
        }
        String ware = stapel.gut().beschriftung();
        if (!w.erlaubt(stapel.art())) {
            return sprache.bau(AuktionSatz.VERBOTEN, 1L, Einsatz.von("ware", ware));
        }
        UUID kennung = UUID.randomUUID();
        hand.nimm();
        Auktionshaus.Einstellung e;
        try {
            e = h.stelleEin(kennung, wer, stapel.gut(), stapel.art(), start, sofort, stunden,
                    uhr.get());
        } catch (RuntimeException fehler) {
            protokolliere("Einstellen", fehler);
            e = Auktionshaus.Einstellung.GESTOERT;
        }
        if (e.gibZurueck()) {
            hand.gibZurueck();
        }
        Einsatz nichts = Einsatz.keine();
        return switch (e) {
            case EINGESTELLT -> sprache.bau(AuktionSatz.EINGESTELLT, 1L,
                    Einsatz.von("nr", nr(kennung)).mit("ware", ware)
                            .mit("start", sprache.betrag(start)).mit("stunden", stunden)
                            .mit("gebuehr", sprache.betrag(w.einstellgebuehr())));
            case AUS -> sprache.bau(AuktionSatz.AUS, 1L, nichts);
            case VERBOTEN -> sprache.bau(AuktionSatz.VERBOTEN, 1L, Einsatz.von("ware", ware));
            case LAUFZEIT -> sprache.bau(AuktionSatz.LAUFZEIT, 1L, Einsatz.von("laufzeiten",
                    laufzeiten(w)));
            case STARTGEBOT -> sprache.bau(AuktionSatz.STARTGEBOT, 1L,
                    Einsatz.von("mindestens", sprache.betrag(w.mindestStartgebot())));
            case SOFORTKAUF -> sprache.bau(w.sofortkauf() ? AuktionSatz.SOFORTKAUF
                    : AuktionSatz.SOFORTKAUF_AUS, 1L, nichts);
            case ZU_VIELE -> sprache.bau(AuktionSatz.ZU_VIELE, 1L,
                    Einsatz.von("hoechstens", w.hoechstensJeSpieler()));
            case NICHT_GEDECKT -> sprache.bau(AuktionSatz.EINSTELLGEBUEHR_FEHLT, 1L,
                    Einsatz.von("gebuehr", sprache.betrag(w.einstellgebuehr())));
            case ABGELEGT -> sprache.bau(AuktionSatz.ABGELEGT, 1L, Einsatz.von("ware", ware));
            case GESTOERT -> sprache.bau(AuktionSatz.NICHT_EINGESTELLT, 1L, nichts);
            case UNGEWISS -> {
                protokoll.warning("Auktion " + kennung + " von " + wer + ": UNGEWISS beim"
                        + " Einstellen. Ware: " + stapel.gut().inhalt() + " - vor jedem Ersatz"
                        + " pruefen: steht die Auktion UND liegt die Ware im Abholfach?");
                yield sprache.bau(AuktionSatz.EINSTELLEN_UNGEWISS, 1L,
                        Einsatz.von("ware", ware));
            }
        };
    }

    /** Die waehlbaren Laufzeiten als Text, etwa "12, 24, 48". */
    static String laufzeiten(Auktionswerte w) {
        return String.join(", ", w.laufzeitenStunden().stream().map(String::valueOf).toList());
    }

    /** Die Hand eines Spielers: die Hauptband, die Gestalt beim Sehen gemerkt. */
    static Stapelhand hand(Player spieler) {
        return new Stapelhand() {
            private ItemStack gesehen;

            @Override
            public Handstapel sieh() {
                ItemStack s = spieler.getInventory().getItemInMainHand();
                if (s == null || s.isEmpty()) {
                    return null;
                }
                gesehen = s.clone();
                return new Handstapel(gesehen.getType().getKey().getKey(),
                        new Abholgut(Ladenware.beschriftung(gesehen),
                                Ladenware.alsText(gesehen)),
                        Auftragmenue.nehmbar(gesehen));
            }

            @Override
            public void nimm() {
                spieler.getInventory().setItemInMainHand(null);
            }

            @Override
            public void gibZurueck() {
                if (gesehen == null) {
                    return;
                }
                ItemStack jetzt = spieler.getInventory().getItemInMainHand();
                if (jetzt == null || jetzt.isEmpty()) {
                    spieler.getInventory().setItemInMainHand(gesehen);
                    return;
                }
                for (ItemStack rest : spieler.getInventory().addItem(gesehen).values()) {
                    spieler.getWorld().dropItemNaturally(spieler.getLocation(), rest);
                }
            }
        };
    }

    // --- Bieten und Zurueckziehen --------------------------------------------------------

    /** Bietet {@code betrag} Mark; erreicht er den Sofortpreis, wird zu diesem gekauft. */
    List<Component> biete(UUID wer, String nr, long betrag) {
        Auktionshaus h = haus.get();
        if (h == null) {
            return sprache.bau(AuktionSatz.GESTOERT, 1L, Einsatz.keine());
        }
        if (!h.werte().an()) {
            return sprache.bau(AuktionSatz.AUS, 1L, Einsatz.keine());
        }
        Instant jetzt = uhr.get();
        Optional<Auktionskopf> kopf;
        try {
            if (sperre.bundkaufGesperrt(wer)) {
                return sprache.bau(AuktionSatz.STEUERSCHULD, 1L, Einsatz.keine());
            }
            kopf = finde(h, nr, null, jetzt);
        } catch (RuntimeException fehler) {
            protokolliere("Bieten (Suche)", fehler);
            return sprache.bau(AuktionSatz.NICHT_GEBOTEN, 1L, Einsatz.keine());
        }
        if (kopf.isEmpty()) {
            return sprache.bau(AuktionSatz.UNBEKANNT, 1L, Einsatz.von("nr", nr));
        }
        UUID kennung = kopf.get().kennung();
        Auktionshaus.Bescheid b = h.biete(wer, kennung, betrag, jetzt);
        b.fehler().ifPresent(f -> protokolliere("Bieten " + kennung, f));
        String ware = b.auktion().map(a -> a.ware().beschriftung())
                .orElse(kopf.get().beschriftung());
        Einsatz nichts = Einsatz.keine();
        return switch (b.gebot()) {
            case GEBOTEN -> {
                b.auktion().flatMap(Auktion::hoechstbietender).ifPresent(vorher ->
                        ueberboten.accept(vorher, sprache.bau(AuktionSatz.UEBERBOTEN, 1L,
                                Einsatz.von("ware", ware).mit("gebot",
                                        sprache.betrag(betrag)))));
                yield sprache.bau(AuktionSatz.GEBOTEN, 1L, Einsatz.von("nr", nr(kennung))
                        .mit("ware", ware).mit("gebot", sprache.betrag(betrag)));
            }
            case SOFORT_GEKAUFT -> {
                b.auktion().flatMap(Auktion::hoechstbietender).ifPresent(vorher ->
                        ueberboten.accept(vorher, sprache.bau(AuktionSatz.UEBERBOTEN, 1L,
                                Einsatz.von("ware", ware).mit("gebot", sprache.betrag(
                                        b.auktion().get().sofortkauf())))));
                // Der Einsteller erfaehrt den Verkauf sofort - der Takt sieht diese Auktion nie.
                b.auktion().ifPresent(a -> ueberboten.accept(a.einsteller(), sprache.bau(
                        AuktionSatz.ENDE_VERKAUFT, 1L, Einsatz.von("ware", ware)
                                .mit("gebot", sprache.betrag(a.sofortkauf()))
                                .mit("gebuehr", sprache.betrag(h.gebuehrAuf(a.sofortkauf()))))));
                yield sprache.bau(AuktionSatz.SOFORT_GEKAUFT, 1L, Einsatz.von("nr",
                        nr(kennung)).mit("ware", ware).mit("preis", sprache.betrag(
                        b.auktion().map(Auktion::sofortkauf).orElse(betrag))));
            }
            case AUS -> sprache.bau(AuktionSatz.AUS, 1L, nichts);
            case UNBEKANNT -> sprache.bau(AuktionSatz.UNBEKANNT, 1L, Einsatz.von("nr", nr));
            case VORBEI -> sprache.bau(AuktionSatz.VORBEI, 1L, Einsatz.von("nr", nr));
            case EIGENE -> sprache.bau(AuktionSatz.EIGENE, 1L, nichts);
            case ZWEITKONTO -> sprache.bau(AuktionSatz.ZWEITKONTO, 1L, nichts);
            case SCHON_HOECHSTER -> sprache.bau(AuktionSatz.SCHON_HOECHSTER, 1L, nichts);
            case ZU_NIEDRIG -> sprache.bau(AuktionSatz.ZU_NIEDRIG, 1L,
                    Einsatz.von("mindestens", sprache.betrag(b.mindestens())));
            case NICHT_GEDECKT -> sprache.bau(AuktionSatz.GEBOT_NICHT_GEDECKT, 1L,
                    Einsatz.von("gebot", sprache.betrag(betrag)));
            case VERALTET -> sprache.bau(AuktionSatz.VERALTET, 1L, nichts);
            case GESTOERT -> sprache.bau(AuktionSatz.NICHT_GEBOTEN, 1L, nichts);
            case UNGEWISS -> {
                protokoll.warning("Auktion " + kennung + ": UNGEWISS beim Gebot von " + wer
                        + " ueber " + betrag + " - Auktion und Konto vor jedem Ersatz pruefen.");
                yield sprache.bau(AuktionSatz.BIETEN_UNGEWISS, 1L,
                        Einsatz.von("nr", nr(kennung)));
            }
        };
    }

    /**
     * Ansagen an andere Spieler (der Ueberbotene, beim Sofortkauf auch der Einsteller) - das
     * Plugin sendet, wenn er da ist.
     */
    private volatile java.util.function.BiConsumer<UUID, List<Component>> ueberboten =
            (wer, zeilen) -> { };

    AuktionBefehle gibAnsage(java.util.function.BiConsumer<UUID, List<Component>> an) {
        this.ueberboten = an == null ? (wer, zeilen) -> { } : an;
        return this;
    }

    /**
     * Wer zu einer Kennung gerade am Server ist - im Betrieb {@code Bukkit::getPlayer}, in
     * den Proben eine Attrappe [44h-n-8].
     */
    private volatile Function<UUID, Player> anwesend = Bukkit::getPlayer;

    AuktionBefehle gibAnwesend(Function<UUID, Player> wer) {
        this.anwesend = wer == null ? Bukkit::getPlayer : wer;
        return this;
    }

    /** Zieht eine eigene Auktion ohne Gebot zurueck - die Ware geht ins Abholfach. */
    List<Component> ziehZurueck(UUID wer, String nr) {
        Auktionshaus h = haus.get();
        if (h == null) {
            return sprache.bau(AuktionSatz.GESTOERT, 1L, Einsatz.keine());
        }
        Instant jetzt = uhr.get();
        Optional<Auktionskopf> kopf;
        try {
            kopf = finde(h, nr, null, jetzt);
        } catch (RuntimeException fehler) {
            protokolliere("Zurueckziehen (Suche)", fehler);
            return sprache.bau(AuktionSatz.NICHT_ZURUECKGEZOGEN, 1L, Einsatz.keine());
        }
        if (kopf.isEmpty()) {
            return sprache.bau(AuktionSatz.UNBEKANNT, 1L, Einsatz.von("nr", nr));
        }
        Auktionskopf k = kopf.get();
        Einsatz nichts = Einsatz.keine();
        return switch (h.ziehZurueck(wer, k.kennung(), jetzt)) {
            case ZURUECKGEZOGEN -> sprache.bau(AuktionSatz.ZURUECKGEZOGEN, 1L,
                    Einsatz.von("nr", nr(k.kennung())).mit("ware", k.beschriftung()));
            case UNBEKANNT -> sprache.bau(AuktionSatz.UNBEKANNT, 1L, Einsatz.von("nr", nr));
            case FREMD -> sprache.bau(AuktionSatz.FREMD, 1L, nichts);
            case HAT_GEBOT -> sprache.bau(AuktionSatz.HAT_GEBOT, 1L, nichts);
            case GESTOERT -> sprache.bau(AuktionSatz.NICHT_ZURUECKGEZOGEN, 1L, nichts);
            case UNGEWISS -> {
                protokoll.warning("Auktion " + k.kennung() + ": UNGEWISS beim Zurueckziehen"
                        + " durch " + wer + " - Auktion UND Abholfach pruefen.");
                yield sprache.bau(AuktionSatz.RUECKZUG_UNGEWISS, 1L,
                        Einsatz.von("nr", nr(k.kennung())));
            }
        };
    }

    // --- Hilfen ---------------------------------------------------------------------------

    /** Nur Spieler; die Antwort geht an den Sender. */
    private int antworte(CommandContext<CommandSourceStack> z,
                         Function<UUID, List<Component>> tat) {
        var sender = z.getSource().getSender();
        if (!(sender instanceof Player spieler)) {
            sprache.bau(AuktionSatz.NUR_SPIELER, 1L, Einsatz.keine())
                    .forEach(sender::sendMessage);
            return Command.SINGLE_SUCCESS;
        }
        tat.apply(spieler.getUniqueId()).forEach(spieler::sendMessage);
        return Command.SINGLE_SUCCESS;
    }

    private void protokolliere(String was, Throwable fehler) {
        protokoll.warning("Auktion " + was + ": " + fehler.getClass().getSimpleName() + " - "
                + fehler.getMessage());
    }
}
