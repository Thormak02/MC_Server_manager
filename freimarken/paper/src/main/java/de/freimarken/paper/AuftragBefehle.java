package de.freimarken.paper;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.LiteralCommandNode;
import de.freimarken.kern.Auftrag;
import de.freimarken.kern.Auftragsbuch;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

/**
 * {@code /auftrag} - das Team-Werkzeug fuer Streit um Dienstauftraege [09.12.2026, A13/A14]:
 * {@code streitfaelle} listet, {@code entscheiden <nr> nehmer|geber|teilen <prozent>
 * [vermerk]} entscheidet, {@code entfernen <nr> <grund>} nimmt einen offenen Auftrag oder
 * einen angenommenen Dienst vom Brett [A21, A22]. Laut ortsmenues 3.10 bleibt das ein Befehl (kein Menue).
 *
 * <p>Die Rechtefrage steht an EINER Stelle ({@link #alsTeam}) vor dem Buch - jeder Zweig
 * geht hindurch.
 */
final class AuftragBefehle {

    /** Wer schlichten darf - das Team (plugin.yml, default op). */
    static final String RECHT = "freimarken.auftrag.schlichten";

    private final Supplier<Auftragsbuch> buch;
    private final Function<UUID, String> name;
    private final Sprache sprache;
    private final Logger protokoll;
    private final Auftragmenue.Bote bote;

    /**
     * @param buch das Auftragsbuch - beim Gebrauch gefragt (null: noch nicht gebaut)
     * @param name der Anzeigename je Kennung
     * @param bote der Satz an den anwesenden Geber beim Entfernen [A21]; {@code false}: nicht
     *     da, dann bleibt die Marke fuer den Beitritt
     */
    AuftragBefehle(Supplier<Auftragsbuch> buch, Function<UUID, String> name, Sprache sprache,
                   Logger protokoll, Auftragmenue.Bote bote) {
        if (buch == null || name == null || sprache == null || protokoll == null
                || bote == null) {
            throw new IllegalArgumentException("/auftrag braucht Buch, Namen, Sprache,"
                    + " Protokoll und Boten");
        }
        this.buch = buch;
        this.name = name;
        this.sprache = sprache;
        this.protokoll = protokoll;
        this.bote = bote;
    }

    LiteralCommandNode<CommandSourceStack> auftrag() {
        // requires nur fuer Vorschlaege und Tafel 31eh - die massgebliche Frage ist alsTeam.
        return Commands.literal("auftrag")
                .requires(quelle -> quelle.getSender().hasPermission(RECHT))
                .executes(z -> antworte(z, wer -> nutzung()))
                .then(Commands.literal("streitfaelle")
                        .executes(z -> antworte(z, wer -> streitfaelle())))
                .then(Commands.literal("entscheiden")
                        .executes(z -> antworte(z, wer -> nutzung()))
                        .then(Commands.argument("nr", LongArgumentType.longArg(1L))
                                .executes(z -> antworte(z, wer -> nutzung()))
                                .then(Commands.literal("nehmer")
                                        .executes(z -> entscheide(z, 100, ""))
                                        .then(Commands.argument("vermerk",
                                                        StringArgumentType.greedyString())
                                                .executes(z -> entscheide(z, 100,
                                                        StringArgumentType.getString(z,
                                                                "vermerk")))))
                                .then(Commands.literal("geber")
                                        .executes(z -> entscheide(z, 0, ""))
                                        .then(Commands.argument("vermerk",
                                                        StringArgumentType.greedyString())
                                                .executes(z -> entscheide(z, 0,
                                                        StringArgumentType.getString(z,
                                                                "vermerk")))))
                                .then(Commands.literal("teilen")
                                        .executes(z -> antworte(z, wer -> nutzung()))
                                        .then(Commands.argument("prozent",
                                                        IntegerArgumentType.integer(0, 100))
                                                .executes(z -> entscheide(z,
                                                        IntegerArgumentType.getInteger(z,
                                                                "prozent"), ""))
                                                .then(Commands.argument("vermerk",
                                                                StringArgumentType.greedyString())
                                                        .executes(z -> entscheide(z,
                                                                IntegerArgumentType.getInteger(
                                                                        z, "prozent"),
                                                                StringArgumentType.getString(z,
                                                                        "vermerk"))))))))
                // Jede Stufe mit eigenem .executes - sonst kommt Brigadiers englische
                // Fehlermeldung (Lehre literal-verdeckt-sein-argument) [A21].
                .then(Commands.literal("entfernen")
                        .executes(z -> antworte(z, wer -> nutzung()))
                        .then(Commands.argument("nr", LongArgumentType.longArg(1L))
                                .executes(z -> antworte(z, wer -> nutzung()))
                                .then(Commands.argument("grund",
                                                StringArgumentType.greedyString())
                                        .executes(z -> antworte(z, wer -> entferne(wer,
                                                LongArgumentType.getLong(z, "nr"),
                                                StringArgumentType.getString(z, "grund")))))))
                .build();
    }

    private int entscheide(CommandContext<CommandSourceStack> z, int prozent, String vermerk) {
        long nr = LongArgumentType.getLong(z, "nr");
        return antworte(z, wer -> entscheide(wer, nr, prozent, vermerk));
    }

    /** Spieler oder Konsole (Kennung {@code null}) - die Antwort geht an den Sender. */
    private int antworte(CommandContext<CommandSourceStack> z,
                         Function<UUID, List<Component>> tat) {
        var sender = z.getSource().getSender();
        UUID wer = sender instanceof Player spieler ? spieler.getUniqueId() : null;
        alsTeam(sender::hasPermission, wer, tat).forEach(sender::sendMessage);
        return Command.SINGLE_SUCCESS;
    }

    /**
     * DIE Rechtefrage - die eine Stelle vor dem Buch. Ohne {@link #RECHT} kommt die Absage,
     * und das Buch wird nicht gefragt.
     */
    List<Component> alsTeam(Predicate<String> darf, UUID wer,
                            Function<UUID, List<Component>> tat) {
        if (!darf.test(RECHT)) {
            return sprache.bau(AuftragSatz.SCHLICHTEN_KEIN_RECHT, 1L, Einsatz.keine());
        }
        return tat.apply(wer);
    }

    List<Component> nutzung() {
        List<Component> zeilen = new ArrayList<>(sprache.bau(AuftragSatz.SCHLICHTEN_NUTZUNG,
                1L, Einsatz.keine()));
        zeilen.addAll(sprache.bau(AuftragSatz.SCHLICHTEN_NUTZUNG_ENTFERNEN, 1L,
                Einsatz.keine()));
        return zeilen;
    }

    /** Die Streitfaelle, aelteste zuerst; je Fall eine Zeile mit dem Grund. */
    List<Component> streitfaelle() {
        Auftragsbuch b = buch.get();
        if (b == null) {
            return sprache.bau(AuftragSatz.SCHLICHTEN_GESTOERT, 1L, Einsatz.keine());
        }
        try {
            List<Auftrag> faelle = b.streitfaelle();
            if (faelle.isEmpty()) {
                return sprache.bau(AuftragSatz.SCHLICHTEN_LEER, 1L, Einsatz.keine());
            }
            List<Component> zeilen = new ArrayList<>();
            for (Auftrag a : faelle) {
                zeilen.addAll(sprache.bau(AuftragSatz.SCHLICHTEN_FALL, 1L,
                        Einsatz.von("nr", a.id()).mit("geber", name.apply(a.geber()))
                                .mit("nehmer", name.apply(a.nehmer()))
                                .mit("betrag", sprache.betrag(a.rest()))
                                .mit("grund", b.vermerk(a.id()))));
            }
            return zeilen;
        } catch (RuntimeException fehler) {
            protokoll.warning("/auftrag streitfaelle gestoert - "
                    + fehler.getClass().getSimpleName() + ": " + fehler.getMessage());
            return sprache.bau(AuftragSatz.SCHLICHTEN_GESTOERT, 1L, Einsatz.keine());
        }
    }

    /** Ein Streit wird entschieden; {@code prozent} geht an den Nehmer. */
    List<Component> entscheide(UUID wer, long nr, int prozent, String vermerk) {
        Auftragsbuch b = buch.get();
        if (b == null) {
            return sprache.bau(AuftragSatz.SCHLICHTEN_GESTOERT, 1L, Einsatz.keine());
        }
        Auftragsbuch.Ergebnis e;
        try {
            e = b.entscheide(wer, nr, prozent, vermerk);
        } catch (RuntimeException fehler) {
            protokoll.warning("/auftrag entscheiden " + nr + " von " + wer + " gestoert - "
                    + fehler.getClass().getSimpleName() + ": " + fehler.getMessage());
            return sprache.bau(AuftragSatz.SCHLICHTEN_GESTOERT, 1L, Einsatz.keine());
        }
        return switch (e.bescheid()) {
            case GUT -> {
                protokoll.info("Auftrag " + nr + " entschieden von " + wer + ": " + prozent
                        + "% an den Nehmer - " + e.betrag() + " an den Nehmer, " + e.zahl()
                        + " an den Geber");
                yield sprache.bau(AuftragSatz.SCHLICHTEN_ENTSCHIEDEN, 1L,
                        Einsatz.von("nr", nr).mit("nehmer", sprache.betrag(e.betrag()))
                                .mit("geber", sprache.betrag(e.zahl())));
            }
            case UNGEWISS -> {
                protokoll.warning("Auftrag " + nr + ": Entscheid ungewiss (von " + wer
                        + ") - vielleicht gebucht");
                yield sprache.bau(AuftragSatz.SCHLICHTEN_ENTSCHEIDEN_UNGEWISS, 1L,
                        Einsatz.von("nr", nr));
            }
            case UNBEKANNT -> sprache.bau(AuftragSatz.UNBEKANNT, 1L, Einsatz.keine());
            case SELBST -> sprache.bau(AuftragSatz.SCHLICHTEN_SELBST, 1L, Einsatz.keine());
            case UNGUELTIG -> sprache.bau(AuftragSatz.SCHLICHTEN_UNGUELTIG, 1L,
                    Einsatz.keine());
            default -> sprache.bau(AuftragSatz.SCHLICHTEN_KEIN_STREIT, 1L, Einsatz.keine());
        };
    }

    /**
     * Das Team nimmt einen offenen Auftrag oder angenommenen Dienst vom Brett [A21, A22]: der
     * offene Rest geht an den Geber (das Buch, dieselbe Schliessung wie zurueckziehen). Danach
     * EINE Protokollzeile mit Team und Grund (beim Dienst auch der Nehmer); ist der Geber da,
     * sein Satz und erst dann "gelesen" - sonst bleibt die Marke fuer den Beitritt. Ebenso,
     * mit eigenem Satz, der Nehmer. Aus jedem anderen Zustand der wahre Weg, nichts gebucht.
     */
    List<Component> entferne(UUID wer, long nr, String grund) {
        Auftragsbuch b = buch.get();
        if (b == null) {
            return sprache.bau(AuftragSatz.SCHLICHTEN_GESTOERT, 1L, Einsatz.keine());
        }
        Auftragsbuch.Ergebnis e;
        try {
            e = b.entferne(wer, nr, grund);
        } catch (RuntimeException fehler) {
            protokoll.warning("/auftrag entfernen " + nr + " von " + wer + " gestoert - "
                    + fehler.getClass().getSimpleName() + ": " + fehler.getMessage());
            return sprache.bau(AuftragSatz.SCHLICHTEN_GESTOERT, 1L, Einsatz.keine());
        }
        Einsatz zahl = Einsatz.von("nr", nr);
        return switch (e.bescheid()) {
            case GUT -> {
                Auftrag a = e.auftrag();
                String text = grund.trim();
                protokoll.info("Auftrag " + nr + " entfernt von " + (wer == null ? "Konsole"
                        : wer) + ": " + text + " - " + e.betrag() + " zurueck an " + a.geber()
                        + (a.nehmer() == null ? "" : " (Nehmer " + a.nehmer() + ")"));
                // Kam schon Ware, sagt ein eigener Satz, wohin sie ging; bei 0 kein Zusatz [A23].
                Einsatz anGeber = zahl.mit("grund", text).mit("betrag",
                        sprache.betrag(e.betrag()));
                boolean ware = a.geliefert() > 0;
                try {
                    if (bote.an(a.geber(), ware ? AuftragSatz.ENTFERNT_WARE : AuftragSatz.ENTFERNT,
                            ware ? anGeber.mit("stueck", a.geliefert()) : anGeber)) {
                        b.gelesen(nr, a.geber(), Auftrag.Zustand.ZURUECK);
                    }
                } catch (RuntimeException fehler) {
                    protokoll.warning("Auftrag " + nr + ": Satz an den Geber nicht zugestellt ("
                            + fehler.getClass().getSimpleName() + ") - er kommt beim"
                            + " Beitritt.");
                }
                if (a.nehmer() != null) {
                    an(b, nr, a.nehmer(), zahl.mit("grund", text));
                }
                yield sprache.bau(AuftragSatz.SCHLICHTEN_ENTFERNT, 1L,
                        zahl.mit("betrag", sprache.betrag(e.betrag())));
            }
            case UNGEWISS -> {
                protokoll.warning("Auftrag " + nr + ": Entfernen ungewiss (von " + (wer == null
                        ? "Konsole" : wer) + ", Grund: " + grund.trim()
                        + ") - vielleicht gebucht");
                yield sprache.bau(AuftragSatz.SCHLICHTEN_ENTFERNEN_UNGEWISS, 1L, zahl);
            }
            case UNBEKANNT -> sprache.bau(AuftragSatz.UNBEKANNT, 1L, Einsatz.keine());
            case UNGUELTIG -> sprache.bau(AuftragSatz.SCHLICHTEN_ENTFERNEN_UNGUELTIG, 1L,
                    Einsatz.keine());
            case VERALTET -> sprache.bau(AuftragSatz.SCHLICHTEN_ENTFERNEN_VERALTET, 1L, zahl);
            case SELBST -> sprache.bau(AuftragSatz.SCHLICHTEN_ENTFERNEN_SELBST, 1L, zahl);
            default -> {
                Auftrag.Zustand z = e.auftrag() == null ? null : e.auftrag().zustand();
                if (z == Auftrag.Zustand.STREIT) {
                    yield sprache.bau(AuftragSatz.SCHLICHTEN_ENTFERNEN_STREIT, 1L, zahl);
                }
                if (z == Auftrag.Zustand.FERTIG) {
                    yield sprache.bau(AuftragSatz.SCHLICHTEN_ENTFERNEN_ARBEITET, 1L, zahl);
                }
                yield sprache.bau(AuftragSatz.SCHLICHTEN_ENTFERNEN_ZU, 1L, zahl);
            }
        };
    }

    /**
     * Der Satz an den Nehmer eines entfernten Dienstes [A22] - eigener Versuch, damit ein
     * Wurf beim Geber ihn nicht verschluckt; "gelesen" erst nach dem Senden, sonst bleibt
     * seine Marke fuer den Beitritt.
     */
    private void an(Auftragsbuch b, long nr, UUID nehmer, Einsatz werte) {
        try {
            if (bote.an(nehmer, AuftragSatz.NEHMER_ENTFERNT, werte)) {
                b.nehmerGelesen(nr, nehmer, Auftrag.Zustand.ZURUECK);
            }
        } catch (RuntimeException fehler) {
            protokoll.warning("Auftrag " + nr + ": Satz an den Nehmer nicht zugestellt ("
                    + fehler.getClass().getSimpleName() + ") - er kommt beim Beitritt.");
        }
    }
}
