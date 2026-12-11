package de.freimarken.paper;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.mojang.brigadier.tree.LiteralCommandNode;
import de.freimarken.kern.Haus;
import de.freimarken.kern.Hausbuch;
import de.freimarken.kern.Haushinweis;
import de.freimarken.kern.Hausvertrag;
import de.freimarken.kern.Hauswerte;
import de.freimarken.kern.Reisekostenwerte;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

/**
 * {@code /haus} - die Hausmiete in Altfurt [08.12.2026, B2]. Der Hauptweg wird das
 * Tuerschild und der Hausverwalter (Ortsmenue {@code haus}, B2 Block 2); der Befehl ist der
 * Rueckfall und derselbe Weg, den die Knoepfe tippen.
 *
 * <p>{@code /haus [liste]} zeigt eigene Haeuser, Gaeste, Hausschuld und freie Haeuser;
 * {@code mieten <haus>} nennt Woche + Kaution und merkt den Preis, {@code mieten <haus>
 * bestaetigen} bucht GENAU den gemerkten Preis (sonst ein neues Angebot, nichts gebucht);
 * {@code zahlen} begleicht Hausschuld und gesperrte Haeuser; {@code kuendigen <haus>
 * [bestaetigen]} endet mit der bezahlten Woche; {@code gast <spieler>} und {@code gast
 * entferne <spieler>} verwalten die Gaeste des eigenen Hauses. Das Team raeumt mit
 * {@code raeumen <haus> <grund>} (Recht {@link #RECHT_RAEUMEN}). Gerechnet wird im
 * {@link Hausbuch}.
 */
final class HausBefehle {

    /** {@code /haus} - fuer jeden. */
    static final String RECHT = "freimarken.haus";
    /** {@code /haus raeumen} - nur das Team. */
    static final String RECHT_RAEUMEN = "freimarken.haus.raeumen";
    static final String ARGUMENT = "haus";
    static final String LISTE = "liste";
    static final String MIETEN = "mieten";
    static final String ZAHLEN = "zahlen";
    static final String KUENDIGEN = "kuendigen";
    static final String GAST = "gast";
    static final String ENTFERNE = "entferne";
    static final String RAEUMEN = "raeumen";
    static final String BESTAETIGEN = "bestaetigen";
    /** {@code /haus heim [<haus>]} [B7] - dieselbe Methode wie der Knopf [Heim]. */
    static final String HEIM = "heim";

    /** Die Wahl des Heimwegs [B7]: das Haus, oder die Absage mit ihren Werten. */
    record Heimwahl(Haus haus, Satz absage, Einsatz werte) {
    }

    /**
     * Was eine Tat dem Spieler sagt UND ob sie gelang [B21] - fuer den Klang am Hausmenue.
     * Nicht gelungen: jede Absage, eine neue Frage, ein neues Angebot und UNGEWISS (vielleicht
     * gebucht). Der Befehlsweg nimmt nur die Zeilen.
     *
     * <p>{@code unterwegs} [B24]: Die Tat ist angestossen, ihr Ausgang kommt spaeter (der
     * Heimweg nach dem Sprung) - jetzt KEIN Klang, keine Zeile.
     */
    record Antwort(List<Component> zeilen, boolean gelungen, boolean unterwegs) {
        Antwort(List<Component> zeilen, boolean gelungen) {
            this(zeilen, gelungen, false);
        }

        static Antwort nein(List<Component> zeilen) {
            return new Antwort(zeilen, false);
        }
    }

    /** Die Reise ist angestossen [B24]: der Bescheid kommt nach dem Sprung, jetzt still. */
    static final Antwort UNTERWEGS = new Antwort(List.of(), false, true);

    private final Hausbuch buch;
    private final Sprache sprache;
    private final Logger protokoll;
    /** Spielername auf Kennung - null, wenn der Server ihn nicht kennt. */
    private final Function<String, UUID> kennungVon;
    /** Kennung auf Spielername - null, wenn unbekannt. */
    private final Function<UUID, String> nameVon;
    /** Wer gerade da ist - null heisst abwesend. */
    private final Function<UUID, Player> anwesend;
    /** Das gemerkte Angebot je Spieler: {@code haus:preis}. */
    private final Map<UUID, String> angebote = new ConcurrentHashMap<>();
    /** Die gestellte Kuendigungsfrage je Spieler: {@code haus=mietbeginn}. */
    private final Map<UUID, String> kuendigungen = new ConcurrentHashMap<>();
    /** Die Reise fuer /haus heim [B7] - liest erst beim Aufruf; null bis gibHeimreise. */
    private Supplier<Reise> reise = () -> null;
    private Function<String, World> weltVon = name -> null;

    HausBefehle(Hausbuch buch, Sprache sprache, Logger protokoll,
                Function<String, UUID> kennungVon, Function<UUID, String> nameVon,
                Function<UUID, Player> anwesend) {
        if (buch == null || sprache == null || protokoll == null || kennungVon == null
                || nameVon == null || anwesend == null) {
            throw new IllegalArgumentException("/haus braucht Buch, Sprache, Protokoll und"
                    + " die Namensuche");
        }
        this.buch = buch;
        this.sprache = sprache;
        this.protokoll = protokoll;
        this.kennungVon = kennungVon;
        this.nameVon = nameVon;
        this.anwesend = anwesend;
    }

    Hausbuch buch() {
        return buch;
    }

    /** Reise und Welten fuer den Heimweg [B7] - einmal beim Start. */
    void gibHeimreise(Supplier<Reise> reise, Function<String, World> weltVon) {
        if (reise == null || weltVon == null) {
            throw new IllegalArgumentException("Der Heimweg braucht Reise und Welten");
        }
        this.reise = reise;
        this.weltVon = weltVon;
    }

    /** Der Baum - jedes Literal mit eigenem executes. */
    LiteralCommandNode<CommandSourceStack> haus() {
        return Commands.literal(ARGUMENT)
                .requires(quelle -> quelle.getSender().hasPermission(RECHT))
                .executes(z -> antworte(z, () -> liste(z.getSource().getExecutor())))
                .then(Commands.literal(LISTE)
                        .executes(z -> antworte(z, () -> liste(z.getSource().getExecutor()))))
                .then(Commands.literal(MIETEN)
                        .executes(z -> antworte(z, () -> liste(z.getSource().getExecutor())))
                        .then(Commands.argument("haus", StringArgumentType.word())
                                .suggests(this::hausVorschlag)
                                .executes(z -> antworte(z, () -> mieten(
                                        z.getSource().getExecutor(),
                                        StringArgumentType.getString(z, "haus"), false)))
                                .then(Commands.literal(BESTAETIGEN)
                                        .executes(z -> antworte(z, () -> mieten(
                                                z.getSource().getExecutor(),
                                                StringArgumentType.getString(z, "haus"),
                                                true))))))
                .then(Commands.literal(ZAHLEN)
                        .executes(z -> antworte(z, () -> zahlen(z.getSource().getExecutor()))))
                .then(Commands.literal(KUENDIGEN)
                        .executes(z -> antworte(z, () -> liste(z.getSource().getExecutor())))
                        .then(Commands.argument("haus", StringArgumentType.word())
                                .suggests(this::hausVorschlag)
                                .executes(z -> antworte(z, () -> kuendigen(
                                        z.getSource().getExecutor(),
                                        StringArgumentType.getString(z, "haus"), false)))
                                .then(Commands.literal(BESTAETIGEN)
                                        .executes(z -> antworte(z, () -> kuendigen(
                                                z.getSource().getExecutor(),
                                                StringArgumentType.getString(z, "haus"),
                                                true))))))
                .then(Commands.literal(GAST)
                        .executes(z -> antworte(z, () -> liste(z.getSource().getExecutor())))
                        .then(Commands.literal(ENTFERNE)
                                .executes(z -> antworte(z, () -> liste(
                                        z.getSource().getExecutor())))
                                .then(Commands.argument("spieler", StringArgumentType.word())
                                        .executes(z -> antworte(z, () -> gast(
                                                z.getSource().getExecutor(),
                                                StringArgumentType.getString(z, "spieler"),
                                                false)))))
                        .then(Commands.argument("spieler", StringArgumentType.word())
                                .executes(z -> antworte(z, () -> gast(
                                        z.getSource().getExecutor(),
                                        StringArgumentType.getString(z, "spieler"), true)))))
                .then(Commands.literal(HEIM)
                        .executes(z -> antworte(z, () -> heim(z.getSource().getExecutor(),
                                null)))
                        .then(Commands.argument("haus", StringArgumentType.word())
                                .suggests(this::hausVorschlag)
                                .executes(z -> antworte(z, () -> heim(
                                        z.getSource().getExecutor(),
                                        StringArgumentType.getString(z, "haus"))))))
                .then(Commands.literal(RAEUMEN)
                        .requires(quelle -> quelle.getSender().hasPermission(RECHT_RAEUMEN))
                        .executes(z -> antworte(z, () -> liste(z.getSource().getExecutor())))
                        .then(Commands.argument("haus", StringArgumentType.word())
                                .suggests(this::hausVorschlag)
                                // KEIN executes am Haus [B3]: der Grund ist Pflicht - der
                                // Mieter liest ihn in seiner Meldung, ein "-" sagt ihm nichts.
                                .then(Commands.argument("grund",
                                                StringArgumentType.greedyString())
                                        .executes(z -> antworte(z, () -> raeumen(
                                                StringArgumentType.getString(z, "haus"),
                                                StringArgumentType.getString(z, "grund")))))))
                .build();
    }

    private CompletableFuture<Suggestions> hausVorschlag(
            CommandContext<CommandSourceStack> z, SuggestionsBuilder bauer) {
        String anfang = bauer.getRemainingLowerCase();
        buch.verzeichnis().alle().stream().map(Haus::schluessel)
                .filter(s -> s.startsWith(anfang)).forEach(bauer::suggest);
        return bauer.buildFuture();
    }

    // --- Die Zweige ----------------------------------------------------------------------

    /** {@code /haus}: eigene Haeuser, Gaeste, Schuld und die freien Haeuser. */
    List<Component> liste(Entity wer) {
        if (!(wer instanceof Player spieler)) {
            return sprache.bau(HausSatz.KONSOLE, 1L, Einsatz.keine());
        }
        try {
            UUID id = spieler.getUniqueId();
            List<Hausvertrag> eigene = buch.vertraege(id);
            Map<String, String> gaeste = new java.util.LinkedHashMap<>();
            for (Hausvertrag v : eigene) {
                gaeste.put(v.haus(), namen(buch.gaeste(v.haus())));
            }
            List<Haus> frei = new ArrayList<>();
            for (Haus h : buch.verzeichnis().alle()) {
                if (buch.vertrag(h.schluessel()) == null) {
                    frei.add(h);
                }
            }
            return listeZeilen(sprache, eigene, gaeste, buch.schuld(id), frei, buch.werte(),
                    buch.verzeichnis()::mitSchluessel);
        } catch (RuntimeException fehler) {
            return stoerung("Liste", fehler);
        }
    }

    /** {@code /haus mieten <haus> [bestaetigen]}. */
    List<Component> mieten(Entity wer, String haus, boolean bestaetigt) {
        return mietenTat(wer, haus, bestaetigt).zeilen();
    }

    /** DAS Mieten mit dem Bescheid [B21]: gelungen nur, wenn gemietet ist. */
    Antwort mietenTat(Entity wer, String haus, boolean bestaetigt) {
        if (!(wer instanceof Player spieler)) {
            return Antwort.nein(sprache.bau(HausSatz.KONSOLE, 1L, Einsatz.keine()));
        }
        UUID id = spieler.getUniqueId();
        try {
            String name = haus.toLowerCase(Locale.ROOT);
            if (!bestaetigt) {
                return Antwort.nein(merke(spieler, name));
            }
            String gemerkt = angebote.get(id);
            long preis = -1L;
            if (gemerkt != null && gemerkt.startsWith(name + ":")) {
                preis = Long.parseLong(gemerkt.substring(name.length() + 1));
            }
            if (preis < 0L) {
                return Antwort.nein(merke(spieler, name));
            }
            Hausbuch.Ergebnis e = buch.miete(id, name, preis);
            // Das Angebot geht erst NACH den Riegeln weg: Gebucht (oder vielleicht gebucht)
            // verbraucht es, ein neuer Preis ersetzt es, eine Absage (zu wenig Geld ...)
            // laesst es stehen - der Spieler muss nicht neu fragen.
            switch (e.bescheid()) {
                case GUT, UNGEWISS -> angebote.remove(id, gemerkt);
                case NEUES_ANGEBOT -> angebote.put(id, name + ":" + e.betrag());
                default -> { }
            }
            return new Antwort(mietZeilen(sprache, e, anzeigename(name), buch.werte()),
                    e.bescheid() == Hausbuch.Bescheid.GUT);
        } catch (RuntimeException fehler) {
            return Antwort.nein(stoerung("Mieten", fehler));
        }
    }

    /** Nennt den Preis und merkt ihn - auch fuer die Bestaetigungsseite des Menues. */
    List<Component> merke(Player wer, String haus) {
        Hausbuch.Ergebnis e = buch.bieteMieten(wer.getUniqueId(), haus);
        if (e.bescheid() != Hausbuch.Bescheid.GUT) {
            angebote.remove(wer.getUniqueId());
            return mietZeilen(sprache, e, anzeigename(haus), buch.werte());
        }
        angebote.put(wer.getUniqueId(), haus + ":" + e.betrag());
        Haus h = buch.verzeichnis().mitSchluessel(haus);
        // Der Text nennt den Namen, der Schluessel steht NUR im Befehl zum Bestaetigen [B16].
        return sprache.bau(HausSatz.ANGEBOT, 1L, Einsatz.von("haus", haus)
                .mit("name", anzeigename(haus))
                .mit("stufe", h.stufe())
                .mit("miete", sprache.betrag(e.betrag() - e.kaution()))
                .mit("kaution", sprache.betrag(e.kaution()))
                .mit("betrag", sprache.betrag(e.betrag())));
    }

    /**
     * Der gemerkte Preis fuer dieses Haus [B5, Hausseiten] - {@code -1}, wenn keiner steht.
     * Die Bestaetigungsseite zeichnet nur ein GEMERKTES Angebot.
     */
    long gemerkt(UUID wer, String haus) {
        String g = angebote.get(wer);
        String name = haus.toLowerCase(Locale.ROOT);
        return g != null && g.startsWith(name + ":")
                ? Long.parseLong(g.substring(name.length() + 1)) : -1L;
    }

    /** Ob die Kuendigung dieses Hauses gefragt ist [B5, Hausseiten]. */
    boolean kuendigungGefragt(UUID wer, String haus) {
        String g = kuendigungen.get(wer);
        return g != null && g.startsWith(haus.toLowerCase(Locale.ROOT) + "=");
    }

    /** Der Name eines Spielers - {@code null}, wenn unbekannt [B5, Hausseiten]. */
    String spielername(UUID wer) {
        return nameVon.apply(wer);
    }

    /** {@code /haus zahlen}. */
    List<Component> zahlen(Entity wer) {
        return zahlenTat(wer).zeilen();
    }

    /** DAS Zahlen mit dem Bescheid [B21]: gelungen nur, wenn alles bezahlt ist. */
    Antwort zahlenTat(Entity wer) {
        if (!(wer instanceof Player spieler)) {
            return Antwort.nein(sprache.bau(HausSatz.KONSOLE, 1L, Einsatz.keine()));
        }
        try {
            Hausbuch.Ergebnis e = buch.zahle(spieler.getUniqueId());
            return new Antwort(zahlZeilen(sprache, e), e.bescheid() == Hausbuch.Bescheid.GUT);
        } catch (RuntimeException fehler) {
            return Antwort.nein(stoerung("Zahlen", fehler));
        }
    }

    /** {@code /haus kuendigen <haus> [bestaetigen]}. */
    List<Component> kuendigen(Entity wer, String haus, boolean bestaetigt) {
        return kuendigenTat(wer, haus, bestaetigt).zeilen();
    }

    /** DAS Kuendigen mit dem Bescheid [B21]: gelungen nur, wenn gekuendigt ist. */
    Antwort kuendigenTat(Entity wer, String haus, boolean bestaetigt) {
        if (!(wer instanceof Player spieler)) {
            return Antwort.nein(sprache.bau(HausSatz.KONSOLE, 1L, Einsatz.keine()));
        }
        try {
            UUID id = spieler.getUniqueId();
            String name = haus.toLowerCase(Locale.ROOT);
            // Bestaetigt wird nur die GESTELLTE Frage: Haus und Mietbeginn. Ohne Merker, mit
            // anderem Haus oder einem neuen Vertrag im selben Haus: neu fragen.
            String gemerkt = bestaetigt ? kuendigungen.remove(id) : null;
            Instant gefragt = null;
            if (gemerkt != null && gemerkt.startsWith(name + "=")) {
                gefragt = Instant.parse(gemerkt.substring(name.length() + 1));
            }
            Hausbuch.Ergebnis e;
            boolean vollzogen = false;
            if (gefragt != null) {
                e = buch.kuendige(id, name, gefragt);
                vollzogen = e.bescheid() != Hausbuch.Bescheid.NEUES_ANGEBOT;
                if (!vollzogen) {
                    e = buch.bieteKuendigen(id, name);
                }
            } else {
                e = buch.bieteKuendigen(id, name);
            }
            if (!vollzogen && e.bescheid() == Hausbuch.Bescheid.GUT) {
                kuendigungen.put(id, name + "=" + e.vertrag().gemietetAm());
            }
            return new Antwort(kuendigZeilen(sprache, e, name, anzeigename(name), vollzogen),
                    vollzogen && e.bescheid() == Hausbuch.Bescheid.GUT);
        } catch (RuntimeException fehler) {
            return Antwort.nein(stoerung("Kuendigen", fehler));
        }
    }

    /** {@code /haus gast [entferne] <spieler>} - am eigenen Haus; bei mehreren: Absage. */
    List<Component> gast(Entity wer, String name, boolean dazu) {
        if (!(wer instanceof Player spieler)) {
            return sprache.bau(HausSatz.KONSOLE, 1L, Einsatz.keine());
        }
        try {
            UUID id = spieler.getUniqueId();
            List<Hausvertrag> eigene = buch.vertraege(id);
            if (eigene.isEmpty()) {
                return sprache.bau(HausSatz.KEIN_HAUS, 1L, Einsatz.keine());
            }
            if (eigene.size() > 1) {
                return sprache.bau(HausSatz.MEHRERE, 1L, Einsatz.von("liste",
                        String.join(", ", eigene.stream().map(Hausvertrag::haus).toList())));
            }
            return gast(spieler, eigene.get(0).haus(), name, dazu);
        } catch (RuntimeException fehler) {
            return stoerung("Gast", fehler);
        }
    }

    /**
     * DIE Gast-Tat [B19] - fuer {@code /haus gast} (bei genau einem Haus) UND die Knoepfe
     * der Gaeste-Seite (Einladen ueber das Eingabefenster, Ausladen je Kopf), immer mit
     * IHREM Haus. Ob er dort Mieter ist, fragt das Hausbuch beim Schreiben.
     */
    List<Component> gast(Entity wer, String haus, String name, boolean dazu) {
        return gastTat(wer, haus, name, dazu).zeilen();
    }

    /** DIE Gast-Tat mit dem Bescheid [B21]: gelungen nur, wenn eingetragen/ausgetragen. */
    Antwort gastTat(Entity wer, String haus, String name, boolean dazu) {
        return gastTat(wer, haus, name, dazu, false);
    }

    /**
     * DIE Gast-Tat [B23]. {@code ausFenster}: die Antwort kommt aus dem Eingabefenster -
     * dann sagen VERALTET und UNGEWISS ihre Fenstersaetze ohne Befehlsverweis
     * ({@link #gastFensterZeilen}), sonst alles wie in {@link #gastZeilen}.
     */
    Antwort gastTat(Entity wer, String haus, String name, boolean dazu, boolean ausFenster) {
        if (!(wer instanceof Player spieler)) {
            return Antwort.nein(sprache.bau(HausSatz.KONSOLE, 1L, Einsatz.keine()));
        }
        try {
            UUID gast = kennungVon.apply(name);
            if (gast == null) {
                return Antwort.nein(sprache.bau(HausSatz.GAST_UNBEKANNT, 1L,
                        Einsatz.von("name", name)));
            }
            UUID id = spieler.getUniqueId();
            Hausbuch.Ergebnis e = dazu ? buch.ladeEin(id, haus, gast)
                    : buch.entferneGast(id, haus, gast);
            return new Antwort(ausFenster
                    ? gastFensterZeilen(sprache, e, anzeigename(haus), name, dazu)
                    : gastZeilen(sprache, e, anzeigename(haus), name, dazu),
                    e.bescheid() == Hausbuch.Bescheid.GUT);
        } catch (RuntimeException fehler) {
            return Antwort.nein(stoerung("Gast", fehler));
        }
    }

    /**
     * Das Namensschild [B7] - aus dem Eingabefenster am Hausmenue. {@code gefragt} ist der
     * Mietbeginn beim Oeffnen des Fensters; das Hausbuch prueft Zeichen und Laenge noch
     * einmal und zieht das Weltschild nach.
     */
    List<Component> beschrifte(Player wer, String haus, String text, Instant gefragt) {
        return beschrifteTat(wer, haus, text, gefragt).zeilen();
    }

    /** DAS Namensschild mit dem Bescheid [B21]: gelungen nur, wenn gespeichert. */
    Antwort beschrifteTat(Player wer, String haus, String text, Instant gefragt) {
        return beschrifteTat(wer, haus, text, gefragt, false);
    }

    /**
     * DIE Tat des Namensschilds [B22]. {@code ausFenster}: die Antwort kommt aus dem
     * Eingabefenster - dann sagt VERALTET (neuer Vertrag oder beim Speichern geaendert)
     * {@link HausSatz#SCHILD_VERALTET} ohne Befehlsverweis, denn der Weg zurueck ist das
     * Tuerschild. Sonst bleibt alles wie in {@link #schildZeilen}. Steht das Haus nicht
     * (mehr) im Verzeichnis, wird nichts beschriftet [B26]: der Satz {@link #hausWeg} [B27] -
     * der Vertrag allein genuegt nicht.
     */
    Antwort beschrifteTat(Player wer, String haus, String text, Instant gefragt,
                          boolean ausFenster) {
        try {
            if (buch.verzeichnis().mitSchluessel(haus.toLowerCase(Locale.ROOT)) == null) {
                return Antwort.nein(hausWeg(sprache, haus));
            }
            Hausbuch.Ergebnis e = buch.beschrifte(wer.getUniqueId(), haus, text, gefragt);
            if (ausFenster && e.bescheid() == Hausbuch.Bescheid.VERALTET) {
                return Antwort.nein(sprache.bau(HausSatz.SCHILD_VERALTET, 1L,
                        Einsatz.von("haus", anzeigename(haus))));
            }
            return new Antwort(schildZeilen(sprache, e, anzeigename(haus), text,
                    buch.werte().namensschildLaenge()), e.bescheid() == Hausbuch.Bescheid.GUT);
        } catch (RuntimeException fehler) {
            return Antwort.nein(stoerung("Namensschild", fehler));
        }
    }

    /**
     * DER Heimweg [B7] - fuer {@code /haus heim [<haus>]} UND den Knopf [Heim] im
     * Hausmenue. Die Riegel stehen VOR der Reise ({@link #waehleHeim}); bezahlt wird wie ein
     * Heimatpunkt (reisekosten.heim). Die Steuerschuld sperrt nicht - Reisen bleiben erlaubt.
     * Die Reise meldet selbst; zurueck kommen nur Absagen.
     */
    List<Component> heim(Entity wer, String haus) {
        return heimTat(wer, haus).zeilen();
    }

    /** DER Heimweg ohne Rueckruf - fuer den Befehlsweg, der nie klingt. */
    Antwort heimTat(Entity wer, String haus) {
        return heimTat(wer, haus, Reise.NACHHER_NICHTS);
    }

    /**
     * DER Heimweg mit dem Bescheid [B21, B24]: Absagen VOR der Reise kommen sofort; ist die
     * Reise angestossen, kommt {@link #UNTERWEGS} (jetzt still), und {@code nachher} erfaehrt
     * den Ausgang des Sprungs von der Reise - nur dort klingt das Hausmenue erfolg. Was die
     * Reise vorher absagt (Wartezeit, Zutritt, Geld, Hindernis), sagt sie selbst - ohne Klang.
     */
    Antwort heimTat(Entity wer, String haus, Consumer<Boolean> nachher) {
        if (!(wer instanceof Player spieler)) {
            return Antwort.nein(sprache.bau(HausSatz.KONSOLE, 1L, Einsatz.keine()));
        }
        try {
            Heimwahl wahl = waehleHeim(buch.vertraege(spieler.getUniqueId()), haus,
                    buch.verzeichnis()::mitSchluessel);
            if (wahl.absage() != null) {
                return Antwort.nein(sprache.bau(wahl.absage(), 1L, wahl.werte()));
            }
            Haus h = wahl.haus();
            Reise r = reise.get();
            World welt = weltVon.apply(h.welt());
            if (r == null || welt == null) {
                protokoll.warning("Hausmiete: /haus heim ohne Reise oder Welt '" + h.welt()
                        + "' (" + h.schluessel() + ")");
                return Antwort.nein(sprache.bau(HausSatz.STOERUNG, 1L, Einsatz.keine()));
            }
            r.fuehre(spieler, new Location(welt, h.heim().x() + 0.5, h.heim().y(),
                            h.heim().z() + 0.5, h.heimBlick(), 0F), h.anzeigename(), null,
                    List.of(new Reise.Zahler(spieler, Reisekostenwerte.Weg.HEIM)), nachher);
            return UNTERWEGS;
        } catch (RuntimeException fehler) {
            return Antwort.nein(stoerung("Heim", fehler));
        }
    }

    /**
     * Wohin der Heimweg fuehrt - rein, ohne Server. Ohne Haus: Absage; ohne Angabe bei
     * mehreren Haeusern: Absage mit Liste; ein fremdes oder unbekanntes Haus (Gaeste): kein
     * Vertrag; gesperrt (Miete offen): Absage; ohne heim in der config: kein Heimpunkt.
     */
    static Heimwahl waehleHeim(List<Hausvertrag> eigene, String haus,
                               Function<String, Haus> haeuser) {
        if (eigene.isEmpty()) {
            return new Heimwahl(null, HausSatz.HEIM_KEIN_HAUS, Einsatz.keine());
        }
        Hausvertrag v = null;
        if (haus == null) {
            if (eigene.size() > 1) {
                return new Heimwahl(null, HausSatz.HEIM_MEHRERE, Einsatz.von("liste",
                        String.join(", ", eigene.stream().map(Hausvertrag::haus).toList())));
            }
            v = eigene.get(0);
        } else {
            String name = haus.toLowerCase(Locale.ROOT);
            for (Hausvertrag e : eigene) {
                if (e.haus().equals(name)) {
                    v = e;
                }
            }
            if (v == null) {
                return new Heimwahl(null, HausSatz.KEIN_VERTRAG,
                        Einsatz.von("haus", anzeigename(haeuser, name)));
            }
        }
        if (v.gesperrt()) {
            return new Heimwahl(null, HausSatz.HEIM_GESPERRT,
                    Einsatz.von("haus", anzeigename(haeuser, v.haus())));
        }
        Haus h = haeuser.apply(v.haus());
        if (h == null || h.heim() == null) {
            return new Heimwahl(null, HausSatz.HEIM_KEIN_PUNKT,
                    Einsatz.von("haus", anzeigename(haeuser, v.haus())));
        }
        return new Heimwahl(h, null, null);
    }

    /** {@code /haus raeumen <haus> [grund]} - das Team; der Mieter erfaehrt es, wenn er da ist. */
    List<Component> raeumen(String haus, String grund) {
        try {
            String name = haus.toLowerCase(Locale.ROOT);
            Hausbuch.Ergebnis e = buch.raeume(name, grund);
            if (e.bescheid() == Hausbuch.Bescheid.GUT) {
                protokoll.info("Hausmiete: Haus " + name + " vom Team geraeumt (" + grund
                        + "), Mieter " + e.vertrag().mieter() + ", Hausschuld " + e.betrag()
                        + ", Kaution verfallen " + e.kaution() + ".");
                Player da = anwesend.apply(e.vertrag().mieter());
                if (da != null && da.isOnline()) {
                    // Eigener Faenger [B8]: Die Raeumung STEHT - ein Fehler beim Melden darf
                    // dem Team keine Stoerung anzeigen; der Hinweis kommt dann beim Beitritt.
                    try {
                        sende(da, sprache.bau(HausSatz.MELDUNG_RAEUMUNG_TEAM, 1L,
                                Einsatz.von("haus", anzeigename(name)).mit("grund", grund)));
                        // Gelesen NACH dem Senden: kein zweites Mal beim Beitritt.
                        buch.vermerkeHinweis(e.vertrag().mieter(), name,
                                Haushinweis.Art.RAEUMUNG);
                    } catch (RuntimeException fehler) {
                        protokoll.log(Level.WARNING, "Hausmiete: Raeumungsmeldung nicht"
                                + " moeglich (" + fehler.getClass().getSimpleName() + ")", fehler);
                    }
                }
            }
            return raeumZeilen(sprache, e, anzeigename(name));
        } catch (RuntimeException fehler) {
            return stoerung("Raeumen", fehler);
        }
    }

    /** Ein Posten des Wochenlaufs an den Mieter, wenn er da ist - Abwesende sehen /haus. */
    void melde(Hausbuch.Posten p) {
        try {
            if (p.vertrag() == null) {
                return;
            }
            List<Component> zeilen = meldung(sprache, p, anzeigename(p.vertrag().haus()));
            if (zeilen.isEmpty()) {
                return;
            }
            Player da = anwesend.apply(p.vertrag().mieter());
            if (da != null && da.isOnline()) {
                sende(da, zeilen);
                // Gelesen NACH dem Senden [B8]: Der Hausbuch-Hinweis zu diesem Ereignis ist
                // damit zugestellt - kein zweites Mal beim Beitritt.
                Haushinweis.Art art = Hausbuch.hinweisArt(p);
                if (art != null) {
                    buch.vermerkeHinweis(p.vertrag().mieter(), p.vertrag().haus(), art);
                }
            }
        } catch (RuntimeException fehler) {
            protokoll.log(Level.WARNING, "Hausmiete: Meldung nicht moeglich ("
                    + fehler.getClass().getSimpleName() + ")", fehler);
        }
    }

    /**
     * Beim Gehen [B12, last-4]: Angebot und Kuendigungsfrage vergessen - sonst wuechsen die
     * Merker mit jedem, der fragt und nie bestaetigt. Ein Wiederkommer fragt neu.
     */
    void vergiss(UUID wer) {
        if (wer != null) {
            angebote.remove(wer);
            kuendigungen.remove(wer);
        }
    }

    /**
     * Die Beitrittshinweise [09.12.2026, B8]: lesen, senden, DANN als gelesen vermerken.
     * Scheitert etwas, bleibt der Hinweis ungelesen und kommt beim naechsten Beitritt wieder;
     * der Beitritt haengt nie daran (der Fehler steht mit seinem Typ im Protokoll).
     *
     * <p>Danach [B37] die Schildhinweise ({@link #schildHinweisZeilen}) - aus dem Zustand
     * gerechnet und darum ohne Vermerk: Sie kommen bei jedem Beitritt, bis das Schild neu
     * gesetzt ist.
     */
    void liefereHinweise(Player spieler) {
        if (spieler == null) {
            return;
        }
        try {
            List<Haushinweis> warten = buch.hinweise(spieler.getUniqueId());
            List<Component> zeilen = new ArrayList<>();
            List<Long> ids = new ArrayList<>();
            for (Haushinweis h : warten) {
                zeilen.addAll(hinweisZeilen(sprache, h, anzeigename(h.haus())));
                ids.add(h.id());
            }
            zeilen.addAll(schildHinweise(spieler.getUniqueId()));
            if (zeilen.isEmpty()) {
                return;
            }
            sende(spieler, zeilen);
            if (!ids.isEmpty()) {
                buch.vermerkeHinweise(spieler.getUniqueId(), ids);
            }
        } catch (RuntimeException fehler) {
            protokoll.log(Level.WARNING, "Hausmiete: Beitrittshinweis nicht zugestellt ("
                    + fehler.getClass().getSimpleName() + ") - er kommt beim naechsten"
                    + " Beitritt wieder.", fehler);
        }
    }

    /** Der Anzeigename eines Hauses - der Schluessel, wenn es nicht (mehr) im Verzeichnis steht. */
    private String anzeigename(String schluessel) {
        return anzeigename(buch.verzeichnis()::mitSchluessel, schluessel);
    }

    /**
     * Der Name zum Schluessel [B14, wirtschaft.md 9.12.]: Spielersaetze nennen den
     * Anzeigenamen aus {@link Haus#anzeigename()} [B17], ein unbekannter Schluessel bleibt
     * er selbst. Den Schluessel zeigen nur
     * Befehlsargumente (Angebot, Kuendigungsfrage, freie Haeuser) - neben dem Namen [B16].
     */
    static String anzeigename(Function<String, Haus> haeuser, String schluessel) {
        Haus h = schluessel == null ? null : haeuser.apply(schluessel);
        return h == null ? schluessel : h.anzeigename();
    }

    /**
     * DER Satz fuer ein Haus, das es nicht mehr gibt [B27]: aus dem Verzeichnis gefallen,
     * waehrend der Spieler im Menue oder im Eingabefenster war. Die EINE Stelle, die ihn
     * waehlt (Fenster-Rueckweg der Hausseiten, Verzeichnis-Riegel des Namensschilds); ein
     * Tippfehler im Befehl bleibt der Satz fuer ein unbekanntes Haus.
     */
    static List<Component> hausWeg(Sprache sprache, String haus) {
        return sprache.bau(HausSatz.HAUS_WEG, 1L, Einsatz.von("haus", haus));
    }

    /**
     * Die Schildhinweise eines Spielers [B37] - ein eigener Faenger: Stoert die Ablage beim
     * Lesen der Vertraege, kommen die gespeicherten Hinweise trotzdem an (der Schildhinweis
     * kommt beim naechsten Beitritt, er ist aus dem Zustand gerechnet).
     */
    private List<Component> schildHinweise(UUID spieler) {
        try {
            return schildHinweisZeilen(sprache, buch.vertraege(spieler),
                    buch.verzeichnis()::mitSchluessel);
        } catch (RuntimeException fehler) {
            protokoll.warning("Hausmiete: Schildhinweis nicht gerechnet ("
                    + fehler.getClass().getSimpleName() + ") - er kommt beim naechsten"
                    + " Beitritt wieder.");
            return List.of();
        }
    }

    /**
     * Die Schildhinweise beim Beitritt [11.12.2026, B37]: je Vertrag, fuer den
     * {@link #schildNeuSetzen} gilt, EIN Satz {@link HausSatz#HINWEIS_SCHILD} mit dem
     * Anzeigenamen. Ein leeres Schild sagt nichts.
     */
    static List<Component> schildHinweisZeilen(Sprache sprache, List<Hausvertrag> vertraege,
                                               Function<String, Haus> haeuser) {
        List<Component> zeilen = new ArrayList<>();
        for (Hausvertrag v : vertraege) {
            if (schildNeuSetzen(haeuser.apply(v.haus()), v)) {
                zeilen.addAll(sprache.bau(HausSatz.HINWEIS_SCHILD, 1L,
                        Einsatz.von("haus", anzeigename(haeuser, v.haus()))));
            }
        }
        return zeilen;
    }

    /**
     * DIE Frage hinter Beitrittshinweis und Knopf Namensschild [B37]: Das gespeicherte Schild
     * zeigt nichts ({@link Hausbuch#schildNeuSetzen}), UND es gibt ein Weltschild, an dem
     * darum der Hausname steht - das Haus steht im Verzeichnis und hat einen Schildpunkt.
     * Ohne Haus gaebe es keinen Knopf zum Neusetzen (die Hausseite ist weg), ohne Schildpunkt
     * kein Schild; der Satz waere dann eine Dauermeldung ohne Ausweg.
     */
    static boolean schildNeuSetzen(Haus h, Hausvertrag v) {
        return h != null && h.schild() != null && v != null
                && Hausbuch.schildNeuSetzen(v.schildtext());
    }

    /** Der Satz zu einem Hinweis; {@code haus} ist der Anzeigename. */
    static List<Component> hinweisZeilen(Sprache sprache, Haushinweis h, String haus) {
        HausSatz satz = switch (h.art()) {
            case SPERRE -> HausSatz.HINWEIS_SPERRE;
            case RAEUMUNG -> HausSatz.HINWEIS_RAEUMUNG;
            case ENDE -> HausSatz.HINWEIS_ENDE;
            case RUECKBAU -> HausSatz.HINWEIS_RUECKBAU;
        };
        return sprache.bau(satz, 1L, Einsatz.von("haus", haus));
    }

    /**
     * Rueckbau fertig [09.12.2026, B13] - Antwort als ZUSTAND: der Hinweis liegt IMMER. Ist
     * der Mieter da, liest er die Zeile jetzt, und der Hinweis wird danach als gelesen
     * vermerkt (kein Doppel beim naechsten Beitritt). Nur im Hauptfaden rufen - der
     * Rueckbau-Takt ist einer (runTaskTimer).
     *
     * @param anwesend der Mieter, wenn er online ist - sonst null
     */
    void rueckbauFertig(UUID mieter, String haus, Player anwesend) {
        buch.merkeRueckbau(mieter, haus);
        if (anwesend == null) {
            return;
        }
        sende(anwesend, sprache.bau(HausSatz.RUECKBAU_FERTIG, 1L,
                Einsatz.von("haus", anzeigename(haus))));
        buch.vermerkeHinweis(mieter, haus, Haushinweis.Art.RUECKBAU);
    }

    private String namen(List<UUID> wer) {
        List<String> n = new ArrayList<>();
        for (UUID id : wer) {
            String name = nameVon.apply(id);
            n.add(name == null ? id.toString().substring(0, 8) : name);
        }
        return String.join(", ", n);
    }

    private List<Component> stoerung(String was, RuntimeException fehler) {
        protokoll.log(Level.WARNING, "Hausmiete: " + was + " gescheitert ("
                + fehler.getClass().getSimpleName() + ")", fehler);
        return sprache.bau(HausSatz.STOERUNG, 1L, Einsatz.keine());
    }

    // --- Die Naht: Zeilen ohne Player und ohne Bukkit ----------------------------------

    static List<Component> listeZeilen(Sprache sprache, List<Hausvertrag> eigene,
                                       Map<String, String> gaeste, long schuld, List<Haus> frei,
                                       Hauswerte werte, Function<String, Haus> haeuser) {
        List<Component> zeilen = new ArrayList<>(
                sprache.bau(HausSatz.KOPF, 1L, Einsatz.keine()));
        DateTimeFormatter tag = sprache.muster(HausSatz.TAG_MUSTER);
        if (eigene.isEmpty()) {
            zeilen.addAll(sprache.bau(HausSatz.KEINS, 1L, Einsatz.keine()));
        }
        for (Hausvertrag v : eigene) {
            Haus h = haeuser.apply(v.haus());
            String name = anzeigename(haeuser, v.haus());
            if (v.gesperrt()) {
                zeilen.addAll(sprache.bau(HausSatz.EIGEN_GESPERRT, 1L,
                        Einsatz.von("haus", name).mit("schuld", sprache.betrag(v.schuld()))));
            } else if (v.gekuendigt()) {
                zeilen.addAll(sprache.bau(HausSatz.EIGEN_GEKUENDIGT, 1L,
                        Einsatz.von("haus", name).mit("tag", tag.format(v.bezahltBis()))));
            } else {
                zeilen.addAll(sprache.bau(HausSatz.EIGEN, 1L, Einsatz.von("haus", name)
                        .mit("stufe", h == null ? "-" : h.stufe())
                        .mit("miete", sprache.betrag(v.miete()))
                        .mit("tag", tag.format(v.bezahltBis()))));
            }
            String g = gaeste.getOrDefault(v.haus(), "");
            if (!g.isEmpty()) {
                zeilen.addAll(sprache.bau(HausSatz.GAESTE, 1L, Einsatz.von("liste", g)));
            }
        }
        if (schuld > 0L) {
            zeilen.addAll(sprache.bau(HausSatz.SCHULD, 1L,
                    Einsatz.von("schuld", sprache.betrag(schuld))));
        }
        if (!werte.an()) {
            zeilen.addAll(sprache.bau(HausSatz.AUS, 1L, Einsatz.keine()));
            return zeilen;
        }
        zeilen.addAll(sprache.bau(HausSatz.FREI_KOPF, 1L, Einsatz.keine()));
        int gezeigt = 0;
        for (Haus h : frei) {
            Long miete = werte.stufen().get(h.stufe());
            if (miete == null) {
                continue;
            }
            // Name zum Lesen, Schluessel zum Tippen bei /haus mieten [B16].
            zeilen.addAll(sprache.bau(HausSatz.FREI, 1L, Einsatz.von("haus", h.schluessel())
                    .mit("name", anzeigename(haeuser, h.schluessel()))
                    .mit("stufe", h.stufe()).mit("miete", sprache.betrag(miete))));
            gezeigt++;
        }
        if (gezeigt == 0) {
            zeilen.addAll(sprache.bau(HausSatz.FREI_KEINS, 1L, Einsatz.keine()));
        }
        return zeilen;
    }

    static List<Component> mietZeilen(Sprache sprache, Hausbuch.Ergebnis e, String haus,
                                      Hauswerte werte) {
        return switch (e.bescheid()) {
            case GUT -> sprache.bau(HausSatz.GEMIETET, 1L, Einsatz.von("haus", haus)
                    .mit("betrag", sprache.betrag(e.betrag()))
                    .mit("tag", sprache.muster(HausSatz.TAG_MUSTER)
                            .format(e.vertrag().bezahltBis())));
            case AUS -> sprache.bau(HausSatz.AUS, 1L, Einsatz.keine());
            case UNBEKANNTES_HAUS -> sprache.bau(HausSatz.UNBEKANNT, 1L,
                    Einsatz.von("haus", haus));
            case STEUERSCHULD -> Steuerwache.kaufZeilen(sprache);
            case BELEGT -> sprache.bau(HausSatz.BELEGT, 1L, Einsatz.von("haus", haus));
            case WIRD_GERAEUMT -> sprache.bau(HausSatz.MIETEN_GERAEUMT, 1L,
                    Einsatz.von("haus", haus));
            case HOECHSTZAHL -> sprache.bau(HausSatz.HOECHSTZAHL, 1L,
                    Einsatz.von("anzahl", werte.hoechstensJeSpieler()));
            case GESPERRT -> sprache.bau(HausSatz.GESPERRT_MIETEN, 1L,
                    Einsatz.von("schuld", sprache.betrag(e.betrag())));
            case ZU_WENIG_GELD -> sprache.bau(HausSatz.ZU_WENIG, 1L,
                    Einsatz.von("betrag", sprache.betrag(e.betrag())));
            case NEUES_ANGEBOT -> sprache.bau(HausSatz.NEUES_ANGEBOT, 1L,
                    Einsatz.von("betrag", sprache.betrag(e.betrag())));
            case UNGEWISS -> sprache.bau(HausSatz.UNGEWISS, 1L, Einsatz.keine());
            default -> sprache.bau(HausSatz.VERALTET, 1L, Einsatz.keine());
        };
    }

    static List<Component> zahlZeilen(Sprache sprache, Hausbuch.Ergebnis e) {
        return switch (e.bescheid()) {
            case NICHTS_OFFEN -> sprache.bau(HausSatz.ZAHLEN_NICHTS, 1L, Einsatz.keine());
            case GUT -> sprache.bau(HausSatz.ZAHLEN_BEZAHLT, 1L,
                    Einsatz.von("betrag", sprache.betrag(e.betrag())));
            case TEILWEISE -> sprache.bau(HausSatz.ZAHLEN_REST, 1L,
                    Einsatz.von("betrag", sprache.betrag(e.betrag()))
                            .mit("rest", sprache.betrag(e.rest())));
            case ZU_WENIG_GELD -> sprache.bau(HausSatz.ZAHLEN_LEER, 1L,
                    Einsatz.von("rest", sprache.betrag(e.rest())));
            default -> sprache.bau(HausSatz.UNGEWISS, 1L, Einsatz.keine());
        };
    }

    /**
     * {@code haus} ist der Schluessel - nur fuer den Befehl in der Rueckfrage; {@code name}
     * der Anzeigename fuer alle Texte, auch den der Rueckfrage [B14, B16].
     */
    static List<Component> kuendigZeilen(Sprache sprache, Hausbuch.Ergebnis e, String haus,
                                         String name, boolean bestaetigt) {
        return switch (e.bescheid()) {
            case GUT -> bestaetigt
                    ? sprache.bau(HausSatz.GEKUENDIGT, 1L, Einsatz.von("haus", name)
                            .mit("tag", sprache.muster(HausSatz.TAG_MUSTER)
                                    .format(e.vertrag().bezahltBis())))
                    : sprache.bau(HausSatz.KUENDIGEN_FRAGE, 1L, Einsatz.von("haus", haus)
                            .mit("name", name)
                            .mit("tag", sprache.muster(HausSatz.TAG_MUSTER)
                                    .format(e.vertrag().bezahltBis()))
                            .mit("kaution", sprache.betrag(e.kaution())));
            case KEIN_VERTRAG -> sprache.bau(HausSatz.KEIN_VERTRAG, 1L,
                    Einsatz.von("haus", name));
            case SCHON_GEKUENDIGT -> sprache.bau(HausSatz.SCHON_GEKUENDIGT, 1L,
                    Einsatz.von("haus", name));
            case GESPERRT -> sprache.bau(HausSatz.KUENDIGEN_GESPERRT, 1L,
                    Einsatz.von("haus", name).mit("schuld", sprache.betrag(e.betrag())));
            default -> sprache.bau(HausSatz.VERALTET, 1L, Einsatz.keine());
        };
    }

    static List<Component> gastZeilen(Sprache sprache, Hausbuch.Ergebnis e, String haus,
                                      String name, boolean dazu) {
        return switch (e.bescheid()) {
            case GUT -> sprache.bau(dazu ? HausSatz.GAST_DAZU : HausSatz.GAST_WEG, 1L,
                    Einsatz.von("haus", haus).mit("name", name));
            case SCHON_GAST -> sprache.bau(HausSatz.GAST_SCHON, 1L, Einsatz.von("name", name));
            case KEIN_GAST -> sprache.bau(HausSatz.GAST_KEINER, 1L, Einsatz.von("name", name));
            case SELBST -> sprache.bau(HausSatz.GAST_SELBST, 1L, Einsatz.keine());
            case HOECHSTZAHL -> sprache.bau(HausSatz.GAST_DECKEL, 1L,
                    Einsatz.von("anzahl", e.betrag()));
            case GESPERRT -> sprache.bau(HausSatz.GAST_GESPERRT, 1L,
                    Einsatz.von("schuld", sprache.betrag(e.betrag())));
            case KEIN_VERTRAG -> sprache.bau(HausSatz.KEIN_HAUS, 1L, Einsatz.keine());
            // Die Ablage warf beim Schreiben [B25]: vielleicht eingetragen - nachsehen.
            case UNGEWISS -> sprache.bau(HausSatz.UNGEWISS, 1L, Einsatz.keine());
            default -> sprache.bau(HausSatz.VERALTET, 1L, Einsatz.keine());
        };
    }

    /**
     * Die Zeilen der Gast-Tat aus dem Eingabefenster [B23]: VERALTET (Wettlauf nach der
     * Vorpruefung) sagt GAST_VERALTET, UNGEWISS den eigenen Satz - beide ohne /haus, denn
     * der Weg zurueck ist das Tuerschild. Alles andere wie {@link #gastZeilen}.
     */
    static List<Component> gastFensterZeilen(Sprache sprache, Hausbuch.Ergebnis e,
                                             String haus, String name, boolean dazu) {
        return switch (e.bescheid()) {
            case VERALTET -> sprache.bau(HausSatz.GAST_VERALTET, 1L, Einsatz.von("haus", haus));
            case UNGEWISS -> sprache.bau(HausSatz.GAST_UNGEWISS, 1L, Einsatz.keine());
            default -> gastZeilen(sprache, e, haus, name, dazu);
        };
    }

    static List<Component> schildZeilen(Sprache sprache, Hausbuch.Ergebnis e, String haus,
                                        String text, int laenge) {
        return switch (e.bescheid()) {
            case GUT -> sprache.bau(HausSatz.SCHILD_GESETZT, 1L, Einsatz.von("haus", haus)
                    .mit("text", text));
            case FALSCHER_TEXT -> sprache.bau(HausSatz.SCHILD_UNBRAUCHBAR, 1L,
                    Einsatz.von("laenge", laenge));
            case KEIN_VERTRAG -> sprache.bau(HausSatz.KEIN_VERTRAG, 1L,
                    Einsatz.von("haus", haus));
            default -> sprache.bau(HausSatz.VERALTET, 1L, Einsatz.keine());
        };
    }

    static List<Component> raeumZeilen(Sprache sprache, Hausbuch.Ergebnis e, String haus) {
        return switch (e.bescheid()) {
            case GUT -> sprache.bau(HausSatz.GERAEUMT_TEAM, 1L, Einsatz.von("haus", haus)
                    .mit("schuld", sprache.betrag(e.betrag())));
            case KEIN_VERTRAG -> sprache.bau(HausSatz.RAEUMEN_FREI, 1L,
                    Einsatz.von("haus", haus));
            case UNGEWISS -> sprache.bau(HausSatz.UNGEWISS, 1L, Einsatz.keine());
            default -> sprache.bau(HausSatz.VERALTET, 1L, Einsatz.keine());
        };
    }

    /**
     * Was der Mieter zu einem Posten des Wochenlaufs liest - leer, wenn nichts. {@code haus}
     * ist der Anzeigename [9.12.: Hausmeldungen nennen ihn].
     */
    static List<Component> meldung(Sprache sprache, Hausbuch.Posten p, String haus) {
        return switch (p.ausgang()) {
            case GESPERRT -> {
                List<Component> zeilen = new ArrayList<>(sprache.bau(HausSatz.MELDUNG_GESPERRT,
                        1L, Einsatz.von("haus", haus).mit("schuld", sprache.betrag(p.betrag()))));
                // Steuerschuld sperrte das Weiterzahlen [Merge 3, wie Bankfach F4]: sag warum.
                if (Hausbuch.GRUND_STEUERSCHULD.equals(p.grund())) {
                    zeilen.addAll(Steuerwache.mieteZeilen(sprache));
                }
                yield zeilen;
            }
            case GERAEUMT -> sprache.bau(HausSatz.MELDUNG_GERAEUMT, 1L,
                    Einsatz.von("haus", haus).mit("schuld", sprache.betrag(p.betrag())));
            case BEENDET -> sprache.bau(HausSatz.MELDUNG_BEENDET, 1L,
                    Einsatz.von("haus", haus).mit("kaution", sprache.betrag(p.betrag())));
            default -> List.of();
        };
    }

    /** Die Sendestelle der Meldungen. */
    private static void sende(Player an, List<Component> zeilen) {
        zeilen.forEach(an::sendMessage);
    }

    /** Die Sendestelle der Befehle. */
    private static int antworte(CommandContext<CommandSourceStack> z,
                                Supplier<List<Component>> was) {
        was.get().forEach(z.getSource().getSender()::sendMessage);
        return Command.SINGLE_SUCCESS;
    }
}
