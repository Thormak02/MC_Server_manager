package de.freimarken.paper;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.LiteralCommandNode;
import de.freimarken.kern.Gravurbuch;
import de.freimarken.kern.Schmiedebuch;
import de.freimarken.kern.Schmiedewerte;
import de.freimarken.kern.Verzierungsbuch;
import de.freimarken.kern.Gravurwerte;
import de.freimarken.kern.Werkzeugart;
import de.freimarken.kern.Werkzeugbuch;
import de.freimarken.kern.Werkzeugwerte;
import de.freimarken.kern.Verzierungswerte;
import de.freimarken.kern.Zug;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.persistence.PersistentDataType;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ArmorMeta;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.Repairable;
import org.bukkit.inventory.meta.trim.ArmorTrim;
import org.bukkit.inventory.meta.trim.TrimMaterial;
import org.bukkit.inventory.meta.trim.TrimPattern;

/**
 * Der Schmied in Altfurt [07.12.2026, C2]: die Theke (ein echter Amboss im Schmiedehof) und
 * {@code /schmied reparieren|zaehler [bestaetigen]}.
 *
 * <p><b>Der Klick</b> auf die Theke: {@link EventPriority#LOWEST}, und das Ereignis wird fuer
 * BEIDE Haende ABGEBROCHEN, bevor irgendetwas anderes gefragt wird - wie beim Spendenstock.
 * Der Amboss oeffnet sich fuer niemanden. Geantwortet wird nur der Haupthand: die Chatkarte
 * mit dem Preis fuer den Gegenstand in der Hand. Die Karte IST das Angebot - ihre Knoepfe
 * fuehren gleich {@code bestaetigen} aus, zum genannten Preis.
 *
 * <p><b>Der Preis ist gebunden</b> wie bei {@code /warp kaufen}: Erst nennt {@code /schmied
 * reparieren} das Angebot und merkt es sich je Spieler und Tat, dann bezahlt {@code
 * bestaetigen} genau das. Ohne Angebot nennt {@code bestaetigen} erst eines - zweimal
 * bestaetigt bezahlt so nie etwas Ungesehenes. Liegt beim Bestaetigen ein anderer
 * Gegenstand in der Hand (oder kostet er jetzt anderes), wird nichts gebucht
 * ({@link Schmiedebuch}).
 *
 * <p><b>Nur an der Theke</b>, nicht ueberall: Der Schmied ist ein ORT. Ueberall bezahlbare
 * Reparatur machte den Schmiedehof zur Kulisse, und die Werkstatt-Sperren waeren mit einem
 * Befehl umgangen, den man vom Bauplatz aus tippt. Der Radius ({@code schmied.radius}) gilt
 * beim Angebot UND beim Bestaetigen.
 *
 * <p><b>Verzierungen</b> [07.12.2026, E4]: {@code /schmied muster [liste]}, {@code muster
 * freischalten <muster> [bestaetigen]}, {@code verzieren <muster> <material> [bestaetigen]}
 * und {@code verzieren entfernen [bestaetigen]} - die Regel steht in {@link
 * Verzierungsbuch}. Ein Mitgliedsmuster fragt die {@link Mitgliedsfrage} ueber die Naht,
 * beim Angebot UND beim Bestaetigen. Ob Muster und Material im Spiel existieren, fragt erst
 * die Naht (Registry) - der Leser kennt nur die Form.
 *
 * <p><b>Gravur</b> [07.12.2026, E5]: {@code /schmied gravur <farbe> <text...>} mit
 * "bestaetigen" als letztem Wort und {@code gravur entfernen [bestaetigen]} - die Regel steht
 * in {@link Gravurbuch}. Der Text wird nie als MiniMessage gelesen und in einer Absage nie
 * zurueckgespiegelt.
 *
 * <p><b>Ungewiss</b>: Riss die Verbindung beim Abbuchen, nimmt der Schmied den Spieler
 * {@link #UNGEWISS_SPERRE_MS} lang nicht an - ein zweiter Versuch koennte doppelt zahlen.
 */
final class SchmiedBefehle implements Listener {

    /** {@code /schmied} - fuer jeden. */
    static final String RECHT = "freimarken.schmied";
    static final String BESTAETIGEN = "bestaetigen";
    /**
     * Die Marke der Spezialwerkzeuge (Teil 4) - der normale Reparaturweg weist sie ab, bis
     * ihr eigener Weg steht.
     */
    static final NamespacedKey WERKZEUGMARKE = new NamespacedKey("freimarken", "werkzeug");
    /**
     * Die Marke einer Gravur [E5] - der Wert ist die Kennung dessen, der gravieren liess. Die
     * Werkstattwache liest sie: Ein graviertes Stueck benennt der Amboss nicht um.
     */
    static final NamespacedKey GRAVURMARKE = new NamespacedKey("freimarken", "gravur");
    /**
     * So lange nimmt der Schmied nach einer ungewissen Zahlung keinen Auftrag des Spielers an
     * - ein zweiter Versuch gleich danach koennte doppelt zahlen.
     */
    static final long UNGEWISS_SPERRE_MS = 60_000L;

    /** Wo ein Spieler steht - die Naht gibt es herein, die Rechnung bleibt hier. */
    record Ort(World welt, double x, double y, double z) {
    }

    /** Die Naht zu Bukkit - was ohne Server nicht zu lesen oder zu setzen ist. */
    interface Naht {

        /** Der Gegenstand in der Haupthand. */
        Schmiedebuch.Stueck lies(Player wer);

        Ort ort(Player wer);

        /** Setzt den Schaden des Gegenstands in der Haupthand auf 0. */
        void repariere(Player wer);

        /** Setzt den "Zu teuer"-Zaehler des Gegenstands in der Haupthand auf 0. */
        void setzeZaehlerZurueck(Player wer);

        /** Die Ruestung in der Haupthand, wie die Verzierung sie sieht. */
        Verzierungsbuch.Stueck liesZier(Player wer);

        /** Ob es Muster und Material im Spiel gibt. */
        boolean kennt(String muster, String material);

        /** Wie viele schlichte Stuecke dieses Gegenstands der Spieler bei sich hat. */
        int vorrat(Player wer, String gegenstand);

        /** Nimmt GENAU ein Stueck des Materials und verziert die Ruestung in der Haupthand. */
        void verziere(Player wer, String muster, String material, String gegenstand);

        /** Nimmt die Verzierung der Ruestung in der Haupthand ab. */
        void entziere(Player wer);

        /** Ob der Spieler Mitglied ist - {@link Mitgliedsfrage}. */
        boolean mitglied(Player wer);

        /** Der Gegenstand in der Haupthand, wie die Gravur ihn sieht [E5]. */
        Gravurbuch.Stueck liesGravur(Player wer);

        /**
         * Graviert den Gegenstand in der Haupthand: eigener Name, EINE Zeile Beschreibung,
         * die Gravurmarke mit der Kennung {@code von}.
         */
        void graviere(Player wer, Component name, Component zeile, UUID von);

        /** Nimmt Name, Beschreibung und Gravurmarke wieder ab. */
        void entgraviere(Player wer);

        /** Der Erfolgsklang nach einer Buchung [07.12.2026, O1] - in Proben still. */
        default void erfolg(Player wer) {
        }

        /** Die Werkzeugmarke des Gegenstands in der Haupthand als Text - oder null [J5a]. */
        default String marke(Player wer) {
            return null;
        }

        /** Nimmt den Gegenstand aus der Haupthand - nur wenn er DIESE Marke traegt [J5a]. */
        default void entferneHand(Player wer, String marke) {
        }

        /** Ob im Rucksack ein Platz frei ist [J5a] - Platz vor Geld. */
        default boolean platz(Player wer) {
            return true;
        }

        /**
         * Gibt ein Spezialwerkzeug [J5a]: Gegenstand {@code aussehen}, Name, eine Zeile,
         * die Marke. Was nicht passt, faellt vor die Fuesse.
         */
        default void gib(Player wer, String marke, String aussehen, String name, String text) {
        }
    }

    private final Schmiedebuch buch;
    private final Verzierungsbuch zier;
    private final Gravurbuch gravur;
    private final LongSupplier uhr;
    private final World welt;
    private final Jagdliste.Knopf theke;
    private final Naht naht;
    private final Sprache sprache;
    private final Logger protokoll;

    /** Das zuletzt genannte Angebot je Spieler und Tat - erst es macht "bestaetigen" gueltig. */
    private final Map<String, Schmiedebuch.Angebot> angebote = new ConcurrentHashMap<>();
    /** Das zuletzt genannte Verzierangebot je Spieler und Tat. */
    private final Map<String, Verzierungsbuch.Angebot> zierAngebote = new ConcurrentHashMap<>();
    /** Das zuletzt genannte Freischaltangebot je Spieler und Muster. */
    private final Map<String, Verzierungsbuch.Freiangebot> freiAngebote =
            new ConcurrentHashMap<>();
    /** Das zuletzt genannte Gravurangebot je Spieler und Tat. */
    private final Map<String, Gravurbuch.Angebot> gravurAngebote = new ConcurrentHashMap<>();
    /**
     * Bis wann ein Spieler nach einer ungewissen Zahlung warten muss (Millisekunden der Uhr).
     * Bewusst NICHT in {@link #vergiss}: Ausloggen oder Weggehen hebt die Sperre nicht auf.
     */
    private final Map<UUID, Long> ungewissBis = new ConcurrentHashMap<>();
    /**
     * Die Schmied-Figuren [07.12.2026, O1] - der Radius gilt auch um sie, und jede repariert
     * nur ihre Gruppe ({@link Schmiedarten}). Nachgefragt, weil {@code /freimarken figuren
     * neu} die Liste austauscht.
     */
    private volatile Supplier<List<Figurenliste.Figur>> figuren = List::of;
    private volatile Schmiedarten arten = Schmiedarten.vorgabe();
    private volatile java.util.function.Function<String, World> weltVon = name -> null;
    /** Die Spezialwerkzeuge [08.12.2026, E3, J5a] - {@code null}: gibt es nicht. */
    private volatile Werkzeugbuch werkzeuge;
    /** Das zuletzt genannte Werkzeugangebot je Spieler, Tat und Art. */
    private final Map<String, Werkzeugbuch.Angebot> werkzeugAngebote =
            new ConcurrentHashMap<>();
    /** Das Schildwappen [A18] - {@code null}: kein Knopf beim Ruestungsschmied. */
    private volatile Wappenschild wappenschild;
    private volatile Wappenschild.Naht wappenNaht;

    /**
     * @param welt  die Welt der Theke - darf {@code null} sein, dann gibt es keinen Schmied
     * @param theke die Theke - darf {@code null} sein, dann gibt es keinen Schmied
     */
    SchmiedBefehle(Schmiedebuch buch, Verzierungsbuch zier, Gravurbuch gravur, World welt,
                   Jagdliste.Knopf theke, Naht naht, Sprache sprache, Logger protokoll,
                   LongSupplier uhr) {
        if (buch == null || zier == null || gravur == null || naht == null || sprache == null
                || protokoll == null || uhr == null) {
            throw new IllegalArgumentException("Der Schmied braucht Buch, Verzierung, Gravur,"
                    + " Naht, Sprache, Protokoll und Uhr");
        }
        this.buch = buch;
        this.zier = zier;
        this.gravur = gravur;
        this.uhr = uhr;
        this.welt = welt;
        this.theke = theke;
        this.naht = naht;
        this.sprache = sprache;
        this.protokoll = protokoll;
    }

    /** Die Schmied-Figuren und ihre Gruppen [07.12.2026, O1]. */
    void setzeFiguren(Supplier<List<Figurenliste.Figur>> quelle, Schmiedarten gruppen,
                      java.util.function.Function<String, World> welten) {
        this.weltVon = welten == null ? name -> null : welten;
        this.figuren = quelle == null ? List::of : quelle;
        this.arten = gruppen == null ? Schmiedarten.vorgabe() : gruppen;
    }

    /** Die Spezialwerkzeuge [08.12.2026, E3, J5a]. */
    void setzeWerkzeuge(Werkzeugbuch buch) {
        this.werkzeuge = buch;
    }

    /** Das Schildwappen beim Ruestungsschmied [09.12.2026, A18] - ohne es kein Knopf. */
    void gibWappenschild(Wappenschild schild, Wappenschild.Naht schildnaht) {
        this.wappenschild = schild;
        this.wappenNaht = schildnaht;
    }

    /** Nur die Schmiede unter den Figuren. */
    private List<Figurenliste.Figur> schmiede() {
        List<Figurenliste.Figur> alle = figuren.get();
        return alle == null ? List.of() : alle.stream()
                .filter(f -> f.schmiedgruppe() != null).toList();
    }

    /** Ob eine Figur hoechstens {@code radius} Bloecke von diesem Ort steht. */
    static boolean beiFigur(Ort ort, Figurenliste.Figur figur, World figurwelt, int radius) {
        if (ort == null || figurwelt == null || !figurwelt.equals(ort.welt())) {
            return false;
        }
        double dx = ort.x() - (figur.x() + 0.5);
        double dy = ort.y() - figur.y();
        double dz = ort.z() - (figur.z() + 0.5);
        return dx * dx + dy * dy + dz * dz <= (double) radius * radius;
    }

    /**
     * Wer dieses Stueck reparieren darf - die EINE Regel fuer Menue und Befehl
     * [07.12.2026, O1]. An der Theke jeder; bei einer Figur nur ihre Gruppe.
     *
     * @return {@code null} = hier zustaendig; leer = niemand; sonst der Name des Schmieds,
     *         der es repariert
     */
    static String verweis(boolean anTheke, List<Figurenliste.Figur> nah,
                          List<Figurenliste.Figur> alle, Schmiedarten arten, String art) {
        if (anTheke || art == null) {
            return null;
        }
        String gruppe = arten.gruppeVon(art);
        if (gruppe == null) {
            return "";
        }
        for (Figurenliste.Figur f : nah) {
            if (gruppe.equals(f.schmiedgruppe())) {
                return null;
            }
        }
        for (Figurenliste.Figur f : alle) {
            if (gruppe.equals(f.schmiedgruppe())) {
                return f.name();
            }
        }
        return "";
    }

    private boolean anTheke(Ort ort, int radius) {
        return hatTheke() && ort != null && welt.equals(ort.welt())
                && Spendenhalle.imUmkreis(ort.x(), ort.y(), ort.z(), theke, radius);
    }

    private List<Figurenliste.Figur> nahe(Ort ort, int radius) {
        return schmiede().stream()
                .filter(f -> beiFigur(ort, f, weltVon.apply(f.welt()), radius)).toList();
    }

    /** Der Verweis fuer diesen Spieler und diese Art - {@code null}, wenn zustaendig. */
    private String verweisFuer(Player spieler, String art) {
        int radius = buch.werte().radius();
        Ort ort = naht.ort(spieler);
        return verweis(anTheke(ort, radius), nahe(ort, radius), schmiede(), arten, art);
    }

    private List<Component> verweisSatz(String art, String name) {
        return name.isEmpty() ? satz(SchmiedSatz.NIEMAND, Einsatz.von("art", art))
                : satz(SchmiedSatz.VERWEIS, Einsatz.von("art", art).mit("name", name));
    }

    /**
     * Der Riegel fuer das Menue einer Figur: Konsole, aus, zu weit, ungewiss - sonst
     * {@code null}. Derselbe wie beim Befehl.
     */
    List<Component> sperre(Entity wer) {
        return riegel(wer);
    }

    /**
     * Die Lage fuer das Schmiedmenue an dieser Figur [07.12.2026, O1]. Mit {@code merken}
     * IST sie das gebundene Angebot - die Bestaetigungsseite zeigt genau den Betrag, den
     * {@code bestaetigen} danach bezahlt.
     */
    Schmiedmenue.Lage lage(Player wer, Figurenliste.Figur figur, boolean merken) {
        String gruppe = figur.schmiedgruppe();
        pruefeHand(wer);
        Schmiedebuch.Stueck stueck = naht.lies(wer);
        if (stueck.art() == null) {
            return new Schmiedmenue.Lage(gruppe, figur.name(), stueck, null, null, null,
                    false, false, false, arten.liste(gruppe), wappenknopf(wer, gruppe));
        }
        // Ein Spezialwerkzeug gehoert dem Werkzeugschmied [J5a] - nach dem Gegenstand
        // (Papier) gehoerte es niemandem.
        String zustaendig = stueck.werkzeug() ? Schmiedmenue.WERKZEUGGRUPPE
                : arten.gruppeVon(stueck.art());
        String verweis = null;
        if (!java.util.Objects.equals(zustaendig, gruppe)) {
            verweis = stueck.werkzeug() ? nameDerGruppe(zustaendig)
                    : verweis(false, List.of(), schmiede(), arten, stueck.art());
            if (verweis == null) {
                verweis = "";
            }
        }
        Schmiedebuch.Ergebnis reparatur = buch.biete(Schmiedebuch.Tat.REPARATUR, stueck);
        Schmiedebuch.Ergebnis zaehler = buch.biete(Schmiedebuch.Tat.ZAEHLER, stueck);
        if (merken) {
            if (verweis == null) {
                merke(wer, Schmiedebuch.Tat.REPARATUR, stueck, reparatur);
            }
            merke(wer, Schmiedebuch.Tat.ZAEHLER, stueck, zaehler);
        }
        Gravurbuch.Stueck gs = naht.liesGravur(wer);
        boolean gravierbar = gs.art() != null && gs.hoechst() > 0 && !gs.leihgabe()
                && !gs.werkzeug();
        Verzierungsbuch.Stueck vs = naht.liesZier(wer);
        boolean verziert = vs.ruestung() && !vs.leihgabe() && vs.muster() != null;
        return new Schmiedmenue.Lage(gruppe, figur.name(), stueck, verweis, reparatur, zaehler,
                gravierbar, gs.graviert(), verziert, arten.liste(gruppe),
                wappenknopf(wer, gruppe));
    }

    // --- Das Schildwappen beim Ruestungsschmied [09.12.2026, A18] -------------------------

    /** Der Knopf Schildwappen - nur beim Ruestungsschmied und nur, wenn es gesetzt ist. */
    private Menuetafel.Eintrag wappenknopf(Player wer, String gruppe) {
        Wappenschild schild = wappenschild;
        Wappenschild.Naht n = wappenNaht;
        if (schild == null || n == null || !Wappenschild.GRUPPE.equals(gruppe)) {
            return null;
        }
        return schild.knopf(wer.getUniqueId(), n.lies(wer));
    }

    /**
     * Eine Seite des Schildwappens ({@link Wappenschild#istSeite}) - der Schild wird hier
     * FRISCH gelesen. {@code null}: die Antwort steht im Chat, das Menue ist zu. Den Riegel
     * ({@link #sperre}) fragt {@code Ortsmenues.zeige} vor JEDER Schmied-Seite, auch vor der
     * Ja-Seite und dem Ja-Klick; eine ungewisse Zahlung setzt hier die Wartesperre [A19].
     */
    Menuetafel wappenSeite(Player wer, Figurenliste.Figur figur, Schmiedmenue.Lage lage,
                           String seite) {
        Wappenschild schild = wappenschild;
        Wappenschild.Naht n = wappenNaht;
        if (schild == null || n == null || !Wappenschild.GRUPPE.equals(lage.gruppe())) {
            return Schmiedmenue.seite(lage, Schmiedmenue.START, sprache::betrag);
        }
        Menuetafel tafel = schild.seite(wer.getUniqueId(), figur.name(), seite, n.lies(wer),
                wappen -> {
                    n.trage(wer, wappen);
                    naht.erfolg(wer);
                },
                (satz, einsatz) -> sende(wer, sprache.bau(satz, 1L, einsatz)),
                (fehler, preis) -> ungewiss(wer, "Schildwappen zu " + preis + " Goldmark",
                        fehler),
                () -> Schmiedmenue.seite(lage, Schmiedmenue.START, sprache::betrag));
        if (tafel == null) {
            wer.closeInventory();
        }
        return tafel;
    }

    // --- Das Menue fuer Gravur und Verzierungen [07.12.2026, O1b] -------------------------

    /**
     * Was eine Bestaetigungsseite braucht: der Preis des eben GEMERKTEN Angebots, fertig
     * geschrieben - oder die Absage, wenn es kein Angebot gibt.
     */
    record Zusage(String preis, List<Component> absage) {
        boolean gut() {
            return absage == null;
        }
    }

    /**
     * Ein Angebot aus der Chatfassung als Zusage: Die biete-Methode merkt bei GUT und
     * vergisst sonst - nach dem Riegel ist das Merkfach also die Antwort. Der Riegel steht
     * davor, weil biete bei einem Riegel ein ALTES Angebot liegen liesse.
     */
    private Zusage zusage(Entity wer, Supplier<List<Component>> biete,
                          Supplier<String> gemerkt) {
        List<Component> riegel = riegel(wer);
        if (riegel != null) {
            return new Zusage("", riegel);
        }
        List<Component> zeilen = biete.get();
        String preis = gemerkt.get();
        return preis == null ? new Zusage("", zeilen) : new Zusage(preis, null);
    }

    Zusage zusageGravur(Player wer, String farbe, String text) {
        return zusage(wer, () -> bieteGravur(wer, farbe, text), () -> {
            Gravurbuch.Angebot a = gravurAngebote.get(wer.getUniqueId() + "/"
                    + Gravurbuch.Tat.GRAVIEREN);
            return a == null ? null : sprache.betrag(a.preis());
        });
    }

    Zusage zusageGravurWeg(Player wer) {
        return zusage(wer, () -> bieteGravurEntfernen(wer), () -> {
            Gravurbuch.Angebot a = gravurAngebote.get(wer.getUniqueId() + "/"
                    + Gravurbuch.Tat.ENTFERNEN);
            return a == null ? null : sprache.betrag(a.preis());
        });
    }

    Zusage zusageZier(Player wer, String muster, String material) {
        return zusage(wer, () -> bieteZier(wer, muster, material), () -> {
            Verzierungsbuch.Angebot a = zierAngebote.get(wer.getUniqueId() + "/"
                    + Verzierungsbuch.Tat.VERZIEREN);
            return a == null ? null : sprache.betrag(a.preis());
        });
    }

    Zusage zusageZierWeg(Player wer) {
        return zusage(wer, () -> bieteEntfernen(wer), () -> {
            Verzierungsbuch.Angebot a = zierAngebote.get(wer.getUniqueId() + "/"
                    + Verzierungsbuch.Tat.ENTFERNEN);
            return a == null ? null : sprache.betrag(a.preis());
        });
    }

    Zusage zusageFrei(Player wer, String muster) {
        return zusage(wer, () -> bieteFrei(wer, muster), () -> {
            Verzierungsbuch.Freiangebot a = freiAngebote.get(wer.getUniqueId() + "/" + muster);
            return a == null ? null : a.waehrung() == Verzierungswerte.Waehrung.GOLDMARK
                    ? sprache.goldmark(a.preis()) : sprache.betrag(a.preis());
        });
    }

    /** Die Gravurfarben der config.yml mit dem Preis des Gravierens in ihnen. */
    List<Schmiedmenue.Farbe> farben() {
        Gravurwerte w = gravur.werte();
        List<Schmiedmenue.Farbe> liste = new ArrayList<>();
        for (String farbe : w.farben().keySet()) {
            liste.add(new Schmiedmenue.Farbe(farbe, sprache.betrag(w.gravierPreis(farbe))));
        }
        return liste;
    }

    /** Die Texteingabe fuer den Gravurtext in dieser Farbe. */
    Texteingabe gravurEingabe(String farbe) {
        return gravurEingabe(gravur.werte(), farbe);
    }

    /**
     * Die Texteingabe der Gravur - Laenge und Zeichen aus derselben Regel wie der Befehl
     * ({@link Gravurbuch#pruefeText}); es gibt sie nur dort.
     */
    static Texteingabe gravurEingabe(Gravurwerte w, String farbe) {
        return new Texteingabe(SchmiedSatz.MENUE_GRAVUR_TITEL, SchmiedSatz.MENUE_GRAVUR_FELD,
                Einsatz.von("farbe", farbe).mit("laenge", w.hoechstlaenge()),
                w.hoechstlaenge(), text -> Gravurbuch.pruefeText(text, Integer.MAX_VALUE)
                        == Gravurbuch.Bescheid.GUT, "");
    }

    /** Der Knopf eines Musters - seine Vorlage, wenn es das Muster im Spiel gibt. */
    String vorlage(String muster) {
        String probe = zier.werte().materialien().keySet().stream().findFirst().orElse(null);
        return probe != null && naht.kennt(muster, probe)
                ? muster + "_armor_trim_smithing_template" : "paper";
    }

    /** Jedes Muster, wie dieser Spieler es sieht - dieselbe Einteilung wie /schmied muster. */
    List<Schmiedmenue.Muster> musterStand(Player wer) {
        Verzierungswerte w = zier.werte();
        boolean mitglied = naht.mitglied(wer);
        List<Schmiedmenue.Muster> liste = new ArrayList<>();
        for (Verzierungswerte.Muster m : w.muster().values()) {
            Schmiedmenue.Musterstand stand;
            String preis = "";
            if (m.nurMitglied()) {
                stand = mitglied ? Schmiedmenue.Musterstand.MITGLIED
                        : Schmiedmenue.Musterstand.GESPERRT;
            } else if (zier.istFrei(wer.getUniqueId(), m)) {
                stand = Schmiedmenue.Musterstand.FREI;
            } else {
                stand = Schmiedmenue.Musterstand.KAUFBAR;
                preis = m.waehrung() == Verzierungswerte.Waehrung.GOLDMARK
                        ? sprache.goldmark(m.preis()) : sprache.betrag(m.preis());
            }
            liste.add(new Schmiedmenue.Muster(m.name(), stand, preis, vorlage(m.name())));
        }
        return liste;
    }

    /** Jedes Material mit Aufpreis und dem, was der Spieler davon dabei hat. */
    List<Schmiedmenue.Material> materialStand(Player wer) {
        List<Schmiedmenue.Material> liste = new ArrayList<>();
        zier.werte().materialien().forEach((name, aufpreis) -> {
            String stoff = gegenstand(name);
            liste.add(new Schmiedmenue.Material(name, stoff, sprache.betrag(aufpreis),
                    naht.vorrat(wer, stoff)));
        });
        return liste;
    }

    /** Ob es eine Theke gibt - sonst wird der Klick nicht angemeldet. */
    boolean hatTheke() {
        return welt != null && theke != null;
    }

    /** {@code /schmied [reparieren|zaehler] [bestaetigen]}. */
    LiteralCommandNode<CommandSourceStack> schmied() {
        return Commands.literal("schmied")
                .requires(quelle -> quelle.getSender().hasPermission(RECHT))
                .executes(z -> antworte(z, this::preise))
                .then(Commands.literal("reparieren")
                        .executes(z -> antworte(z, () -> biete(z.getSource().getExecutor(),
                                Schmiedebuch.Tat.REPARATUR)))
                        .then(Commands.literal(BESTAETIGEN)
                                .executes(z -> antworte(z, () -> bezahle(
                                        z.getSource().getExecutor(),
                                        Schmiedebuch.Tat.REPARATUR)))))
                .then(Commands.literal("zaehler")
                        .executes(z -> antworte(z, () -> biete(z.getSource().getExecutor(),
                                Schmiedebuch.Tat.ZAEHLER)))
                        .then(Commands.literal(BESTAETIGEN)
                                .executes(z -> antworte(z, () -> bezahle(
                                        z.getSource().getExecutor(),
                                        Schmiedebuch.Tat.ZAEHLER)))))
                .then(Commands.literal("muster")
                        .executes(z -> antworte(z, () -> musterliste(
                                z.getSource().getExecutor())))
                        .then(Commands.literal("liste")
                                .executes(z -> antworte(z, () -> musterliste(
                                        z.getSource().getExecutor()))))
                        .then(Commands.literal("freischalten")
                                .executes(z -> antworte(z, () -> satz(SchmiedSatz.FREI_OHNE_NAME,
                                        Einsatz.keine())))
                                .then(Commands.argument("muster", StringArgumentType.word())
                                        .executes(z -> antworte(z, () -> bieteFrei(
                                                z.getSource().getExecutor(), wort(z, "muster"))))
                                        .then(Commands.literal(BESTAETIGEN)
                                                .executes(z -> antworte(z, () -> schalteFrei(
                                                        z.getSource().getExecutor(),
                                                        wort(z, "muster"))))))))
                .then(Commands.literal("verzieren")
                        .executes(z -> antworte(z, () -> satz(SchmiedSatz.VERZIEREN_HILFE,
                                Einsatz.keine())))
                        // Ein Literal neben dem Musterargument braucht sein eigenes executes.
                        .then(Commands.literal(Schmiedeliste.VERBOTENER_MUSTERNAME)
                                .executes(z -> antworte(z, () -> bieteEntfernen(
                                        z.getSource().getExecutor())))
                                .then(Commands.literal(BESTAETIGEN)
                                        .executes(z -> antworte(z, () -> entferne(
                                                z.getSource().getExecutor())))))
                        .then(Commands.argument("muster", StringArgumentType.word())
                                .executes(z -> antworte(z, () -> satz(SchmiedSatz.OHNE_MATERIAL,
                                        Einsatz.keine())))
                                .then(Commands.argument("material", StringArgumentType.word())
                                        .executes(z -> antworte(z, () -> bieteZier(
                                                z.getSource().getExecutor(), wort(z, "muster"),
                                                wort(z, "material"))))
                                        .then(Commands.literal(BESTAETIGEN)
                                                .executes(z -> antworte(z, () -> verziere(
                                                        z.getSource().getExecutor(),
                                                        wort(z, "muster"),
                                                        wort(z, "material"))))))))
                .then(Commands.literal("werkzeug")
                        .executes(z -> antworte(z, () -> werkzeugListe(
                                z.getSource().getExecutor())))
                        .then(Commands.literal("kaufen")
                                .executes(z -> antworte(z, () -> werkzeugListe(
                                        z.getSource().getExecutor())))
                                .then(Commands.argument("art", StringArgumentType.word())
                                        .suggests(this::werkzeugVorschlag)
                                        .executes(z -> antworte(z, () -> bieteWerkzeug(
                                                z.getSource().getExecutor(),
                                                Werkzeugbuch.Tat.KAUF, wort(z, "art"))))
                                        .then(Commands.literal(BESTAETIGEN)
                                                .executes(z -> antworte(z, () ->
                                                        bezahleWerkzeug(
                                                        z.getSource().getExecutor(),
                                                        Werkzeugbuch.Tat.KAUF,
                                                        wort(z, "art")))))))
                        .then(Commands.literal("ersatz")
                                .executes(z -> antworte(z, () -> werkzeugListe(
                                        z.getSource().getExecutor())))
                                .then(Commands.argument("art", StringArgumentType.word())
                                        .suggests(this::werkzeugVorschlag)
                                        .executes(z -> antworte(z, () -> bieteWerkzeug(
                                                z.getSource().getExecutor(),
                                                Werkzeugbuch.Tat.ERSATZ, wort(z, "art"))))
                                        .then(Commands.literal(BESTAETIGEN)
                                                .executes(z -> antworte(z, () ->
                                                        bezahleWerkzeug(
                                                        z.getSource().getExecutor(),
                                                        Werkzeugbuch.Tat.ERSATZ,
                                                        wort(z, "art")))))))
                        .then(Commands.literal("reparieren")
                                .executes(z -> antworte(z, () -> werkzeugListe(
                                        z.getSource().getExecutor())))
                                .then(Commands.argument("art", StringArgumentType.word())
                                        .suggests(this::werkzeugVorschlag)
                                        .executes(z -> antworte(z, () -> bieteWerkzeug(
                                                z.getSource().getExecutor(),
                                                Werkzeugbuch.Tat.REPARATUR, wort(z, "art"))))
                                        .then(Commands.literal(BESTAETIGEN)
                                                .executes(z -> antworte(z, () ->
                                                        bezahleWerkzeug(
                                                        z.getSource().getExecutor(),
                                                        Werkzeugbuch.Tat.REPARATUR,
                                                        wort(z, "art"))))))))
                .then(Commands.literal("gravur")
                        .executes(z -> antworte(z, this::gravurHilfe))
                        // Ein Literal neben dem Farbargument braucht sein eigenes executes.
                        .then(Commands.literal(Schmiedeliste.VERBOTENER_MUSTERNAME)
                                .executes(z -> antworte(z, () -> bieteGravurEntfernen(
                                        z.getSource().getExecutor())))
                                .then(Commands.literal(BESTAETIGEN)
                                        .executes(z -> antworte(z, () -> entferneGravur(
                                                z.getSource().getExecutor())))))
                        .then(Commands.argument("farbe", StringArgumentType.word())
                                .executes(z -> antworte(z, this::gravurHilfe))
                                // Ein Restargument: "bestaetigen" am Ende bestaetigt.
                                .then(Commands.argument("text", StringArgumentType.greedyString())
                                        .executes(z -> antworte(z, () -> gravurBefehl(
                                                z.getSource().getExecutor(), wort(z, "farbe"),
                                                StringArgumentType.getString(z, "text")))))))
                .build();
    }

    private static String wort(CommandContext<CommandSourceStack> z, String name) {
        return StringArgumentType.getString(z, name).toLowerCase(Locale.ROOT);
    }

    // --- Der Klick ---------------------------------------------------------------------

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = false)
    public void beimKlicken(PlayerInteractEvent ereignis) {
        if (ereignis.getAction() != Action.RIGHT_CLICK_BLOCK || !hatTheke()) {
            return;
        }
        Block block = ereignis.getClickedBlock();
        if (block == null || !welt.equals(block.getWorld())
                || !theke.liegtAuf(block.getX(), block.getY(), block.getZ())) {
            return;
        }
        // ZUERST abbrechen, fuer beide Haende und unabhaengig von allem anderen: Der Amboss
        // oeffnet sich nie - sonst waere die Theke selbst ein Reparaturweg.
        ereignis.setCancelled(true);
        if (ereignis.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Player wer = ereignis.getPlayer();
        if (!wer.hasPermission(RECHT)) {
            return;
        }
        sende(wer, karte(wer));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void beimGehen(PlayerQuitEvent ereignis) {
        vergiss(ereignis.getPlayer().getUniqueId());
    }

    /** Vergisst jedes Angebot des Spielers - Reparatur, Verzierung, Freischaltung. */
    private void vergiss(UUID kennung) {
        for (Schmiedebuch.Tat tat : Schmiedebuch.Tat.values()) {
            angebote.remove(schluessel(kennung, tat));
        }
        for (Verzierungsbuch.Tat tat : Verzierungsbuch.Tat.values()) {
            zierAngebote.remove(kennung + "/" + tat);
        }
        freiAngebote.keySet().removeIf(k -> k.startsWith(kennung + "/"));
        for (Gravurbuch.Tat tat : Gravurbuch.Tat.values()) {
            gravurAngebote.remove(kennung + "/" + tat);
        }
        werkzeugAngebote.keySet().removeIf(k -> k.startsWith(kennung + "/"));
    }

    /**
     * Die Chatkarte: Kopf, dann je moeglicher Tat ein Knopf. Jeder Knopf ist ein gemerktes
     * Angebot. Ohne Gegenstand die Preisliste; geht keine Tat, die Absage der Reparatur.
     */
    List<Component> karte(Player wer) {
        Schmiedebuch.Stueck stueck = naht.lies(wer);
        if (stueck.art() == null) {
            return preise();
        }
        Schmiedebuch.Ergebnis reparatur = buch.biete(Schmiedebuch.Tat.REPARATUR, stueck);
        Schmiedebuch.Ergebnis zaehler = buch.biete(Schmiedebuch.Tat.ZAEHLER, stueck);
        merke(wer, Schmiedebuch.Tat.REPARATUR, stueck, reparatur);
        merke(wer, Schmiedebuch.Tat.ZAEHLER, stueck, zaehler);
        Verzierungsbuch.Stueck ruestung = naht.liesZier(wer);
        boolean zierbar = ruestung.ruestung() && !ruestung.leihgabe();
        Gravurbuch.Stueck graviert = naht.liesGravur(wer);
        boolean gravierbar = graviert.art() != null && graviert.hoechst() > 0
                && !graviert.leihgabe() && !graviert.werkzeug();
        if (reparatur.bescheid() != Schmiedebuch.Bescheid.GUT
                && zaehler.bescheid() != Schmiedebuch.Bescheid.GUT && !zierbar && !gravierbar) {
            return absage(reparatur.bescheid(), stueck, Schmiedebuch.Tat.REPARATUR);
        }
        List<Component> zeilen = new ArrayList<>(satz(SchmiedSatz.KARTE_KOPF,
                Einsatz.von("art", stueck.art()).mit("schaden", stueck.schaden())
                        .mit("hoechst", stueck.hoechst())));
        Component knoepfe = knoepfe(sprache, reparatur, zaehler, stueck.zaehler());
        if (zierbar) {
            knoepfe = knoepfe.append(zierknoepfe(wer, ruestung));
        }
        if (gravierbar) {
            knoepfe = knoepfe.append(gravurknoepfe(wer, graviert));
        }
        zeilen.add(knoepfe);
        return zeilen;
    }

    /**
     * Die Knopfzeile - der Text aus der Sprachdatei, der Klick im Code (ein Klick-Tag ist in
     * der Sprachdatei verboten). Paketweit fuer die Probe.
     */
    static Component knoepfe(Sprache sprache, Schmiedebuch.Ergebnis reparatur,
                             Schmiedebuch.Ergebnis zaehler, int zaehlerstand) {
        Component zeile = Component.text("  ");
        if (reparatur.bescheid() == Schmiedebuch.Bescheid.GUT) {
            zeile = zeile.append(sprache.eineZeile(SchmiedSatz.KNOPF_REPARIEREN,
                            Einsatz.von("preis", sprache.betrag(reparatur.preis())))
                    .clickEvent(ClickEvent.runCommand("/schmied reparieren " + BESTAETIGEN)));
        }
        if (zaehler.bescheid() == Schmiedebuch.Bescheid.GUT) {
            if (reparatur.bescheid() == Schmiedebuch.Bescheid.GUT) {
                zeile = zeile.append(Component.text(" "));
            }
            zeile = zeile.append(sprache.eineZeile(SchmiedSatz.KNOPF_ZAEHLER,
                            Einsatz.von("preis", sprache.betrag(zaehler.preis()))
                                    .mit("zaehler", zaehlerstand))
                    .clickEvent(ClickEvent.runCommand("/schmied zaehler " + BESTAETIGEN)));
        }
        return zeile;
    }

    // --- /schmied ------------------------------------------------------------------------

    /** Die Preisliste. */
    List<Component> preise() {
        Schmiedewerte w = buch.werte();
        List<Component> zeilen = new ArrayList<>(satz(SchmiedSatz.PREISE,
                Einsatz.von("jepunkt", sprache.betrag(w.jePunkt()))
                        .mit("mindest", sprache.betrag(w.mindestpreis()))
                        .mit("zaehler", sprache.betrag(w.zaehlerPreis()))
                        .mit("radius", w.radius())));
        for (Schmiedewerte.Aufschlag a : w.aufschlaege()) {
            zeilen.addAll(satz(SchmiedSatz.AUFSCHLAG, Einsatz.von("muster", a.muster())
                    .mit("prozent", a.prozent())));
        }
        return zeilen;
    }

    /** {@code reparieren} bzw. {@code zaehler} - nennt den Preis und merkt ihn. */
    List<Component> biete(Entity wer, Schmiedebuch.Tat tat) {
        List<Component> riegel = riegel(wer);
        if (riegel != null) {
            return riegel;
        }
        Player spieler = (Player) wer;
        Schmiedebuch.Stueck stueck = naht.lies(spieler);
        if (tat == Schmiedebuch.Tat.REPARATUR && stueck.art() != null && !stueck.werkzeug()) {
            String verweis = verweisFuer(spieler, stueck.art());
            if (verweis != null) {
                angebote.remove(schluessel(spieler.getUniqueId(), tat));
                return verweisSatz(stueck.art(), verweis);
            }
        }
        Schmiedebuch.Ergebnis ergebnis = buch.biete(tat, stueck);
        merke(spieler, tat, stueck, ergebnis);
        if (ergebnis.bescheid() != Schmiedebuch.Bescheid.GUT) {
            return absage(ergebnis.bescheid(), stueck, tat);
        }
        if (tat == Schmiedebuch.Tat.REPARATUR) {
            return satz(SchmiedSatz.ANGEBOT_REPARATUR, Einsatz.von("art", stueck.art())
                    .mit("schaden", stueck.schaden())
                    .mit("preis", sprache.betrag(ergebnis.preis())));
        }
        return satz(SchmiedSatz.ANGEBOT_ZAEHLER, Einsatz.von("art", stueck.art())
                .mit("zaehler", stueck.zaehler())
                .mit("preis", sprache.betrag(ergebnis.preis())));
    }

    /**
     * {@code bestaetigen} - bezahlt zum GENANNTEN Preis, fuer den Gegenstand, der beim
     * Angebot in der Hand lag. Ohne Angebot wird erst eines genannt.
     */
    List<Component> bezahle(Entity wer, Schmiedebuch.Tat tat) {
        List<Component> riegel = riegel(wer);
        if (riegel != null) {
            return riegel;
        }
        Player spieler = (Player) wer;
        Schmiedebuch.Angebot angebot = angebote.remove(schluessel(spieler.getUniqueId(), tat));
        if (angebot == null) {
            return biete(spieler, tat);
        }
        Schmiedebuch.Stueck jetzt = naht.lies(spieler);
        if (tat == Schmiedebuch.Tat.REPARATUR && jetzt.art() != null && !jetzt.werkzeug()) {
            String verweis = verweisFuer(spieler, jetzt.art());
            if (verweis != null) {
                return verweisSatz(jetzt.art(), verweis);
            }
        }
        Schmiedebuch.Ergebnis ergebnis;
        try {
            ergebnis = buch.bezahle(spieler.getUniqueId(), angebot, jetzt);
        } catch (Zug.Ungewiss fehler) {
            return ungewiss(spieler, tat + " " + angebot.stueck().art() + " zu "
                    + angebot.preis() + " Mark", fehler);
        } catch (RuntimeException fehler) {
            protokoll.log(Level.WARNING, "Schmied: " + tat + " gestoert - "
                    + fehler.getClass().getSimpleName(), fehler);
            return satz(SchmiedSatz.GESTOERT, Einsatz.keine());
        }
        switch (ergebnis.bescheid()) {
            case GUT -> {
                naht.erfolg(spieler);
                if (tat == Schmiedebuch.Tat.REPARATUR) {
                    naht.repariere(spieler);
                    return satz(SchmiedSatz.REPARIERT, Einsatz.von("art", jetzt.art())
                            .mit("preis", sprache.betrag(ergebnis.preis())));
                }
                naht.setzeZaehlerZurueck(spieler);
                return satz(SchmiedSatz.ZAEHLER_ZURUECK, Einsatz.von("art", jetzt.art())
                        .mit("preis", sprache.betrag(ergebnis.preis())));
            }
            case ZU_WENIG_GELD -> {
                return satz(SchmiedSatz.ZU_WENIG, Einsatz.von("preis",
                        sprache.betrag(ergebnis.preis())));
            }
            case NEUES_ANGEBOT -> {
                List<Component> zeilen = new ArrayList<>(satz(SchmiedSatz.NEUES_ANGEBOT,
                        Einsatz.keine()));
                zeilen.addAll(biete(spieler, tat));
                return zeilen;
            }
            default -> {
                return absage(ergebnis.bescheid(), jetzt, tat);
            }
        }
    }

    /** Konsole, kein Schmied, aus, zu weit weg - sonst {@code null}. */
    private List<Component> riegel(Entity wer) {
        if (!(wer instanceof Player spieler)) {
            return satz(SchmiedSatz.KEINE_KONSOLE, Einsatz.keine());
        }
        Long bis = ungewissBis.get(spieler.getUniqueId());
        if (bis != null) {
            long rest = bis - uhr.getAsLong();
            if (rest > 0L) {
                return satz(SchmiedSatz.WARTE, Einsatz.von("sekunden", (rest + 999L) / 1_000L));
            }
            ungewissBis.remove(spieler.getUniqueId(), bis);
        }
        Schmiedewerte w = buch.werte();
        if (!w.an()) {
            return satz(SchmiedSatz.AUS, Einsatz.keine());
        }
        if (!hatTheke() && schmiede().isEmpty()) {
            return satz(SchmiedSatz.KEIN_SCHMIED, Einsatz.keine());
        }
        // Der Radius gilt um die Theke UND um jede Schmied-Figur [07.12.2026, O1].
        Ort ort = naht.ort(spieler);
        if (!anTheke(ort, w.radius()) && nahe(ort, w.radius()).isEmpty()) {
            vergiss(spieler.getUniqueId());
            return satz(SchmiedSatz.ZU_WEIT, Einsatz.von("radius", w.radius()));
        }
        return null;
    }

    // --- Verzierungen [07.12.2026, E4] ---------------------------------------------------

    /**
     * Die Verzier-Knoepfe der Chatkarte: [Verzieren] schreibt den Befehl nur vor - Muster
     * und Material waehlt der Spieler. [Entfernen] bestaetigt das hier gemerkte Angebot.
     */
    private Component zierknoepfe(Player wer, Verzierungsbuch.Stueck ruestung) {
        Component zeile = Component.text(" ").append(sprache.eineZeile(
                        SchmiedSatz.KNOPF_VERZIEREN, Einsatz.keine())
                .clickEvent(ClickEvent.suggestCommand("/schmied verzieren ")));
        if (ruestung.muster() == null) {
            return zeile;
        }
        Verzierungsbuch.Ergebnis ab = zier.bieteEntfernen(ruestung);
        merkeZier(wer, new Verzierungsbuch.Angebot(Verzierungsbuch.Tat.ENTFERNEN, ruestung,
                null, null, ab.preis()), ab);
        if (ab.bescheid() != Verzierungsbuch.Bescheid.GUT) {
            return zeile;
        }
        return zeile.append(Component.text(" ")).append(sprache.eineZeile(
                        SchmiedSatz.KNOPF_ENTFERNEN,
                        Einsatz.von("preis", sprache.betrag(ab.preis())))
                .clickEvent(ClickEvent.runCommand("/schmied verzieren "
                        + Schmiedeliste.VERBOTENER_MUSTERNAME + " " + BESTAETIGEN)));
    }

    /** {@code /schmied muster} - jedes Muster mit seinem Stand fuer diesen Spieler. */
    List<Component> musterliste(Entity wer) {
        Verzierungswerte w = zier.werte();
        UUID kennung = wer instanceof Player spieler ? spieler.getUniqueId() : null;
        List<Component> zeilen = new ArrayList<>(satz(SchmiedSatz.MUSTER_KOPF,
                Einsatz.keine()));
        for (Verzierungswerte.Muster m : w.muster().values()) {
            Einsatz name = Einsatz.von("muster", m.name());
            if (m.nurMitglied()) {
                zeilen.addAll(satz(SchmiedSatz.MUSTER_MITGLIED, name));
            } else if (m.frei() || (kennung != null && zier.istFrei(kennung, m))) {
                zeilen.addAll(satz(SchmiedSatz.MUSTER_FREI, name));
            } else if (m.waehrung() == Verzierungswerte.Waehrung.GOLDMARK) {
                zeilen.addAll(satz(SchmiedSatz.MUSTER_GOLDMARK, name.mit("preis",
                        sprache.goldmark(m.preis()))));
            } else {
                zeilen.addAll(satz(SchmiedSatz.MUSTER_MARK, name.mit("preis",
                        sprache.betrag(m.preis()))));
            }
        }
        List<String> materialien = new ArrayList<>();
        w.materialien().forEach((name, aufpreis) -> materialien.add(aufpreis > 0L
                ? name + " (+" + sprache.betrag(aufpreis) + ")" : name));
        zeilen.addAll(satz(SchmiedSatz.MATERIALIEN, Einsatz.von("liste",
                        String.join(", ", materialien))
                .mit("anwenden", sprache.betrag(w.anwendenGebuehr()))
                .mit("entfernen", sprache.betrag(w.entfernenGebuehr()))));
        return zeilen;
    }

    /** {@code muster freischalten <muster>} - nennt den Preis und merkt ihn. */
    List<Component> bieteFrei(Entity wer, String muster) {
        List<Component> riegel = riegel(wer);
        if (riegel != null) {
            return riegel;
        }
        Player spieler = (Player) wer;
        String schluessel = spieler.getUniqueId() + "/" + muster;
        Verzierungsbuch.Ergebnis e = zier.bieteFreischalten(spieler.getUniqueId(), muster);
        if (e.bescheid() != Verzierungsbuch.Bescheid.GUT) {
            freiAngebote.remove(schluessel);
            return zierAbsage(e, null, muster, null);
        }
        freiAngebote.put(schluessel, new Verzierungsbuch.Freiangebot(muster, e.waehrung(),
                e.preis()));
        return e.waehrung() == Verzierungswerte.Waehrung.GOLDMARK
                ? satz(SchmiedSatz.FREI_ANGEBOT_GOLDMARK, Einsatz.von("muster", muster)
                        .mit("preis", sprache.goldmark(e.preis())))
                : satz(SchmiedSatz.FREI_ANGEBOT_MARK, Einsatz.von("muster", muster)
                        .mit("preis", sprache.betrag(e.preis())));
    }

    /** {@code muster freischalten <muster> bestaetigen} - zum GENANNTEN Preis, genau einmal. */
    List<Component> schalteFrei(Entity wer, String muster) {
        List<Component> riegel = riegel(wer);
        if (riegel != null) {
            return riegel;
        }
        Player spieler = (Player) wer;
        Verzierungsbuch.Freiangebot angebot =
                freiAngebote.remove(spieler.getUniqueId() + "/" + muster);
        if (angebot == null) {
            return bieteFrei(spieler, muster);
        }
        Verzierungsbuch.Ergebnis e;
        try {
            e = zier.schalteFrei(spieler.getUniqueId(), angebot);
        } catch (Zug.Ungewiss fehler) {
            return ungewiss(spieler, "Freischaltung " + muster + " zu " + angebot.preis() + " "
                    + angebot.waehrung(), fehler);
        } catch (RuntimeException fehler) {
            protokoll.log(Level.WARNING, "Schmied: Freischaltung gestoert - "
                    + fehler.getClass().getSimpleName(), fehler);
            return satz(SchmiedSatz.GESTOERT, Einsatz.keine());
        }
        if (e.bescheid() == Verzierungsbuch.Bescheid.GUT) {
            return satz(SchmiedSatz.FREIGESCHALTET, Einsatz.von("muster", muster));
        }
        if (e.bescheid() == Verzierungsbuch.Bescheid.NEUES_ANGEBOT) {
            List<Component> zeilen = new ArrayList<>(satz(SchmiedSatz.NEUES_ANGEBOT,
                    Einsatz.keine()));
            zeilen.addAll(bieteFrei(spieler, muster));
            return zeilen;
        }
        return zierAbsage(e, null, muster, null);
    }

    /** {@code verzieren <muster> <material>} - nennt den Preis und merkt ihn. */
    List<Component> bieteZier(Entity wer, String muster, String material) {
        List<Component> riegel = riegel(wer);
        if (riegel != null) {
            return riegel;
        }
        Player spieler = (Player) wer;
        Verzierungsbuch.Stueck stueck = naht.liesZier(spieler);
        Verzierungsbuch.Ergebnis e = zierPruefung(spieler, stueck, muster, material);
        merkeZier(spieler, new Verzierungsbuch.Angebot(Verzierungsbuch.Tat.VERZIEREN, stueck,
                muster, material, e.preis()), e);
        if (e.bescheid() != Verzierungsbuch.Bescheid.GUT) {
            return zierAbsage(e, stueck, muster, material);
        }
        return satz(SchmiedSatz.ANGEBOT_VERZIEREN, Einsatz.von("art", stueck.art())
                .mit("muster", muster).mit("material", material)
                .mit("gegenstand", gegenstand(material))
                .mit("preis", sprache.betrag(e.preis())));
    }

    /** {@code verzieren <muster> <material> bestaetigen}. */
    List<Component> verziere(Entity wer, String muster, String material) {
        List<Component> riegel = riegel(wer);
        if (riegel != null) {
            return riegel;
        }
        Player spieler = (Player) wer;
        Verzierungsbuch.Angebot angebot = zierAngebote.remove(spieler.getUniqueId() + "/"
                + Verzierungsbuch.Tat.VERZIEREN);
        if (angebot == null || !muster.equals(angebot.muster())
                || !material.equals(angebot.material())) {
            return bieteZier(spieler, muster, material);
        }
        Verzierungsbuch.Stueck jetzt = naht.liesZier(spieler);
        if (!naht.kennt(muster, material)) {
            return satz(SchmiedSatz.UNBEKANNTES_MUSTER, Einsatz.von("muster", muster));
        }
        String stoff = gegenstand(material);
        return bezahleZier(spieler, angebot, jetzt, naht.mitglied(spieler),
                naht.vorrat(spieler, stoff), () -> {
                    naht.verziere(spieler, muster, material, stoff);
                    return SchmiedSatz.VERZIERT;
                });
    }

    /** {@code verzieren entfernen}. */
    List<Component> bieteEntfernen(Entity wer) {
        List<Component> riegel = riegel(wer);
        if (riegel != null) {
            return riegel;
        }
        Player spieler = (Player) wer;
        Verzierungsbuch.Stueck stueck = naht.liesZier(spieler);
        Verzierungsbuch.Ergebnis e = zier.bieteEntfernen(stueck);
        merkeZier(spieler, new Verzierungsbuch.Angebot(Verzierungsbuch.Tat.ENTFERNEN, stueck,
                null, null, e.preis()), e);
        if (e.bescheid() != Verzierungsbuch.Bescheid.GUT) {
            return zierAbsage(e, stueck, null, null);
        }
        return satz(SchmiedSatz.ANGEBOT_ENTFERNEN, Einsatz.von("art", stueck.art())
                .mit("preis", sprache.betrag(e.preis())));
    }

    /** {@code verzieren entfernen bestaetigen}. */
    List<Component> entferne(Entity wer) {
        List<Component> riegel = riegel(wer);
        if (riegel != null) {
            return riegel;
        }
        Player spieler = (Player) wer;
        Verzierungsbuch.Angebot angebot = zierAngebote.remove(spieler.getUniqueId() + "/"
                + Verzierungsbuch.Tat.ENTFERNEN);
        if (angebot == null) {
            return bieteEntfernen(spieler);
        }
        return bezahleZier(spieler, angebot, naht.liesZier(spieler), false, 0, () -> {
            naht.entziere(spieler);
            return SchmiedSatz.ENTFERNT;
        });
    }

    /** Bezahlt ein Verzierangebot; bei GUT setzt {@code tat} im selben Tick. */
    private List<Component> bezahleZier(Player spieler, Verzierungsbuch.Angebot angebot,
                                        Verzierungsbuch.Stueck jetzt, boolean mitglied,
                                        int vorrat, Supplier<SchmiedSatz> tat) {
        Verzierungsbuch.Ergebnis e;
        try {
            e = zier.bezahle(spieler.getUniqueId(), angebot, jetzt, mitglied, vorrat);
        } catch (Zug.Ungewiss fehler) {
            return ungewiss(spieler, angebot.tat() + " " + jetzt.art() + " zu "
                    + angebot.preis() + " Mark", fehler);
        } catch (RuntimeException fehler) {
            protokoll.log(Level.WARNING, "Schmied: " + angebot.tat() + " gestoert - "
                    + fehler.getClass().getSimpleName(), fehler);
            return satz(SchmiedSatz.GESTOERT, Einsatz.keine());
        }
        if (e.bescheid() == Verzierungsbuch.Bescheid.GUT) {
            SchmiedSatz fertig = tat.get();
            Einsatz werte = Einsatz.von("art", jetzt.art())
                    .mit("preis", sprache.betrag(e.preis()));
            if (fertig == SchmiedSatz.VERZIERT) {
                werte = werte.mit("muster", angebot.muster())
                        .mit("material", angebot.material());
            }
            return satz(fertig, werte);
        }
        if (e.bescheid() == Verzierungsbuch.Bescheid.NEUES_ANGEBOT) {
            List<Component> zeilen = new ArrayList<>(satz(SchmiedSatz.NEUES_ANGEBOT,
                    Einsatz.keine()));
            zeilen.addAll(angebot.tat() == Verzierungsbuch.Tat.VERZIEREN
                    ? bieteZier(spieler, angebot.muster(), angebot.material())
                    : bieteEntfernen(spieler));
            return zeilen;
        }
        return zierAbsage(e, jetzt, angebot.muster(), angebot.material());
    }

    /** Die Regel des Kerns, dazu die Frage an die Naht, ob es das Muster im Spiel gibt. */
    private Verzierungsbuch.Ergebnis zierPruefung(Player spieler, Verzierungsbuch.Stueck stueck,
                                                  String muster, String material) {
        Verzierungsbuch.Ergebnis e = zier.bieteVerzieren(spieler.getUniqueId(), stueck, muster,
                material, naht.mitglied(spieler), naht.vorrat(spieler, gegenstand(material)));
        if (e.bescheid() == Verzierungsbuch.Bescheid.GUT && !naht.kennt(muster, material)) {
            return new Verzierungsbuch.Ergebnis(Verzierungsbuch.Bescheid.UNBEKANNTES_MUSTER,
                    0L, e.waehrung());
        }
        return e;
    }

    private void merkeZier(Player wer, Verzierungsbuch.Angebot angebot,
                           Verzierungsbuch.Ergebnis ergebnis) {
        String schluessel = wer.getUniqueId() + "/" + angebot.tat();
        if (ergebnis.bescheid() == Verzierungsbuch.Bescheid.GUT) {
            zierAngebote.put(schluessel, angebot);
        } else {
            zierAngebote.remove(schluessel);
        }
    }

    /** Der Gegenstand im Inventar zu einem Trim-Material. */
    private static String gegenstand(String material) {
        return Verzierungswerte.GEGENSTAND.getOrDefault(material, material);
    }

    private List<Component> zierAbsage(Verzierungsbuch.Ergebnis e, Verzierungsbuch.Stueck stueck,
                                       String muster, String material) {
        Einsatz art = Einsatz.von("art", stueck == null || stueck.art() == null ? ""
                : stueck.art());
        Einsatz name = Einsatz.von("muster", muster == null ? "" : muster);
        return switch (e.bescheid()) {
            case UNBEKANNTES_MUSTER -> satz(SchmiedSatz.UNBEKANNTES_MUSTER, name);
            case UNBEKANNTES_MATERIAL -> satz(SchmiedSatz.UNBEKANNTES_MATERIAL,
                    Einsatz.von("material", material == null ? "" : material));
            case NUR_MITGLIED -> satz(SchmiedSatz.NUR_MITGLIED, name);
            case STEUERSCHULD -> Steuerwache.kaufZeilen(sprache);
            case MITGLIEDSMUSTER -> satz(SchmiedSatz.MITGLIEDSMUSTER, name);
            case SCHON_FREI -> satz(SchmiedSatz.SCHON_FREI, name);
            case NICHT_FREI -> satz(SchmiedSatz.NICHT_FREI, name);
            case KEIN_GEGENSTAND -> satz(SchmiedSatz.KEIN_GEGENSTAND, Einsatz.keine());
            case KEINE_RUESTUNG -> satz(SchmiedSatz.KEINE_RUESTUNG, art);
            case LEIHGABE -> satz(SchmiedSatz.LEIHGABE, Einsatz.keine());
            case SCHON_SO -> satz(SchmiedSatz.SCHON_SO, art);
            case UNVERZIERT -> satz(SchmiedSatz.UNVERZIERT, art);
            case KEIN_MATERIAL -> satz(SchmiedSatz.KEIN_MATERIAL, Einsatz.von("gegenstand",
                    gegenstand(material == null ? "" : material)));
            case ZU_WENIG_GELD -> satz(SchmiedSatz.ZU_WENIG, Einsatz.von("preis",
                    sprache.betrag(e.preis())));
            case ZU_WENIG_GOLDMARK -> satz(SchmiedSatz.ZU_WENIG_GOLDMARK, Einsatz.von("preis",
                    sprache.goldmark(e.preis())));
            // Kommen hier nicht vor; der Vollstaendigkeit halber ohne default.
            case GUT, NEUES_ANGEBOT -> satz(SchmiedSatz.NEUES_ANGEBOT, Einsatz.keine());
        };
    }


    /**
     * Eine ungewisse Zahlung: der Spieler wartet {@link #UNGEWISS_SPERRE_MS}, und die
     * Protokollzeile nennt Tat, Gegenstand und Preis - das Team erstattet ohne Suche.
     */
    private List<Component> ungewiss(Player spieler, String was, Throwable fehler) {
        ungewissBis.put(spieler.getUniqueId(), uhr.getAsLong() + UNGEWISS_SPERRE_MS);
        protokoll.log(Level.WARNING, "Schmied: " + was + " fuer " + spieler.getName() + " ("
                + spieler.getUniqueId() + ") - ungewiss, ob abgebucht ist ("
                + fehler.getClass().getSimpleName() + "); " + UNGEWISS_SPERRE_MS / 1_000L
                + " s gesperrt", fehler);
        return satz(SchmiedSatz.UNGEWISS, Einsatz.keine());
    }

    // --- Spezialwerkzeuge [08.12.2026, E3, J5a] ----------------------------------------

    /** Die Arten als Vorschlag beim Tippen. */
    private java.util.concurrent.CompletableFuture<com.mojang.brigadier.suggestion.Suggestions>
            werkzeugVorschlag(CommandContext<CommandSourceStack> z,
                              com.mojang.brigadier.suggestion.SuggestionsBuilder vorschlag) {
        for (Werkzeugart a : Werkzeugart.values()) {
            vorschlag.suggest(a.schluessel());
        }
        return vorschlag.buildFuture();
    }

    /** Der Name einer Art aus der Sprachdatei. */
    String werkzeugName(Werkzeugart art) {
        return sprache.wort(switch (art) {
            case WUENSCHELRUTE -> SchmiedSatz.WZ_NAME_WUENSCHELRUTE;
            case VERMESSERSTAB -> SchmiedSatz.WZ_NAME_VERMESSERSTAB;
            case LATERNE -> SchmiedSatz.WZ_NAME_LATERNE;
            case SAMMELBEUTEL -> SchmiedSatz.WZ_NAME_SAMMELBEUTEL;
        }, Einsatz.keine());
    }

    /** Die Beschreibung einer Art aus der Sprachdatei. */
    String werkzeugText(Werkzeugart art) {
        return sprache.wort(switch (art) {
            case WUENSCHELRUTE -> SchmiedSatz.WZ_TEXT_WUENSCHELRUTE;
            case VERMESSERSTAB -> SchmiedSatz.WZ_TEXT_VERMESSERSTAB;
            case LATERNE -> SchmiedSatz.WZ_TEXT_LATERNE;
            case SAMMELBEUTEL -> SchmiedSatz.WZ_TEXT_SAMMELBEUTEL;
        }, Einsatz.keine());
    }

    /** Der Name des ersten Schmieds dieser Gruppe - leer, wenn es keinen gibt. */
    private String nameDerGruppe(String gruppe) {
        for (Figurenliste.Figur f : schmiede()) {
            if (gruppe.equals(f.schmiedgruppe())) {
                return f.name();
            }
        }
        return "";
    }

    /**
     * Der Riegel fuer Kauf, Ersatz und Reparatur: der des Schmieds, dazu "gibt es" und der
     * ORT - an der Theke oder beim Werkzeugschmied. Steht kein Werkzeugschmied, genuegt
     * jeder Schmied.
     */
    private List<Component> werkzeugRiegel(Entity wer) {
        List<Component> riegel = riegel(wer);
        if (riegel != null) {
            return riegel;
        }
        Werkzeugbuch b = werkzeuge;
        if (b == null || !b.werte().an()) {
            return satz(SchmiedSatz.WZ_AUS, Einsatz.keine());
        }
        int radius = buch.werte().radius();
        Ort ort = naht.ort((Player) wer);
        String name = nameDerGruppe(Schmiedmenue.WERKZEUGGRUPPE);
        if (anTheke(ort, radius) || name.isEmpty() || nahe(ort, radius).stream()
                .anyMatch(f -> Schmiedmenue.WERKZEUGGRUPPE.equals(f.schmiedgruppe()))) {
            return null;
        }
        return satz(SchmiedSatz.WZ_NICHT_HIER, Einsatz.von("name", name));
    }

    /** {@code /schmied werkzeug} - die Liste, ueberall lesbar. */
    List<Component> werkzeugListe(Entity wer) {
        if (!(wer instanceof Player spieler)) {
            return satz(SchmiedSatz.KEINE_KONSOLE, Einsatz.keine());
        }
        Werkzeugbuch b = werkzeuge;
        if (b == null || !b.werte().an()) {
            return satz(SchmiedSatz.WZ_AUS, Einsatz.keine());
        }
        List<Component> zeilen = new ArrayList<>(satz(SchmiedSatz.WZ_KOPF,
                Einsatz.von("radius", buch.werte().radius())));
        for (Schmiedmenue.Werkzeug w : werkzeugStand(spieler)) {
            zeilen.addAll(w.gekauft()
                    ? satz(SchmiedSatz.WZ_ZEILE_HAT, Einsatz.von("name", w.name())
                            .mit("abnutzung", w.abnutzung()).mit("haltbarkeit", w.haltbarkeit())
                            .mit("ersatz", w.ersatz()).mit("art", w.art()))
                    : satz(SchmiedSatz.WZ_ZEILE_NEU, Einsatz.von("name", w.name())
                            .mit("text", w.text()).mit("preis", w.preis())
                            .mit("art", w.art())));
        }
        return zeilen;
    }

    /** Jede Art, wie dieser Spieler sie sieht - fuer Liste und Menue. */
    List<Schmiedmenue.Werkzeug> werkzeugStand(Player wer) {
        Werkzeugbuch b = werkzeuge;
        List<Schmiedmenue.Werkzeug> liste = new ArrayList<>();
        if (b == null) {
            return liste;
        }
        Werkzeugwerte w = b.werte();
        w.arten().forEach((art, werte) -> {
            var hat = b.stueck(wer.getUniqueId(), art);
            int abnutzung = hat.map(de.freimarken.kern.Werkzeugablage.Stueck::abnutzung)
                    .orElse(0);
            liste.add(new Schmiedmenue.Werkzeug(art.schluessel(), werkzeugName(art),
                    werkzeugText(art), werte.aussehen(), hat.isPresent(),
                    sprache.betrag(werte.preis()), sprache.betrag(w.ersatzpreis(art)),
                    abnutzung > 0 ? sprache.betrag(w.reparaturpreis(art, abnutzung)) : "",
                    abnutzung, werte.haltbarkeit()));
        });
        return liste;
    }

    private static String werkzeugSchluessel(UUID wer, Werkzeugbuch.Tat tat, Werkzeugart art) {
        return wer + "/werkzeug/" + tat + "/" + art.schluessel();
    }

    /** Nennt Kauf, Ersatz oder Reparatur und merkt das Angebot. */
    List<Component> bieteWerkzeug(Entity wer, Werkzeugbuch.Tat tat, String name) {
        List<Component> riegel = werkzeugRiegel(wer);
        if (riegel != null) {
            return riegel;
        }
        Player spieler = (Player) wer;
        Werkzeugart art = Werkzeugart.von(name).orElse(null);
        if (art == null) {
            return unbekanntesWerkzeug();
        }
        Werkzeugbuch.Angebot a;
        try {
            a = werkzeuge.biete(tat, spieler.getUniqueId(), art);
        } catch (RuntimeException fehler) {
            protokoll.log(Level.WARNING, "Schmied: Werkzeug " + tat + " gestoert - "
                    + fehler.getClass().getSimpleName(), fehler);
            return satz(SchmiedSatz.GESTOERT, Einsatz.keine());
        }
        String schluessel = werkzeugSchluessel(spieler.getUniqueId(), tat, art);
        if (!a.gut()) {
            werkzeugAngebote.remove(schluessel);
            return werkzeugAbsage(a);
        }
        werkzeugAngebote.put(schluessel, a);
        Einsatz e = Einsatz.von("name", werkzeugName(art))
                .mit("preis", sprache.betrag(a.preis())).mit("art", art.schluessel());
        return switch (tat) {
            case KAUF -> satz(SchmiedSatz.WZ_ANGEBOT_KAUF, e);
            case ERSATZ -> satz(SchmiedSatz.WZ_ANGEBOT_ERSATZ, e);
            case REPARATUR -> satz(SchmiedSatz.WZ_ANGEBOT_REPARATUR,
                    e.mit("abnutzung", a.abnutzung()));
        };
    }

    /**
     * Bezahlt zum GENANNTEN Werkzeugangebot. Ohne Angebot wird erst eines genannt - ein
     * zweites Bestaetigen zahlt so nie ein zweites Mal. Kauf und Ersatz brauchen einen
     * freien Platz VOR dem Geld.
     */
    List<Component> bezahleWerkzeug(Entity wer, Werkzeugbuch.Tat tat, String name) {
        List<Component> riegel = werkzeugRiegel(wer);
        if (riegel != null) {
            return riegel;
        }
        Player spieler = (Player) wer;
        Werkzeugart art = Werkzeugart.von(name).orElse(null);
        if (art == null) {
            return unbekanntesWerkzeug();
        }
        Werkzeugbuch.Angebot gemerkt = werkzeugAngebote.remove(
                werkzeugSchluessel(spieler.getUniqueId(), tat, art));
        if (gemerkt == null) {
            return bieteWerkzeug(spieler, tat, name);
        }
        if (tat != Werkzeugbuch.Tat.REPARATUR && !naht.platz(spieler)) {
            return satz(SchmiedSatz.WZ_KEIN_PLATZ, Einsatz.keine());
        }
        Werkzeugbuch.Angebot e;
        try {
            e = werkzeuge.bezahle(spieler.getUniqueId(), tat, art, gemerkt);
        } catch (RuntimeException fehler) {
            protokoll.log(Level.WARNING, "Schmied: Werkzeug " + tat + " gestoert - "
                    + fehler.getClass().getSimpleName(), fehler);
            return satz(SchmiedSatz.GESTOERT, Einsatz.keine());
        }
        Einsatz einsatz = Einsatz.von("name", werkzeugName(art))
                .mit("preis", sprache.betrag(e.preis()));
        switch (e.bescheid()) {
            case GUT -> {
                naht.erfolg(spieler);
                if (tat == Werkzeugbuch.Tat.REPARATUR) {
                    return satz(SchmiedSatz.WZ_REPARIERT, einsatz);
                }
                naht.gib(spieler, e.marke().text(), werkzeuge.werte().art(art).aussehen(),
                        werkzeugName(art), werkzeugText(art));
                return satz(tat == Werkzeugbuch.Tat.KAUF ? SchmiedSatz.WZ_GEKAUFT
                        : SchmiedSatz.WZ_ERSETZT, einsatz);
            }
            case UNGEWISS -> {
                // Das Werkzeugbuch hat schon nachgelesen [Gutachten J5a] - hier kommt nur
                // an, was auch die Ablage nicht beantworten konnte.
                return ungewiss(spieler, "Werkzeug " + tat + " " + art.schluessel() + " zu "
                        + e.preis() + " Mark" + " - Ablage pruefen: " + (tat
                        == Werkzeugbuch.Tat.REPARATUR ? "Abnutzung 0 -> gebucht, nichts zu"
                        + " liefern; unveraendert -> nichts gebucht" : "Zeile bzw. Generation"
                        + " da -> /freimarken werkzeug ersetzen " + spieler.getName() + " "
                        + art.schluessel() + " (liefert ein gueltiges Stueck, ohne Geld),"
                        + " NICHT erstatten; keine Zeile bzw. alte Generation -> nichts"
                        + " gebucht"),
                        new de.freimarken.kern.Zug.Ungewiss(
                        new IllegalStateException("Werkzeugbuch")));
            }
            case NEUES_ANGEBOT, VERALTET -> {
                List<Component> zeilen = new ArrayList<>(satz(SchmiedSatz.NEUES_ANGEBOT,
                        Einsatz.keine()));
                zeilen.addAll(bieteWerkzeug(spieler, tat, name));
                return zeilen;
            }
            default -> {
                return werkzeugAbsage(e);
            }
        }
    }

    /**
     * Der Team-Weg {@code /freimarken werkzeug geben|ersetzen <spieler> <art>} [08.12.2026,
     * F5]: ohne Geld, ohne Buchung - fuer ein Stueck, dessen Zeile nach einem ungewissen Zug
     * steht, das aber nie ankam. Der Spieler muss DA sein, und ein freier Platz kommt VOR
     * dem Schreiben. Die Antwort ist Betreibertext (der Text bleibt im Programm, gesendet
     * vom Zweig im Plugin); jede Gabe steht mit Team, Spieler, Art und Generation im
     * Protokoll.
     *
     * @param ziel der ANWESENDE Spieler (getPlayerExact) - sonst {@code null}
     */
    String teamGib(Player ziel, String spielername, Werkzeugbuch.Tat tat, String name,
                   String wer) {
        Werkzeugbuch b = werkzeuge;
        if (b == null) {
            return "Spezialwerkzeuge gibt es auf diesem Server nicht.";
        }
        Werkzeugart art = Werkzeugart.von(name).orElse(null);
        if (art == null || b.werte().art(art) == null) {
            List<String> namen = new ArrayList<>();
            b.werte().arten().keySet().forEach(a -> namen.add(a.schluessel()));
            return "Unbekannte Art '" + name + "' - bekannt: " + String.join(", ", namen);
        }
        if (ziel == null) {
            return spielername + " ist nicht da - das Stueck geht nur an Anwesende.";
        }
        if (!naht.platz(ziel)) {
            return spielername + " hat keinen freien Platz im Rucksack - nichts geschrieben.";
        }
        Werkzeugbuch.Angebot e;
        try {
            e = b.teamGib(ziel.getUniqueId(), tat, art);
        } catch (RuntimeException fehler) {
            protokoll.log(Level.WARNING, "Schmied/Team: " + wer + " -> " + spielername + " "
                    + art.schluessel() + " (" + tat + ") gestoert - "
                    + fehler.getClass().getSimpleName(), fehler);
            return "Gestoert - nichts sicher geschrieben, Protokoll lesen.";
        }
        String stueck = art.schluessel() + " fuer " + spielername;
        switch (e.bescheid()) {
            case GUT -> {
                naht.gib(ziel, e.marke().text(), b.werte().art(art).aussehen(),
                        werkzeugName(art), werkzeugText(art));
                // Der Spieler erfaehrt es EINMAL, nur hier nach der Lieferung [09.12.2026, F6].
                sende(ziel, satz(tat == Werkzeugbuch.Tat.KAUF ? SchmiedSatz.WZ_TEAM_GEGEBEN
                        : SchmiedSatz.WZ_TEAM_ERSETZT, Einsatz.von("name", werkzeugName(art))));
                protokoll.info("Schmied/Team: " + wer + " gibt " + spielername + " ("
                        + ziel.getUniqueId() + ") " + art.schluessel() + " Generation "
                        + e.generation() + " (" + (tat == Werkzeugbuch.Tat.KAUF ? "geben"
                        : "ersetzen") + ", ohne Geld)");
                return (tat == Werkzeugbuch.Tat.KAUF ? "Gegeben: " : "Ersetzt: ") + stueck
                        + ", Generation " + e.generation()
                        + (tat == Werkzeugbuch.Tat.ERSATZ ? " - das alte Stueck ist erloschen."
                        : ".");
            }
            case SCHON_GEKAUFT -> {
                return stueck + ": hat schon eines (Generation " + e.generation()
                        + ") - ersetzen statt geben.";
            }
            case NICHT_GEKAUFT -> {
                return stueck + ": hat keines - geben statt ersetzen.";
            }
            case AUS -> {
                return "Spezialwerkzeuge sind ausgeschaltet.";
            }
            case UNGEWISS -> {
                protokoll.warning("Schmied/Team: " + wer + " -> " + spielername + " "
                        + art.schluessel() + " (" + tat + ") - ungewiss, Ablage pruefen");
                return stueck + ": ungewiss, ob geschrieben - Ablage pruefen, nicht wiederholen.";
            }
            default -> {
                return stueck + ": der Stand hat sich eben geaendert - noch einmal.";
            }
        }
    }

    /** Die Zusage fuer die Bestaetigungsseite des Menues. */
    Zusage zusageWerkzeug(Player wer, Werkzeugbuch.Tat tat, String name) {
        return zusage(wer, () -> bieteWerkzeug(wer, tat, name), () -> {
            Werkzeugart art = Werkzeugart.von(name).orElse(null);
            Werkzeugbuch.Angebot a = art == null ? null : werkzeugAngebote.get(
                    werkzeugSchluessel(wer.getUniqueId(), tat, art));
            return a == null ? null : sprache.betrag(a.preis());
        });
    }

    private List<Component> unbekanntesWerkzeug() {
        List<String> namen = new ArrayList<>();
        Werkzeugbuch b = werkzeuge;
        if (b != null) {
            b.werte().arten().keySet().forEach(a -> namen.add(a.schluessel()));
        }
        return satz(SchmiedSatz.WZ_UNBEKANNT, Einsatz.von("liste", String.join(", ", namen)));
    }

    private List<Component> werkzeugAbsage(Werkzeugbuch.Angebot a) {
        Einsatz e = Einsatz.von("name", a.art() == null ? "" : werkzeugName(a.art()))
                .mit("art", a.art() == null ? "" : a.art().schluessel());
        return switch (a.bescheid()) {
            case AUS -> satz(SchmiedSatz.WZ_AUS, Einsatz.keine());
            case UNBEKANNTE_ART -> unbekanntesWerkzeug();
            case SCHON_GEKAUFT -> satz(SchmiedSatz.WZ_SCHON, e);
            case NICHT_GEKAUFT -> satz(SchmiedSatz.WZ_NICHT_GEKAUFT, e);
            case UNBESCHAEDIGT -> satz(SchmiedSatz.WZ_UNBESCHAEDIGT, e);
            case STEUERSCHULD -> Steuerwache.kaufZeilen(sprache);
            case ZU_WENIG_GELD -> satz(SchmiedSatz.ZU_WENIG, Einsatz.von("preis",
                    sprache.betrag(a.preis())));
            case GUT, NEUES_ANGEBOT, VERALTET, UNGEWISS -> satz(SchmiedSatz.NEUES_ANGEBOT,
                    Einsatz.keine());
        };
    }

    /**
     * Ist das Spezialwerkzeug in der Hand ERSETZT worden, zerfaellt es jetzt. Nur bei
     * {@link Werkzeugbuch.Gueltigkeit#ERLOSCHEN} - ohne sichere Antwort bleibt es.
     *
     * @return ob es entfernt wurde
     */
    boolean pruefeHand(Player wer) {
        Werkzeugbuch b = werkzeuge;
        if (b == null) {
            return false;
        }
        Werkzeugbuch.Marke marke = Werkzeugbuch.Marke.lies(naht.marke(wer));
        if (marke == null
                || b.pruefe(wer.getUniqueId(), marke) != Werkzeugbuch.Gueltigkeit.ERLOSCHEN) {
            return false;
        }
        naht.entferneHand(wer, marke.text());
        sende(wer, satz(SchmiedSatz.WZ_ERLOSCHEN, Einsatz.von("name",
                werkzeugName(marke.art()))));
        return true;
    }

    /**
     * Beim Beitritt: jedes ERSETZTE Stueck im Rucksack zerfaellt [J5b] - dieselbe Regel wie
     * {@link #pruefeHand}, nur ueber alle Plaetze. Ein fremdes oder unbekanntes bleibt.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void beimBeitritt(org.bukkit.event.player.PlayerJoinEvent ereignis) {
        Werkzeugbuch b = werkzeuge;
        if (b == null) {
            return;
        }
        Player wer = ereignis.getPlayer();
        ItemStack[] plaetze = wer.getInventory().getContents();
        for (int i = 0; i < plaetze.length; i++) {
            ItemStack stueck = plaetze[i];
            ItemMeta bauplan = stueck == null ? null : stueck.getItemMeta();
            String text = bauplan == null ? null : bauplan.getPersistentDataContainer()
                    .get(WERKZEUGMARKE, PersistentDataType.STRING);
            Werkzeugbuch.Marke marke = Werkzeugbuch.Marke.lies(text);
            if (marke != null && b.pruefe(wer.getUniqueId(), marke)
                    == Werkzeugbuch.Gueltigkeit.ERLOSCHEN) {
                wer.getInventory().setItem(i, null);
                sende(wer, satz(SchmiedSatz.WZ_ERLOSCHEN, Einsatz.von("name",
                        werkzeugName(marke.art()))));
            }
        }
    }

    /** Beruehrt ein Spieler ein ersetztes Stueck, zerfaellt es [J5a]. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void beimBenutzen(PlayerInteractEvent ereignis) {
        if (ereignis.getHand() != EquipmentSlot.HAND || ereignis.getAction() == Action.PHYSICAL
                || werkzeuge == null) {
            return;
        }
        ItemStack stueck = ereignis.getItem();
        ItemMeta bauplan = stueck == null ? null : stueck.getItemMeta();
        if (bauplan == null || !bauplan.getPersistentDataContainer().has(WERKZEUGMARKE)) {
            return;
        }
        pruefeHand(ereignis.getPlayer());
    }

    // --- Gravur [07.12.2026, E5] ---------------------------------------------------------

    /** {@code /schmied gravur} - Farben, Preise, erlaubte Zeichen. */
    List<Component> gravurHilfe() {
        Gravurwerte w = gravur.werte();
        List<String> farben = new ArrayList<>();
        w.farben().forEach((name, aufpreis) -> farben.add(aufpreis > 0L
                ? name + " (+" + sprache.betrag(aufpreis) + ")" : name));
        return satz(SchmiedSatz.GRAVUR_HILFE, Einsatz.von("liste", String.join(", ", farben))
                .mit("preis", sprache.betrag(w.preis()))
                .mit("entfernen", sprache.betrag(w.entfernenPreis()))
                .mit("laenge", w.hoechstlaenge()));
    }

    /** Die Gravur-Knoepfe der Chatkarte: [Gravieren] schreibt vor, [Entfernen] bestaetigt. */
    private Component gravurknoepfe(Player wer, Gravurbuch.Stueck stueck) {
        Component zeile = Component.text(" ").append(sprache.eineZeile(
                        SchmiedSatz.KNOPF_GRAVIEREN, Einsatz.keine())
                .clickEvent(ClickEvent.suggestCommand("/schmied gravur ")));
        if (!stueck.graviert()) {
            return zeile;
        }
        Gravurbuch.Ergebnis ab = gravur.bieteEntfernen(stueck);
        merkeGravur(wer, new Gravurbuch.Angebot(Gravurbuch.Tat.ENTFERNEN, stueck, null, null,
                ab.preis()), ab);
        if (ab.bescheid() != Gravurbuch.Bescheid.GUT) {
            return zeile;
        }
        return zeile.append(Component.text(" ")).append(sprache.eineZeile(
                        SchmiedSatz.KNOPF_GRAVUR_ENTFERNEN,
                        Einsatz.von("preis", sprache.betrag(ab.preis())))
                .clickEvent(ClickEvent.runCommand("/schmied gravur "
                        + Schmiedeliste.VERBOTENER_MUSTERNAME + " " + BESTAETIGEN)));
    }

    /**
     * {@code gravur <farbe> <text...> [bestaetigen]} - ein Restargument, darum steht das
     * Bestaetigen als letztes Wort im Text. Ein Text, der selbst auf "bestaetigen" endet,
     * laesst sich so nicht gravieren - das ist der Preis der freien Eingabe.
     */
    List<Component> gravurBefehl(Entity wer, String farbe, String roh) {
        String text = Gravurbuch.genormt(roh);
        if (text.equals(BESTAETIGEN) || text.endsWith(" " + BESTAETIGEN)) {
            return graviere(wer, farbe, Gravurbuch.genormt(
                    text.substring(0, text.length() - BESTAETIGEN.length())));
        }
        return bieteGravur(wer, farbe, text);
    }

    /**
     * Wer stumm ist, graviert nichts [08.12.2026, F3] - leer heisst "darf sprechen". Im
     * Plugin die Strafwache; ab Werk ist niemand stumm.
     */
    private volatile java.util.function.Function<java.util.UUID, List<Component>> stumm =
            id -> List.of();

    /** Die Stummfrage hereingeben - einmal beim Start. */
    void gibStummfrage(java.util.function.Function<java.util.UUID, List<Component>> frage) {
        if (frage == null) {
            throw new IllegalArgumentException("Ohne Stummfrage gibt es keine");
        }
        this.stumm = frage;
    }

    /** Nennt den Preis einer Gravur und merkt ihn. */
    List<Component> bieteGravur(Entity wer, String farbe, String text) {
        List<Component> riegel = riegel(wer);
        if (riegel != null) {
            return riegel;
        }
        Player spieler = (Player) wer;
        List<Component> stummZeilen = stumm.apply(spieler.getUniqueId());
        if (!stummZeilen.isEmpty()) {
            return stummZeilen;
        }
        Gravurbuch.Stueck stueck = naht.liesGravur(spieler);
        Gravurbuch.Ergebnis e = gravur.bieteGravieren(stueck, farbe, text);
        merkeGravur(spieler, new Gravurbuch.Angebot(Gravurbuch.Tat.GRAVIEREN, stueck, farbe,
                text, e.preis()), e);
        if (e.bescheid() != Gravurbuch.Bescheid.GUT) {
            return gravurAbsage(e, stueck, farbe);
        }
        return satz(SchmiedSatz.GRAVUR_ANGEBOT, Einsatz.von("art", stueck.art())
                .mit("farbe", farbe).mit("text", text)
                .mit("preis", sprache.betrag(e.preis())));
    }

    /** Bezahlt das GENANNTE Gravurangebot - Farbe und Text muessen gleich sein. */
    List<Component> graviere(Entity wer, String farbe, String text) {
        List<Component> riegel = riegel(wer);
        if (riegel != null) {
            return riegel;
        }
        Player spieler = (Player) wer;
        Gravurbuch.Angebot angebot = gravurAngebote.remove(spieler.getUniqueId() + "/"
                + Gravurbuch.Tat.GRAVIEREN);
        // Auch beim Bestaetigen: Wer nach dem Angebot stumm wurde, graviert nicht mehr.
        List<Component> stummZeilen = stumm.apply(spieler.getUniqueId());
        if (!stummZeilen.isEmpty()) {
            return stummZeilen;
        }
        if (angebot == null || !farbe.equals(angebot.farbe())
                || !text.equals(angebot.text())) {
            return bieteGravur(spieler, farbe, text);
        }
        return bezahleGravur(spieler, angebot, () -> {
            naht.graviere(spieler, gravurName(farbe, text), sprache.eineZeile(
                            SchmiedSatz.GRAVUR_ZEILE, Einsatz.von("spieler", spieler.getName()))
                    .decoration(TextDecoration.ITALIC, false), spieler.getUniqueId());
            protokoll.info("Schmied: " + spieler.getName() + " (" + spieler.getUniqueId()
                    + ") graviert " + angebot.stueck().art() + " in " + farbe + ": \"" + text
                    + "\"");
            return SchmiedSatz.GRAVIERT;
        });
    }

    /** Der Name einer Gravur - {@link Farbtafel#gravurName}. */
    static Component gravurName(String farbe, String text) {
        return Farbtafel.gravurName(farbe, text);
    }

    /** {@code gravur entfernen} - nennt den Preis und merkt ihn. */
    List<Component> bieteGravurEntfernen(Entity wer) {
        List<Component> riegel = riegel(wer);
        if (riegel != null) {
            return riegel;
        }
        Player spieler = (Player) wer;
        Gravurbuch.Stueck stueck = naht.liesGravur(spieler);
        Gravurbuch.Ergebnis e = gravur.bieteEntfernen(stueck);
        merkeGravur(spieler, new Gravurbuch.Angebot(Gravurbuch.Tat.ENTFERNEN, stueck, null,
                null, e.preis()), e);
        if (e.bescheid() != Gravurbuch.Bescheid.GUT) {
            return gravurAbsage(e, stueck, null);
        }
        return satz(SchmiedSatz.GRAVUR_ANGEBOT_ENTFERNEN, Einsatz.von("art", stueck.art())
                .mit("preis", sprache.betrag(e.preis())));
    }

    /** {@code gravur entfernen bestaetigen}. */
    List<Component> entferneGravur(Entity wer) {
        List<Component> riegel = riegel(wer);
        if (riegel != null) {
            return riegel;
        }
        Player spieler = (Player) wer;
        Gravurbuch.Angebot angebot = gravurAngebote.remove(spieler.getUniqueId() + "/"
                + Gravurbuch.Tat.ENTFERNEN);
        if (angebot == null) {
            return bieteGravurEntfernen(spieler);
        }
        return bezahleGravur(spieler, angebot, () -> {
            naht.entgraviere(spieler);
            return SchmiedSatz.GRAVUR_ENTFERNT;
        });
    }

    private List<Component> bezahleGravur(Player spieler, Gravurbuch.Angebot angebot,
                                          Supplier<SchmiedSatz> tat) {
        Gravurbuch.Stueck jetzt = naht.liesGravur(spieler);
        Gravurbuch.Ergebnis e;
        try {
            e = gravur.bezahle(spieler.getUniqueId(), angebot, jetzt);
        } catch (Zug.Ungewiss fehler) {
            return ungewiss(spieler, "Gravur " + angebot.tat() + " " + jetzt.art() + " zu "
                    + angebot.preis() + " Mark", fehler);
        } catch (RuntimeException fehler) {
            protokoll.log(Level.WARNING, "Schmied: Gravur gestoert - "
                    + fehler.getClass().getSimpleName(), fehler);
            return satz(SchmiedSatz.GESTOERT, Einsatz.keine());
        }
        if (e.bescheid() == Gravurbuch.Bescheid.GUT) {
            return satz(tat.get(), Einsatz.von("art", jetzt.art())
                    .mit("preis", sprache.betrag(e.preis())));
        }
        if (e.bescheid() == Gravurbuch.Bescheid.NEUES_ANGEBOT) {
            List<Component> zeilen = new ArrayList<>(satz(SchmiedSatz.NEUES_ANGEBOT,
                    Einsatz.keine()));
            zeilen.addAll(angebot.tat() == Gravurbuch.Tat.GRAVIEREN
                    ? bieteGravur(spieler, angebot.farbe(), angebot.text())
                    : bieteGravurEntfernen(spieler));
            return zeilen;
        }
        return gravurAbsage(e, jetzt, angebot.farbe());
    }

    private void merkeGravur(Player wer, Gravurbuch.Angebot angebot,
                             Gravurbuch.Ergebnis ergebnis) {
        String schluessel = wer.getUniqueId() + "/" + angebot.tat();
        if (ergebnis.bescheid() == Gravurbuch.Bescheid.GUT) {
            gravurAngebote.put(schluessel, angebot);
        } else {
            gravurAngebote.remove(schluessel);
        }
    }

    /** Die Absage - der Text des Spielers wird NIE zurueckgespiegelt. */
    private List<Component> gravurAbsage(Gravurbuch.Ergebnis e, Gravurbuch.Stueck stueck,
                                         String farbe) {
        Einsatz art = Einsatz.von("art", stueck == null || stueck.art() == null ? ""
                : stueck.art());
        return switch (e.bescheid()) {
            case KEIN_GEGENSTAND -> satz(SchmiedSatz.KEIN_GEGENSTAND, Einsatz.keine());
            case LEIHGABE -> satz(SchmiedSatz.LEIHGABE, Einsatz.keine());
            case SPEZIALWERKZEUG -> satz(SchmiedSatz.SPEZIALWERKZEUG, Einsatz.keine());
            case NICHT_GRAVIERBAR -> satz(SchmiedSatz.GRAVUR_NICHT_GRAVIERBAR, art);
            case FREMDE_BESCHREIBUNG -> satz(SchmiedSatz.GRAVUR_FREMD, art);
            case UNGRAVIERT -> satz(SchmiedSatz.GRAVUR_UNGRAVIERT, art);
            case UNBEKANNTE_FARBE -> satz(SchmiedSatz.GRAVUR_FARBE, Einsatz.von("farbe",
                    farbe == null ? "" : farbe).mit("liste",
                    String.join(", ", gravur.werte().farben().keySet())));
            case OHNE_TEXT -> gravurHilfe();
            case ZU_LANG -> satz(SchmiedSatz.GRAVUR_ZU_LANG, Einsatz.von("laenge",
                    gravur.werte().hoechstlaenge()));
            case FALSCHE_ZEICHEN -> satz(SchmiedSatz.GRAVUR_ZEICHEN, Einsatz.keine());
            case STEUERSCHULD -> Steuerwache.kaufZeilen(sprache);
            case ZU_WENIG_GELD -> satz(SchmiedSatz.ZU_WENIG, Einsatz.von("preis",
                    sprache.betrag(e.preis())));
            // Kommen hier nicht vor; der Vollstaendigkeit halber ohne default.
            case GUT, NEUES_ANGEBOT -> satz(SchmiedSatz.NEUES_ANGEBOT, Einsatz.keine());
        };
    }

    private void merke(Player wer, Schmiedebuch.Tat tat, Schmiedebuch.Stueck stueck,
                       Schmiedebuch.Ergebnis ergebnis) {
        String schluessel = schluessel(wer.getUniqueId(), tat);
        if (ergebnis.bescheid() == Schmiedebuch.Bescheid.GUT) {
            angebote.put(schluessel, new Schmiedebuch.Angebot(tat, stueck, ergebnis.preis()));
        } else {
            angebote.remove(schluessel);
        }
    }

    private List<Component> absage(Schmiedebuch.Bescheid bescheid, Schmiedebuch.Stueck stueck,
                                   Schmiedebuch.Tat tat) {
        Einsatz art = Einsatz.von("art", stueck == null || stueck.art() == null ? ""
                : stueck.art());
        return switch (bescheid) {
            case AUS -> satz(SchmiedSatz.AUS, Einsatz.keine());
            case KEIN_GEGENSTAND -> satz(SchmiedSatz.KEIN_GEGENSTAND, Einsatz.keine());
            case LEIHGABE -> satz(SchmiedSatz.LEIHGABE, Einsatz.keine());
            case SPEZIALWERKZEUG -> satz(SchmiedSatz.SPEZIALWERKZEUG, Einsatz.keine());
            case OHNE_HALTBARKEIT -> satz(SchmiedSatz.OHNE_HALTBARKEIT, art);
            case UNZERBRECHLICH -> satz(SchmiedSatz.UNZERBRECHLICH, art);
            case UNBESCHAEDIGT -> satz(SchmiedSatz.UNBESCHAEDIGT, art);
            case OHNE_ZAEHLER -> satz(SchmiedSatz.OHNE_ZAEHLER, art);
            case STEUERSCHULD -> Steuerwache.kaufZeilen(sprache);
            // Kommen aus biete nicht vor; der Vollstaendigkeit halber ohne default.
            case GUT, NEUES_ANGEBOT, ZU_WENIG_GELD -> satz(SchmiedSatz.NEUES_ANGEBOT,
                    Einsatz.keine());
        };
    }

    private static String schluessel(UUID spieler, Schmiedebuch.Tat tat) {
        return spieler + "/" + tat;
    }

    // --- Die Naht ueber Bukkit ------------------------------------------------------------

    /** Die Naht ueber Bukkit - Haupthand, Haltbarkeit, Zaehler, Marken. */
    static Naht ueberBukkit() {
        return ueberBukkit(() -> "");
    }

    /** Die Naht mit Erfolgsklang (Schluessel als Text, leer = still). */
    static Naht ueberBukkit(Supplier<String> erfolgsklang) {
        return new Naht() {
            @Override
            public void erfolg(Player wer) {
                Ortsmenues.klinge(wer, erfolgsklang.get());
            }

            @Override
            public Schmiedebuch.Stueck lies(Player wer) {
                int platz = wer.getInventory().getHeldItemSlot();
                ItemStack stueck = wer.getInventory().getItemInMainHand();
                if (stueck.isEmpty()) {
                    return Schmiedebuch.Stueck.leer(platz);
                }
                ItemMeta bauplan = stueck.getItemMeta();
                int schaden = bauplan instanceof Damageable teil ? teil.getDamage() : 0;
                int zaehler = bauplan instanceof Repairable teil && teil.hasRepairCost()
                        ? teil.getRepairCost() : 0;
                boolean unzerbrechlich = bauplan != null && bauplan.isUnbreakable();
                boolean werkzeug = bauplan != null && bauplan.getPersistentDataContainer()
                        .has(WERKZEUGMARKE);
                return new Schmiedebuch.Stueck(stueck.getType().getKey().getKey(),
                        stueck.getType().getMaxDurability(), schaden, unzerbrechlich,
                        Leihgaben.istLeihgabe(stueck), werkzeug, zaehler, platz);
            }

            @Override
            public Ort ort(Player wer) {
                org.bukkit.Location stelle = wer.getLocation();
                return new Ort(stelle.getWorld(), stelle.getX(), stelle.getY(), stelle.getZ());
            }

            @Override
            public void repariere(Player wer) {
                ItemStack stueck = wer.getInventory().getItemInMainHand();
                if (stueck.getItemMeta() instanceof Damageable teil) {
                    teil.setDamage(0);
                    stueck.setItemMeta(teil);
                    wer.getInventory().setItemInMainHand(stueck);
                }
            }

            @Override
            public void setzeZaehlerZurueck(Player wer) {
                ItemStack stueck = wer.getInventory().getItemInMainHand();
                if (stueck.getItemMeta() instanceof Repairable teil) {
                    teil.setRepairCost(0);
                    stueck.setItemMeta(teil);
                    wer.getInventory().setItemInMainHand(stueck);
                }
            }

            @Override
            public Verzierungsbuch.Stueck liesZier(Player wer) {
                int platz = wer.getInventory().getHeldItemSlot();
                ItemStack stueck = wer.getInventory().getItemInMainHand();
                if (stueck.isEmpty()) {
                    return Verzierungsbuch.Stueck.leer(platz);
                }
                String muster = null;
                String material = null;
                boolean ruestung = stueck.getItemMeta() instanceof ArmorMeta;
                if (stueck.getItemMeta() instanceof ArmorMeta teil && teil.hasTrim()) {
                    ArmorTrim trim = teil.getTrim();
                    muster = RegistryAccess.registryAccess().getRegistry(RegistryKey.TRIM_PATTERN)
                            .getKeyOrThrow(trim.getPattern()).getKey();
                    material = RegistryAccess.registryAccess()
                            .getRegistry(RegistryKey.TRIM_MATERIAL)
                            .getKeyOrThrow(trim.getMaterial()).getKey();
                }
                return new Verzierungsbuch.Stueck(stueck.getType().getKey().getKey(), ruestung,
                        Leihgaben.istLeihgabe(stueck), muster, material, platz);
            }

            @Override
            public boolean kennt(String muster, String material) {
                return muster(muster) != null && material(material) != null;
            }

            @Override
            public int vorrat(Player wer, String gegenstand) {
                Material art = Material.matchMaterial(gegenstand);
                if (art == null || !art.isItem()) {
                    return 0;
                }
                ItemStack schlicht = new ItemStack(art);
                int zahl = 0;
                for (ItemStack s : wer.getInventory().getStorageContents()) {
                    if (s != null && s.isSimilar(schlicht)) {
                        zahl += s.getAmount();
                    }
                }
                return zahl;
            }

            @Override
            public void verziere(Player wer, String muster, String material, String gegenstand) {
                ItemStack stueck = wer.getInventory().getItemInMainHand();
                Material art = Material.matchMaterial(gegenstand);
                if (art != null && stueck.getItemMeta() instanceof ArmorMeta teil) {
                    // Dieselbe Regel wie beim Zaehlen: nur ein schlichtes Stueck.
                    wer.getInventory().removeItem(new ItemStack(art, 1));
                    teil.setTrim(new ArmorTrim(material(material), muster(muster)));
                    stueck.setItemMeta(teil);
                    wer.getInventory().setItemInMainHand(stueck);
                }
            }

            @Override
            public void entziere(Player wer) {
                ItemStack stueck = wer.getInventory().getItemInMainHand();
                if (stueck.getItemMeta() instanceof ArmorMeta teil) {
                    teil.setTrim(null);
                    stueck.setItemMeta(teil);
                    wer.getInventory().setItemInMainHand(stueck);
                }
            }

            @Override
            public boolean mitglied(Player wer) {
                return Mitgliedsfrage.istMitglied(wer);
            }

            @Override
            public Gravurbuch.Stueck liesGravur(Player wer) {
                int platz = wer.getInventory().getHeldItemSlot();
                ItemStack stueck = wer.getInventory().getItemInMainHand();
                if (stueck.isEmpty()) {
                    return Gravurbuch.Stueck.leer(platz);
                }
                ItemMeta bauplan = stueck.getItemMeta();
                boolean graviert = bauplan != null && bauplan.getPersistentDataContainer()
                        .has(GRAVURMARKE);
                boolean werkzeug = bauplan != null && bauplan.getPersistentDataContainer()
                        .has(WERKZEUGMARKE);
                boolean lore = bauplan != null && bauplan.hasLore();
                return new Gravurbuch.Stueck(stueck.getType().getKey().getKey(),
                        stueck.getType().getMaxDurability(), Leihgaben.istLeihgabe(stueck),
                        werkzeug, lore, graviert, platz);
            }

            @Override
            public void graviere(Player wer, Component name, Component zeile, UUID von) {
                ItemStack stueck = wer.getInventory().getItemInMainHand();
                ItemMeta bauplan = stueck.getItemMeta();
                if (bauplan == null) {
                    return;
                }
                bauplan.customName(name);
                bauplan.lore(List.of(zeile));
                bauplan.getPersistentDataContainer().set(GRAVURMARKE,
                        PersistentDataType.STRING, von.toString());
                stueck.setItemMeta(bauplan);
                wer.getInventory().setItemInMainHand(stueck);
            }

            @Override
            public void entgraviere(Player wer) {
                ItemStack stueck = wer.getInventory().getItemInMainHand();
                ItemMeta bauplan = stueck.getItemMeta();
                if (bauplan == null) {
                    return;
                }
                bauplan.customName(null);
                bauplan.lore(null);
                bauplan.getPersistentDataContainer().remove(GRAVURMARKE);
                stueck.setItemMeta(bauplan);
                wer.getInventory().setItemInMainHand(stueck);
            }

            @Override
            public String marke(Player wer) {
                ItemMeta bauplan = wer.getInventory().getItemInMainHand().getItemMeta();
                return bauplan == null ? null : bauplan.getPersistentDataContainer()
                        .get(WERKZEUGMARKE, PersistentDataType.STRING);
            }

            @Override
            public void entferneHand(Player wer, String marke) {
                if (marke != null && marke.equals(marke(wer))) {
                    wer.getInventory().setItemInMainHand(null);
                }
            }

            @Override
            public boolean platz(Player wer) {
                return wer.getInventory().firstEmpty() >= 0;
            }

            @Override
            public void gib(Player wer, String marke, String aussehen, String name,
                            String text) {
                // Grundstoff Papier: nicht setzbar, ohne eigene Funktion - das Aussehen
                // kommt aus dem Modell der Art.
                ItemStack stueck = new ItemStack(Werkzeugschutz.WERKZEUGSTOFF);
                ItemMeta bauplan = stueck.getItemMeta();
                bauplan.customName(Component.text(name)
                        .decoration(TextDecoration.ITALIC, false));
                bauplan.lore(List.of(Component.text(text)
                        .decoration(TextDecoration.ITALIC, false)));
                bauplan.setMaxStackSize(1);
                Material bild = Material.matchMaterial(aussehen);
                if (bild != null && bild.isItem()) {
                    bauplan.setItemModel(bild.getKey());
                }
                bauplan.getPersistentDataContainer().set(WERKZEUGMARKE,
                        PersistentDataType.STRING, marke);
                stueck.setItemMeta(bauplan);
                wer.getInventory().addItem(stueck).values().forEach(rest ->
                        wer.getWorld().dropItemNaturally(wer.getLocation(), rest));
            }

            private TrimPattern muster(String name) {
                return RegistryAccess.registryAccess().getRegistry(RegistryKey.TRIM_PATTERN)
                        .get(NamespacedKey.minecraft(name));
            }

            private TrimMaterial material(String name) {
                return RegistryAccess.registryAccess().getRegistry(RegistryKey.TRIM_MATERIAL)
                        .get(NamespacedKey.minecraft(name));
            }
        };
    }

    // --- Senden ---------------------------------------------------------------------------

    private List<Component> satz(SchmiedSatz satz, Einsatz werte) {
        return sprache.bau(satz, 1L, werte);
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
