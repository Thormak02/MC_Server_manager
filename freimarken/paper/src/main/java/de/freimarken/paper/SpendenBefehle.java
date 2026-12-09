package de.freimarken.paper;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.mojang.brigadier.tree.LiteralCommandNode;
import de.freimarken.kern.Bundesprojekt;
import de.freimarken.kern.Bundesprojektablage;
import de.freimarken.kern.Bundesprojektbuch;
import de.freimarken.kern.Zug;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

/**
 * {@code /spenden} fuer jeden und {@code /bundesprojekt} fuer das Team [07.12.2026, B2].
 *
 * <p>Die Regel steht im {@link Bundesprojektbuch}; hier stehen die Befehle, das gemerkte
 * Angebot je Spieler, die Ansagen an alle und die Meldung erstatteter Spenden.
 *
 * <p><b>Erstattungen gehen ueber EINEN Weg</b> ({@link #meldeErstattungen}): beim Beitritt
 * und gleich nach dem Schliessen fuer alle, die online sind. Was ein Aufruf meldet, ist
 * quittiert - nie zweimal, und ein Abwesender liest es beim naechsten Beitritt.
 */
final class SpendenBefehle implements Listener {

    /** {@code /spenden} - fuer jeden. */
    static final String RECHT = "freimarken.spenden";
    /** {@code /bundesprojekt} - nur Betreiber/op [Nutzer 07.12.2026]. */
    static final String RECHT_VERWALTEN = "freimarken.bundesprojekt.verwalten";
    static final String BESTAETIGEN = "bestaetigen";

    private final Bundesprojektbuch buch;
    private final Sprache sprache;
    private final Supplier<Collection<? extends Player>> alle;
    private final Blocktext.Namensgeber namen;
    private final Runnable tafel;
    private final Logger protokoll;
    private final Clock uhr;

    /** Das zuletzt genannte Angebot je Spieler ("projekt:betrag") - erst es macht
     * "bestaetigen" gueltig. */
    private final Map<UUID, String> angebote = new ConcurrentHashMap<>();
    /** Die Schluessel fuer die Tab-Ergaenzung - NICHT aus der Ablage, die ist die Datenbank. */
    private volatile List<String> schluessel = List.of();

    /** @param tafel erneuert die Tafel der Spendenhalle - ohne Tafel ein leerer Lauf */
    SpendenBefehle(Bundesprojektbuch buch, Sprache sprache,
                   Supplier<Collection<? extends Player>> alle, Blocktext.Namensgeber namen,
                   Runnable tafel, Logger protokoll, Clock uhr) {
        if (buch == null || sprache == null || alle == null || namen == null || tafel == null
                || protokoll == null || uhr == null) {
            throw new IllegalArgumentException("/spenden braucht Buch, Sprache, Spieler,"
                    + " Namen, Tafel, Protokoll und Uhr");
        }
        this.buch = buch;
        this.sprache = sprache;
        this.alle = alle;
        this.namen = namen;
        this.tafel = tafel;
        this.protokoll = protokoll;
        this.uhr = uhr;
        merkeSchluessel();
    }

    private void merkeSchluessel() {
        try {
            schluessel = buch.alle().stream().map(Bundesprojekt::schluessel).toList();
        } catch (RuntimeException fehler) {
            protokoll.warning("Bundesprojekte: Schluessel nicht lesbar - "
                    + fehler.getClass().getSimpleName());
        }
    }

    private CompletableFuture<Suggestions> schlageVor(CommandContext<CommandSourceStack> z,
                                                      SuggestionsBuilder bauer) {
        String anfang = bauer.getRemainingLowerCase();
        schluessel.stream().filter(s -> s.startsWith(anfang)).forEach(bauer::suggest);
        return bauer.buildFuture();
    }

    /** {@code /spenden [betrag] [projekt] [bestaetigen]}. */
    LiteralCommandNode<CommandSourceStack> spenden() {
        return Commands.literal("spenden")
                .requires(quelle -> quelle.getSender().hasPermission(RECHT))
                .executes(z -> antworte(z, () -> liste(z.getSource().getExecutor())))
                .then(Commands.argument("betrag", StringArgumentType.word())
                        .executes(z -> antworte(z, () -> spende(z.getSource().getExecutor(),
                                StringArgumentType.getString(z, "betrag"), null, false)))
                        .then(Commands.argument("projekt", StringArgumentType.word())
                                .suggests(this::schlageVor)
                                .executes(z -> antworte(z, () -> spende(
                                        z.getSource().getExecutor(),
                                        StringArgumentType.getString(z, "betrag"),
                                        StringArgumentType.getString(z, "projekt"), false)))
                                .then(Commands.literal(BESTAETIGEN)
                                        .executes(z -> antworte(z, () -> spende(
                                                z.getSource().getExecutor(),
                                                StringArgumentType.getString(z, "betrag"),
                                                StringArgumentType.getString(z, "projekt"),
                                                true))))))
                .build();
    }

    /** {@code /bundesprojekt} - neu, beschreibung, schliessen, gebaut, liste. */
    LiteralCommandNode<CommandSourceStack> bundesprojekt() {
        return Commands.literal("bundesprojekt")
                .requires(quelle -> quelle.getSender().hasPermission(RECHT_VERWALTEN))
                .executes(z -> antworte(z, this::wie))
                .then(Commands.literal("liste")
                        .executes(z -> antworte(z, this::teamListe)))
                // Jedes Literal und jedes Zwischenargument mit eigenem .executes - sonst
                // endete ein halber Befehl in Brigadiers englischer Absage.
                .then(Commands.literal("neu")
                        .executes(z -> antworte(z, this::wie))
                        .then(Commands.argument("projekt", StringArgumentType.word())
                                .executes(z -> antworte(z, this::wie))
                                .then(Commands.argument("ziel", StringArgumentType.word())
                                        .executes(z -> antworte(z, this::wie))
                                        .then(Commands.argument("name",
                                                        StringArgumentType.greedyString())
                                                .executes(z -> antworte(z, () -> neu(
                                                        z.getSource().getSender(),
                                                        StringArgumentType.getString(z,
                                                                "projekt"),
                                                        StringArgumentType.getString(z, "ziel"),
                                                        StringArgumentType.getString(z,
                                                                "name"))))))))
                .then(Commands.literal("beschreibung")
                        .executes(z -> antworte(z, this::wie))
                        .then(Commands.argument("projekt", StringArgumentType.word())
                                .suggests(this::schlageVor)
                                .executes(z -> antworte(z, this::wie))
                                .then(Commands.argument("text",
                                                StringArgumentType.greedyString())
                                        .executes(z -> antworte(z, () -> beschreibe(
                                                StringArgumentType.getString(z, "projekt"),
                                                StringArgumentType.getString(z, "text")))))))
                .then(Commands.literal("schliessen")
                        .executes(z -> antworte(z, this::wie))
                        .then(Commands.argument("projekt", StringArgumentType.word())
                                .suggests(this::schlageVor)
                                .executes(z -> antworte(z, () -> schliessenFrage(
                                        StringArgumentType.getString(z, "projekt"))))
                                .then(Commands.literal(BESTAETIGEN)
                                        .executes(z -> antworte(z, () -> schliesse(
                                                z.getSource().getSender(),
                                                StringArgumentType.getString(z,
                                                        "projekt")))))))
                .then(Commands.literal("gebaut")
                        .executes(z -> antworte(z, this::wie))
                        .then(Commands.argument("projekt", StringArgumentType.word())
                                .suggests(this::schlageVor)
                                .executes(z -> antworte(z, () -> gebaut(
                                        z.getSource().getSender(),
                                        StringArgumentType.getString(z, "projekt"))))))
                .build();
    }

    // --- /spenden ----------------------------------------------------------------------

    /** Die Projekte, die Spenden nehmen, mit der eigenen Summe. */
    List<Component> liste(Entity wer) {
        return liste(wer, List.of());
    }

    /**
     * Der Klick auf den Spendenstock [07.12.2026, B2 F2]: dieselbe Liste, unter jedem Projekt
     * eine Zeile mit Knoepfen, die {@code /spenden <betrag> <projekt>} ausfuehren. Ab
     * {@code bestaetigen-ab} kommt so erst das Angebot - der Knopf haengt kein bestaetigen an.
     *
     * @param betraege die Knopfbetraege aus der config; kleinere als die Mindestspende fallen weg
     */
    List<Component> stock(Entity wer, List<Long> betraege) {
        return liste(wer, betraege == null ? List.of() : betraege);
    }

    /** Der Klick auf den Spendenstock: die Liste mit Knoepfen an den Spieler. */
    void zeigeStock(Player wer, List<Long> betraege) {
        sende(wer, stock(wer, betraege));
    }

    /**
     * Die Knopfzeile EINES Projekts - der Text aus der Sprachdatei, der Klick im Code
     * (ein Klick-Tag ist in der Sprachdatei verboten). Paketweit fuer die Probe.
     */
    static Component knoepfe(Sprache sprache, String projekt, List<Long> betraege,
                             long mindest) {
        Component zeile = Component.text("  ");
        boolean erster = true;
        for (long betrag : betraege) {
            if (betrag < mindest) {
                continue;
            }
            if (!erster) {
                zeile = zeile.append(Component.text(" "));
            }
            erster = false;
            zeile = zeile.append(sprache.eineZeile(SpendenSatz.KNOPF, Einsatz.von("betrag",
                            sprache.betrag(betrag)))
                    .clickEvent(ClickEvent.runCommand("/spenden " + betrag + " " + projekt)));
        }
        return zeile;
    }

    private List<Component> liste(Entity wer, List<Long> betraege) {
        UUID kennung = wer instanceof Player spieler ? spieler.getUniqueId() : null;
        // JEDER Datenbankaufruf im try - auch die eigene Summe je Projekt: Reisst die
        // Verbindung mittendrin, kommt der Stoerungssatz statt Brigadiers englischer Absage.
        try {
            List<Bundesprojekt> nehmende = buch.nehmende();
            if (nehmende.isEmpty()) {
                return satz(SpendenSatz.LISTE_LEER, Einsatz.keine());
            }
            List<Component> zeilen = new ArrayList<>(satz(SpendenSatz.LISTE_KOPF,
                    Einsatz.keine()));
            for (Bundesprojekt p : nehmende) {
                long eigene = kennung == null ? 0L : buch.summe(p.id(), kennung);
                zeilen.addAll(satz(SpendenSatz.LISTE_ZEILE, Einsatz.von("projekt",
                        p.schluessel()).mit("name", p.name())
                        .mit("stand", sprache.betrag(p.stand()))
                        .mit("ziel", sprache.betrag(p.ziel())).mit("prozent", p.prozent())
                        .mit("eigene", sprache.betrag(eigene))));
                if (!betraege.isEmpty()) {
                    zeilen.add(knoepfe(sprache, p.schluessel(), betraege,
                            buch.werte().mindestspende()));
                }
            }
            zeilen.addAll(satz(SpendenSatz.LISTE_FUSS, Einsatz.von("mindest",
                    sprache.betrag(buch.werte().mindestspende()))));
            return zeilen;
        } catch (RuntimeException fehler) {
            return gestoert("Liste", fehler);
        }
    }

    /** Die nackte Zahl eines Betrags, -1 wenn es keine ist. */
    static long zahl(String roh) {
        if (roh == null || roh.isEmpty() || roh.length() > 12) {
            return -1L;
        }
        for (int i = 0; i < roh.length(); i++) {
            if (!Character.isDigit(roh.charAt(i))) {
                return -1L;
            }
        }
        return Long.parseLong(roh);
    }

    /**
     * Eine Spende. Ab {@code bestaetigen-ab} erst ein Angebot; bestaetigt wird nur genau
     * DIESES Angebot (Projekt und Betrag), sonst kommt ein neues.
     */
    List<Component> spende(Entity wer, String roherBetrag, String projekt, boolean bestaetigt) {
        if (!(wer instanceof Player spieler)) {
            return satz(SpendenSatz.KEINE_KONSOLE, Einsatz.keine());
        }
        // "/spenden 50000 bestaetigen": das Wort steht an der Stelle des Projekts.
        if (projekt != null && BESTAETIGEN.equals(projekt.toLowerCase(Locale.ROOT))) {
            projekt = null;
            bestaetigt = true;
        }
        long betrag = zahl(roherBetrag);
        if (betrag <= 0L) {
            return satz(SpendenSatz.BETRAG_UNGUELTIG, Einsatz.von("betrag", roherBetrag));
        }
        UUID kennung = spieler.getUniqueId();
        Bundesprojektbuch.Spende ergebnis;
        try {
            List<Component> vorab = vorpruefung(betrag);
            if (vorab != null) {
                return vorab;
            }
            if (buch.werte().brauchtBestaetigung(betrag)) {
                Bundesprojektbuch.Spende wahl = buch.waehle(projekt);
                if (wahl.bescheid() != Bundesprojektbuch.Spendenbescheid.GESPENDET) {
                    return absage(wahl, projekt);
                }
                Bundesprojekt p = wahl.projekt().orElseThrow();
                String angebot = p.schluessel() + ":" + betrag;
                String gemerkt = angebote.remove(kennung);
                if (!bestaetigt || !angebot.equals(gemerkt)) {
                    angebote.put(kennung, angebot);
                    return satz(SpendenSatz.ANGEBOT, Einsatz.von("betrag",
                            sprache.betrag(betrag)).mit("name", p.name())
                            .mit("zahl", Long.toString(betrag)).mit("projekt", p.schluessel()));
                }
                projekt = p.schluessel();
            }
            ergebnis = buch.spende(kennung, betrag, projekt, uhr.instant());
        } catch (Zug.Ungewiss fehler) {
            // Das Festschreiben kann angekommen sein: NICHT "nichts gebucht" sagen, sonst
            // spendet er noch einmal und zahlt doppelt. Das Angebot bleibt verbraucht.
            protokolliereUngewiss("Spende von " + spieler.getName() + " (" + kennung + "), "
                    + "Betrag " + betrag + ", Projekt " + (projekt == null ? "(das eine offene)"
                    : projekt) + " - steht in bundesprojekt_spenden und in buchungen"
                    + " (Grund SPENDE)", fehler);
            tafel.run();
            return satz(SpendenSatz.UNGEWISS, Einsatz.keine());
        } catch (RuntimeException fehler) {
            return gestoert("Spende von " + spieler.getName(), fehler);
        }
        if (ergebnis.bescheid() != Bundesprojektbuch.Spendenbescheid.GESPENDET) {
            return absage(ergebnis, projekt);
        }
        Bundesprojekt p = ergebnis.projekt().orElseThrow();
        protokoll.info(spieler.getName() + " spendet " + betrag + " Mark fuer Bundesprojekt "
                + p.schluessel() + " (Stand " + p.stand() + " von " + p.ziel() + ").");
        List<Component> zeilen = new ArrayList<>(satz(SpendenSatz.GESPENDET,
                Einsatz.von("betrag", sprache.betrag(betrag)).mit("name", p.name())
                        .mit("prozent", p.prozent())
                        .mit("eigene", sprache.betrag(ergebnis.summeProjekt()))
                        .mit("gesamt", sprache.betrag(ergebnis.summeGesamt()))));
        for (String titel : ergebnis.neueTitel()) {
            zeilen.addAll(satz(SpendenSatz.TITEL, Einsatz.von("posten", titel)));
        }
        if (!ergebnis.nichtVergeben().isEmpty()) {
            protokoll.warning("Bundesprojekte: Titel " + ergebnis.nichtVergeben() + " nicht"
                    + " vergeben - kein Posten unter muenzhaus.kosmetik.posten.");
        }
        if (ergebnis.erreicht()) {
            sendeAllen(satz(SpendenSatz.ANSAGE_ERREICHT, Einsatz.von("name", p.name())
                    .mit("spieler", spieler.getName())));
        } else if (ergebnis.meilenstein() > 0) {
            sendeAllen(satz(SpendenSatz.ANSAGE_MEILENSTEIN, Einsatz.von("name", p.name())
                    .mit("prozent", ergebnis.meilenstein()).mit("spieler", spieler.getName())));
        }
        tafel.run();
        return zeilen;
    }

    /** Stock an und Mindestspende - fuer Befehl und Menue dieselbe Frage; null heisst gut. */
    private List<Component> vorpruefung(long betrag) {
        if (!buch.werte().an()) {
            return satz(SpendenSatz.AUS, Einsatz.keine());
        }
        if (betrag < buch.werte().mindestspende()) {
            return satz(SpendenSatz.UNTER_MINDEST, Einsatz.von("mindest",
                    sprache.betrag(buch.werte().mindestspende())));
        }
        return null;
    }

    // --- Das Menue des Spendenverwalters [07.12.2026, O2] ------------------------------

    /** Ob dieser Betrag erst bestaetigt werden muss (ab {@code bestaetigen-ab}). */
    boolean brauchtBestaetigung(long betrag) {
        return buch.werte().brauchtBestaetigung(betrag);
    }

    /**
     * Die Bestaetigungsseite MERKT das Angebot - genau wie {@code /spenden <n> <projekt>}
     * ohne bestaetigen; der Ja-Knopf tippt danach {@code ... bestaetigen}, und {@link #spende}
     * bucht nur genau dieses Angebot, einmal. Leer heisst gemerkt, sonst die Absage. Gebucht
     * wird hier NIE etwas.
     */
    List<Component> merke(Player wer, long betrag, String projekt) {
        try {
            List<Component> vorab = vorpruefung(betrag);
            if (vorab != null) {
                return vorab;
            }
            if (!buch.werte().brauchtBestaetigung(betrag)) {
                return List.of();
            }
            Bundesprojektbuch.Spende wahl = buch.waehle(projekt);
            if (wahl.bescheid() != Bundesprojektbuch.Spendenbescheid.GESPENDET) {
                return absage(wahl, projekt);
            }
            angebote.put(wer.getUniqueId(), wahl.projekt().orElseThrow().schluessel() + ":"
                    + betrag);
            return List.of();
        } catch (RuntimeException fehler) {
            return gestoert("Angebot im Menue", fehler);
        }
    }

    /** Die Lage des Spendenverwalters: offene Projekte mit eigener Summe. */
    Figurmenue.Spendenlage lage(Player wer, String figur) {
        List<Figurmenue.Projekt> projekte = new ArrayList<>();
        for (Bundesprojekt p : buch.nehmende()) {
            projekte.add(projekt(wer, p));
        }
        return new Figurmenue.Spendenlage(figur, projekte,
                sprache.betrag(buch.werte().mindestspende()),
                sprache.betrag(buch.werte().bestaetigenAb()));
    }

    /** Ein offenes Projekt nach Schluessel - leer, wenn es keine Spenden (mehr) nimmt. */
    java.util.Optional<Figurmenue.Projekt> projekt(Player wer, String schluessel) {
        return buch.nehmende().stream().filter(p -> p.schluessel().equals(schluessel))
                .findFirst().map(p -> projekt(wer, p));
    }

    private Figurmenue.Projekt projekt(Player wer, Bundesprojekt p) {
        return new Figurmenue.Projekt(p.schluessel(), p.name(), sprache.betrag(p.stand()),
                sprache.betrag(p.ziel()), p.prozent(),
                sprache.betrag(buch.summe(p.id(), wer.getUniqueId())));
    }

    /** Die drei groessten Spender eines Projekts. */
    List<Figurmenue.Spender> spender(String schluessel) {
        Bundesprojekt p = buch.projekt(schluessel).orElse(null);
        if (p == null) {
            return List.of();
        }
        return buch.spender(p.id(), 3).stream().map(s -> new Figurmenue.Spender(
                namen.von(s.spieler()), sprache.betrag(s.summe()))).toList();
    }

    /** Die Knopfbetraege - kleinere als die Mindestspende fallen weg, wie im Chat. */
    List<Figurmenue.Betrag> betraege(List<Long> knoepfe) {
        List<Figurmenue.Betrag> b = new ArrayList<>();
        for (long n : knoepfe == null ? List.<Long>of() : knoepfe) {
            if (n >= buch.werte().mindestspende()) {
                b.add(new Figurmenue.Betrag(n, sprache.betrag(n),
                        buch.werte().brauchtBestaetigung(n)));
            }
        }
        return b;
    }

    /** Die Texteingabe "eigener Betrag": nur Ziffern - dieselbe Regel wie {@link #zahl}. */
    Texteingabe betragEingabe(String name) {
        return new Texteingabe(MenueSatz.SP_EINGABE_TITEL, MenueSatz.SP_EINGABE_FELD,
                Einsatz.von("name", name).mit("mindest",
                        sprache.betrag(buch.werte().mindestspende())), 12,
                text -> zahl(text) > 0L, "");
    }

    private List<Component> absage(Bundesprojektbuch.Spende ergebnis, String projekt) {
        return switch (ergebnis.bescheid()) {
            case GESPENDET -> List.of();
            case AUS -> satz(SpendenSatz.AUS, Einsatz.keine());
            case KEINES -> satz(SpendenSatz.KEINES, Einsatz.keine());
            case MEHRERE -> {
                List<Component> zeilen = new ArrayList<>(satz(SpendenSatz.MEHRERE,
                        Einsatz.keine()));
                zeilen.addAll(liste(null));
                yield zeilen;
            }
            case UNBEKANNT -> satz(SpendenSatz.UNBEKANNT, Einsatz.von("projekt",
                    projekt == null ? "" : projekt));
            case NIMMT_NICHTS -> satz(SpendenSatz.NIMMT_NICHTS, Einsatz.von("name",
                    ergebnis.projekt().map(Bundesprojekt::name).orElse("?")));
            case UNTER_MINDEST -> satz(SpendenSatz.UNTER_MINDEST, Einsatz.von("mindest",
                    sprache.betrag(buch.werte().mindestspende())));
            case ZU_WENIG_GELD -> satz(SpendenSatz.ZU_WENIG, Einsatz.von("betrag",
                    sprache.betrag(ergebnis.betrag())));
        };
    }

    /**
     * Meldet die erstatteten Spenden, die der Spieler noch nicht gelesen hat - der EINE Weg
     * fuer den Beitritt und fuer das Schliessen.
     */
    void meldeErstattungen(Player spieler) {
        List<Bundesprojektablage.Erstattung> offen;
        try {
            offen = buch.meldeErstattungen(spieler.getUniqueId());
        } catch (RuntimeException fehler) {
            protokoll.log(Level.WARNING, "Bundesprojekte: Erstattungen fuer "
                    + spieler.getName() + " nicht lesbar - "
                    + fehler.getClass().getSimpleName(), fehler);
            return;
        }
        for (Bundesprojektablage.Erstattung e : offen) {
            sende(spieler, satz(SpendenSatz.ERSTATTET, Einsatz.von("betrag",
                    sprache.betrag(e.summe())).mit("name", e.name())));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void beimBeitritt(PlayerJoinEvent ereignis) {
        meldeErstattungen(ereignis.getPlayer());
    }

    // --- /bundesprojekt -----------------------------------------------------------------

    List<Component> wie() {
        return satz(SpendenSatz.TEAM_WIE, Einsatz.keine());
    }

    List<Component> teamListe() {
        // Wie bei liste: auch die Spenderzahl je Projekt fragt die Datenbank.
        try {
            List<Bundesprojekt> projekte = buch.alle();
            if (projekte.isEmpty()) {
                return satz(SpendenSatz.LISTE_LEER, Einsatz.keine());
            }
            List<Component> zeilen = new ArrayList<>(satz(SpendenSatz.LISTE_KOPF,
                    Einsatz.keine()));
            for (Bundesprojekt p : projekte) {
                zeilen.addAll(satz(SpendenSatz.TEAM_LISTE_ZEILE, Einsatz.von("projekt",
                        p.schluessel()).mit("name", p.name()).mit("zustand", zustand(p))
                        .mit("stand", sprache.betrag(p.stand()))
                        .mit("ziel", sprache.betrag(p.ziel())).mit("prozent", p.prozent())
                        .mit("spender", buch.spenderzahl(p.id()))));
            }
            return zeilen;
        } catch (RuntimeException fehler) {
            return gestoert("Liste", fehler);
        }
    }

    private String zustand(Bundesprojekt p) {
        SpendenSatz wort = switch (p.zustand()) {
            case OFFEN -> SpendenSatz.ZUSTAND_OFFEN;
            case ERREICHT -> SpendenSatz.ZUSTAND_ERREICHT;
            case GEBAUT -> SpendenSatz.ZUSTAND_GEBAUT;
            case GESCHLOSSEN -> SpendenSatz.ZUSTAND_GESCHLOSSEN;
        };
        return sprache.wort(wort, Einsatz.keine());
    }

    List<Component> neu(CommandSender wer, String projekt, String rohesZiel, String name) {
        long ziel = zahl(rohesZiel);
        if (ziel <= 0L) {
            return satz(SpendenSatz.TEAM_ZIEL, grenzen());
        }
        Bundesprojektbuch.Neubescheid bescheid;
        try {
            bescheid = buch.neu(projekt, ziel, name, uhr.instant());
        } catch (RuntimeException fehler) {
            return gestoert("Neues Projekt", fehler);
        }
        String rein = Bundesprojektbuch.norm(projekt);
        return switch (bescheid) {
            case ANGELEGT -> {
                merkeSchluessel();
                protokoll.info(wer.getName() + " legt Bundesprojekt " + rein + " an (Ziel "
                        + ziel + " Mark).");
                sendeAllen(satz(SpendenSatz.ANSAGE_NEU, Einsatz.von("name", name.strip())
                        .mit("ziel", sprache.betrag(ziel))));
                tafel.run();
                yield satz(SpendenSatz.TEAM_NEU, Einsatz.von("projekt", rein)
                        .mit("name", name.strip()).mit("ziel", sprache.betrag(ziel)));
            }
            case SCHLUESSEL_UNGUELTIG -> satz(SpendenSatz.TEAM_SCHLUESSEL,
                    Einsatz.von("projekt", projekt));
            case SCHLUESSEL_VERGEBEN -> satz(SpendenSatz.TEAM_VERGEBEN,
                    Einsatz.von("projekt", rein));
            case NAME_UNGUELTIG -> satz(SpendenSatz.TEAM_NAME, Einsatz.von("hoechstens",
                    Bundesprojektbuch.NAME_HOECHSTENS));
            case ZIEL_AUSSERHALB -> satz(SpendenSatz.TEAM_ZIEL, grenzen());
            case ZU_VIELE -> satz(SpendenSatz.TEAM_ZU_VIELE, Einsatz.von("hoechstens",
                    buch.werte().hoechstensOffen()));
        };
    }

    /** Die Zielgrenzen - beide Zweige lauten gleich. */
    private Einsatz grenzen() {
        return Einsatz.von("von", sprache.betrag(buch.werte().zielVon()))
                .mit("bis", sprache.betrag(buch.werte().zielBis()));
    }

    List<Component> beschreibe(String projekt, String text) {
        try {
            if (!buch.beschreibe(projekt, text)) {
                return satz(SpendenSatz.UNBEKANNT, Einsatz.von("projekt", projekt));
            }
        } catch (RuntimeException fehler) {
            return gestoert("Beschreibung", fehler);
        }
        tafel.run();
        return satz(SpendenSatz.TEAM_BESCHRIEBEN, Einsatz.von("projekt",
                Bundesprojektbuch.norm(projekt)));
    }

    List<Component> schliessenFrage(String projekt) {
        try {
            Bundesprojekt p = buch.projekt(projekt).orElse(null);
            if (p == null) {
                return satz(SpendenSatz.UNBEKANNT, Einsatz.von("projekt", projekt));
            }
            if (!p.zustand().nimmtSpenden()) {
                return satz(SpendenSatz.TEAM_FALSCHER_ZUSTAND, Einsatz.von("name", p.name())
                        .mit("zustand", zustand(p)));
            }
            return satz(SpendenSatz.TEAM_SCHLIESSEN_FRAGE, Einsatz.von("name", p.name())
                    .mit("projekt", p.schluessel()).mit("spender", buch.spenderzahl(p.id()))
                    .mit("stand", sprache.betrag(p.stand())));
        } catch (RuntimeException fehler) {
            return gestoert("Schliessen", fehler);
        }
    }

    List<Component> schliesse(CommandSender wer, String projekt) {
        Bundesprojektbuch.Abschluss abschluss;
        try {
            abschluss = buch.schliesse(projekt, uhr.instant());
        } catch (Zug.Ungewiss fehler) {
            // Riegel, Erstattungen und erstattung_offen sind womoeglich festgeschrieben.
            // Gemeldet wird nur, was wirklich offen steht - quittiere meldet nie doppelt.
            protokolliereUngewiss("Schliessen von Bundesprojekt " + projekt + " durch "
                    + wer.getName() + " - steht in bundesprojekte (Zustand) und in buchungen"
                    + " (Grund SPENDE_ERSTATTET)", fehler);
            for (Player spieler : alle.get()) {
                meldeErstattungen(spieler);
            }
            tafel.run();
            return satz(SpendenSatz.TEAM_UNGEWISS, Einsatz.keine());
        } catch (RuntimeException fehler) {
            return gestoert("Schliessen", fehler);
        }
        if (abschluss.bescheid() == Bundesprojektbuch.Abschlussbescheid.UNBEKANNT) {
            return satz(SpendenSatz.UNBEKANNT, Einsatz.von("projekt", projekt));
        }
        Bundesprojekt p = abschluss.projekt().orElseThrow();
        if (abschluss.bescheid() == Bundesprojektbuch.Abschlussbescheid.FALSCHER_ZUSTAND) {
            return satz(SpendenSatz.TEAM_FALSCHER_ZUSTAND, Einsatz.von("name", p.name())
                    .mit("zustand", zustand(p)));
        }
        long summe = abschluss.erstattet().stream()
                .mapToLong(Bundesprojektablage.Spender::summe).sum();
        protokoll.info(wer.getName() + " schliesst Bundesprojekt " + p.schluessel() + " - "
                + summe + " Mark an " + abschluss.erstattet().size() + " Spender erstattet.");
        sendeAllen(satz(SpendenSatz.ANSAGE_GESCHLOSSEN, Einsatz.von("name", p.name())));
        for (Player spieler : alle.get()) {
            meldeErstattungen(spieler);
        }
        tafel.run();
        return satz(SpendenSatz.TEAM_GESCHLOSSEN, Einsatz.von("name", p.name())
                .mit("spender", abschluss.erstattet().size()).mit("stand", sprache.betrag(summe)));
    }

    List<Component> gebaut(CommandSender wer, String projekt) {
        Bundesprojektbuch.Abschluss abschluss;
        try {
            abschluss = buch.gebaut(projekt, uhr.instant());
        } catch (RuntimeException fehler) {
            return gestoert("Gebaut", fehler);
        }
        if (abschluss.bescheid() == Bundesprojektbuch.Abschlussbescheid.UNBEKANNT) {
            return satz(SpendenSatz.UNBEKANNT, Einsatz.von("projekt", projekt));
        }
        Bundesprojekt p = abschluss.projekt().orElseThrow();
        if (abschluss.bescheid() == Bundesprojektbuch.Abschlussbescheid.FALSCHER_ZUSTAND) {
            return satz(SpendenSatz.TEAM_FALSCHER_ZUSTAND, Einsatz.von("name", p.name())
                    .mit("zustand", zustand(p)));
        }
        protokoll.info(wer.getName() + " markiert Bundesprojekt " + p.schluessel()
                + " als gebaut.");
        sendeAllen(satz(SpendenSatz.ANSAGE_GEBAUT, Einsatz.von("name", p.name())));
        tafel.run();
        return satz(SpendenSatz.TEAM_GEBAUT, Einsatz.von("name", p.name()));
    }

    // --- Senden ---------------------------------------------------------------------------

    /** Ungewiss ist nicht gestoert: Es kann angekommen sein. Das Merkmal sagt, wo man nachsieht. */
    private void protokolliereUngewiss(String was, Zug.Ungewiss fehler) {
        protokoll.log(Level.WARNING, "Bundesprojekte: " + was + " - ungewiss, ob es"
                + " festgeschrieben ist (" + fehler.getClass().getSimpleName() + ")", fehler);
    }

    private List<Component> gestoert(String was, RuntimeException fehler) {
        protokoll.log(Level.WARNING, "Bundesprojekte: " + was + " gestoert - "
                + fehler.getClass().getSimpleName(), fehler);
        return satz(SpendenSatz.GESTOERT, Einsatz.keine());
    }

    private List<Component> satz(SpendenSatz satz, Einsatz werte) {
        return sprache.bau(satz, 1L, werte);
    }

    private void sendeAllen(List<Component> zeilen) {
        for (Player spieler : alle.get()) {
            sende(spieler, zeilen);
        }
    }

    /** Die EINE Sendestelle dieser Klasse. */
    private static void sende(Audience an, List<Component> zeilen) {
        zeilen.forEach(an::sendMessage);
    }

    private static int antworte(CommandContext<CommandSourceStack> z,
                                Supplier<List<Component>> was) {
        sende(z.getSource().getSender(), was.get());
        return Command.SINGLE_SUCCESS;
    }
}
