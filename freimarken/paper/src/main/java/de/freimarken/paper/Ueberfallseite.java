package de.freimarken.paper;

import de.freimarken.kern.Gegnerbuch;
import de.freimarken.kern.Gegnerwerte;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.entity.Player;

/**
 * DIE SEITE "UEBERFAELLE" [13.12.2026, R49 Bahn G] an der Jaeger-Figur - dem
 * Lockmittel-Haendler ({@code menue: lockmittel}, Forsttor). Dessen Startseite bekommt
 * einen Knopf ({@link #mitKnopf}); die Seite selbst zeigt je Ueberfallwelt, ob die
 * persoenliche Beute bereit ist, ruht oder dort gerade ein Ueberfall laeuft, dazu die
 * Regeln aus gegner.yml {@code ueberfall}. Nur lesen - ein Ueberfall beginnt mit der
 * Flasche, nicht hier.
 *
 * <p>[R49b G49b] Dazu der eigene Dorfretter-Stand (Siege des Spielers, naechste Titelstufe)
 * und der Rueckfall-Befehl {@code /ueberfall}, der DIESELBE Rechnung im Chat zeigt
 * ({@link #imChat}). Die Siege liest die Ablage - eine Datenbankfrage, nie im Hauptfaden:
 * Die Seite zeigt den zuletzt gelesenen Stand (geholt beim Oeffnen der Startseite der Figur,
 * also vor dem Klick) und frischt ihn im Nebenfaden auf.
 */
final class Ueberfallseite {

    /** Die Seiten dieser Tafel beginnen so - alles andere gehoert der Figur. */
    static final String SEITE = "uf:";
    static final String START = SEITE + "start";
    /** Das Fach des Knopfes auf der Startseite der Figur (vierte Reihe, Mitte). */
    static final int KNOPF = 31;
    /** Das Fach des eigenen Dorfretter-Standes [R49b G49b] (dritte Reihe, links der Regeln). */
    static final int STAND = 20;
    /** Faecher der Welten. */
    static final int[] FAECHER = {10, 11, 12, 13, 14, 15, 16};

    private final Supplier<Gegnerwerte> werte;
    private final Supplier<Gegnerbuch> buch;
    private final Ueberfallwache.Welten welten;
    private final Predicate<String> laeuftIn;
    private final Supplier<Instant> jetzt;
    private final Supplier<ZoneId> zone;
    private final IntSupplier laufende;
    private final Ueberfallwache.Planer planer;
    private final Logger log;
    /** Der zuletzt gelesene Dorfretter-Stand je Spieler [R49b G49b]. */
    private final Map<UUID, Stand> staende = new ConcurrentHashMap<>();
    /** Der Stand ist so lange frisch (Sekunden) - danach liest der naechste Aufruf neu. */
    static final long FRISCH_SEKUNDEN = 20L;
    /** Mehr Spieler merkt sich die Seite nicht - dann beginnt sie von vorn. */
    static final int SPEICHER = 512;

    /** [R50 A50] {@code ab} im Stand, wenn die Leiter fuer Ueberfaelle keine Stufe hat. */
    static final int OHNE_LEITER = -1;

    /**
     * Der Dorfretter-Stand: Siege und die naechste Stufe ({@code ab}, 0 = keine mehr,
     * {@link #OHNE_LEITER} = es gibt gar keine).
     */
    record Stand(int siege, int ab, Instant gelesen) {
        int noch() {
            return Math.max(0, ab - siege);
        }
    }

    Ueberfallseite(Supplier<Gegnerwerte> werte, Supplier<Gegnerbuch> buch,
                   Ueberfallwache.Welten welten, Predicate<String> laeuftIn,
                   IntSupplier laufende, Ueberfallwache.Planer planer, Supplier<Instant> jetzt,
                   Supplier<ZoneId> zone, Logger log) {
        this.werte = werte;
        this.buch = buch;
        this.welten = welten;
        this.laeuftIn = laeuftIn == null ? welt -> false : laeuftIn;
        this.laufende = laufende;
        this.planer = planer == null ? Ueberfallwache.Planer.SOFORT : planer;
        this.jetzt = jetzt;
        this.zone = zone;
        this.log = log == null ? Logger.getLogger("Ueberfallseite") : log;
    }

    /** Die Seite (jede {@code uf:}-Seite zeichnet die eine Tafel). */
    Menuetafel seite(Player wer, String seite) {
        Gegnerwerte.Ueberfallwerte u = werte.get().ueberfall();
        List<Menuetafel.Eintrag> eintraege = new ArrayList<>();
        int i = 0;
        for (String welt : u.welten().stream().sorted().toList()) {
            if (i >= FAECHER.length) {
                break;
            }
            Satz stand = stand(welt, u);
            String gegenstand = stand == UeberfallSatz.MENUE_WELT_BEREIT ? "lime_dye"
                    : stand == UeberfallSatz.MENUE_WELT_BELEGT ? "red_dye" : "gray_dye";
            eintraege.add(new Menuetafel.Eintrag(FAECHER[i++], UeberfallSatz.MENUE_WELT_NAME,
                    stand, gegenstand, new Menuetafel.Ziel.Nichts(),
                    Einsatz.von("welt", welten.anzeige(welt))));
        }
        eintraege.add(new Menuetafel.Eintrag(22, UeberfallSatz.MENUE_REGEL_NAME,
                UeberfallSatz.MENUE_REGEL_ERKLAERUNG, "book", new Menuetafel.Ziel.Nichts(),
                Einsatz.von("umkreis", u.pruefRadius()).mit("hoechstens",
                        u.hoechstensGleichzeitig()).mit("laufen", laufende.getAsInt())
                        .mit("mindest", u.spielerSchadenMindestProzent())));
        // [R49b G49b] Der eigene Stand: der letzte gelesene, der Nebenfaden frischt auf.
        if (wer != null) {
            Stand s = staende.get(wer.getUniqueId());
            auffrischen(wer.getUniqueId(), null);
            eintraege.add(new Menuetafel.Eintrag(STAND, UeberfallSatz.MENUE_STAND_NAME,
                    s == null ? UeberfallSatz.MENUE_STAND_LIEST
                            : s.ab() < 0 ? UeberfallSatz.MENUE_STAND_OHNE
                            : s.ab() > 0 ? UeberfallSatz.MENUE_STAND_NAECHSTE
                            : UeberfallSatz.MENUE_STAND_HOECHSTE,
                    "emerald", new Menuetafel.Ziel.Nichts(),
                    s == null ? Einsatz.keine() : Einsatz.von("siege", s.siege())
                            .mit("ab", s.ab()).mit("noch", s.noch())));
        }
        eintraege.add(new Menuetafel.Eintrag(KNOPF, UeberfallSatz.MENUE_ZURUECK_NAME,
                UeberfallSatz.MENUE_ZURUECK_ERKLAERUNG, "arrow",
                new Menuetafel.Ziel.Seite(Figurmenue.START), Einsatz.keine()));
        return new Menuetafel(UeberfallSatz.MENUE_TITEL, 4, eintraege);
    }

    /** Wie die persoenliche Beute in dieser Welt steht. */
    Satz stand(String welt, Gegnerwerte.Ueberfallwerte u) {
        if (laeuftIn.test(welt)) {
            return UeberfallSatz.MENUE_WELT_BELEGT;
        }
        Gegnerbuch b = buch.get();
        if (b == null) {
            return UeberfallSatz.MENUE_WELT_RUHT;
        }
        return switch (b.platz(Ueberfallwache.auftritt(welt, u), jetzt.get(), zone.get())) {
            case FREI -> UeberfallSatz.MENUE_WELT_BEREIT;
            case BELEGT -> UeberfallSatz.MENUE_WELT_BELEGT;
            default -> UeberfallSatz.MENUE_WELT_RUHT;
        };
    }

    /**
     * Die Startseite der Figur mit dem Knopf "Ueberfaelle" - nur wenn sie vier Reihen hat
     * und das Fach frei ist; sonst unveraendert (auch {@code null}).
     */
    Menuetafel mitKnopf(Menuetafel tafel, Player wer) {
        if (wer != null) {
            // Der Stand wird gelesen, solange der Spieler noch die Startseite sieht.
            auffrischen(wer.getUniqueId(), null);
        }
        if (tafel == null || tafel.zeilen() < 4
                || tafel.eintraege().stream().anyMatch(e -> e.fach() == KNOPF)) {
            return tafel;
        }
        List<Menuetafel.Eintrag> alle = new ArrayList<>(tafel.eintraege());
        alle.add(new Menuetafel.Eintrag(KNOPF, UeberfallSatz.MENUE_KNOPF_NAME,
                UeberfallSatz.MENUE_KNOPF_ERKLAERUNG, "crossbow",
                new Menuetafel.Ziel.Seite(START), Einsatz.keine()));
        return new Menuetafel(tafel.titel(), tafel.zeilen(), alle, tafel.titelwerte());
    }

    // ------------------------------------------------------------------ Stand [R49b G49b]

    /**
     * Die Leiter {@code titel.arten.<ueberfall.art>}: die kleinste Stufe ueber {@code siege},
     * 0 = keine weitere (die hoechste ist erreicht). [R50 A50] {@link #OHNE_LEITER} (-1), wenn
     * es gar keine Stufe gibt - das ist nicht "hoechste Stufe".
     */
    static int naechsteStufe(Gegnerwerte w, int siege) {
        if (w.titel().arten().getOrDefault(w.ueberfall().art(), List.of()).isEmpty()) {
            return OHNE_LEITER;
        }
        int ab = 0;
        for (Gegnerwerte.Titelstufe s : w.titel().arten()
                .getOrDefault(w.ueberfall().art(), List.of())) {
            if (s.ab() > siege && (ab == 0 || s.ab() < ab)) {
                ab = s.ab();
            }
        }
        return ab;
    }

    /** Der zuletzt gelesene Stand - oder null. */
    Stand stand(UUID wer) {
        return staende.get(wer);
    }

    /**
     * Liest den Stand im Nebenfaden (nie im Hauptfaden: die Siege stehen in der Datenbank) und
     * legt ihn ab, wenn der alte aelter ist als {@link #FRISCH_SEKUNDEN}. {@code fertig} (kann
     * null sein) bekommt im Hauptfaden den Stand - oder null, wenn er sich nicht lesen liess.
     */
    void auffrischen(UUID wer, Consumer<Stand> fertig) {
        Stand alt = staende.get(wer);
        Instant nun = jetzt.get();
        if (alt != null && fertig == null
                && alt.gelesen().plusSeconds(FRISCH_SEKUNDEN).isAfter(nun)) {
            return;
        }
        Gegnerbuch b = buch.get();
        if (b == null) {
            if (fertig != null) {
                planer.danach(() -> fertig.accept(null));
            }
            return;
        }
        planer.nebenher(() -> {
            Stand neu = null;
            try {
                Gegnerwerte w = werte.get();
                int siege = b.ablage().siegeArten(wer, Set.of(w.ueberfall().art()));
                neu = new Stand(siege, naechsteStufe(w, siege), nun);
                if (staende.size() >= SPEICHER) {
                    staende.clear();
                }
                staende.put(wer, neu);
            } catch (RuntimeException fehler) {
                log.log(Level.WARNING, "Ueberfaelle: Stand von " + wer + " nicht gelesen ("
                        + fehler.getClass().getSimpleName() + ").", fehler);
            }
            Stand fertigStand = neu;
            if (fertig != null) {
                planer.danach(() -> fertig.accept(fertigStand));
            }
        });
    }

    /**
     * DIE SEITE IM CHAT [R49b G49b] - {@code /ueberfall}: Kopf, je Ueberfallwelt eine Zeile
     * (bereit, ruht, laeuft), die Regeln, dann der eigene Dorfretter-Stand (im Nebenfaden
     * gelesen, die Zeile folgt im Hauptfaden). Dieselbe Rechnung wie {@link #seite}. Gesendet
     * wird durch {@code senden} - die EINE Sendestelle des Befehls.
     */
    void imChat(UUID wer, BiConsumer<Satz, Einsatz> senden) {
        Gegnerwerte.Ueberfallwerte u = werte.get().ueberfall();
        List<String> welt = u.welten().stream().sorted().toList();
        if (!u.an() || welt.isEmpty()) {
            senden.accept(UeberfallSatz.CHAT_LEER, Einsatz.keine());
            return;
        }
        senden.accept(UeberfallSatz.CHAT_KOPF, Einsatz.keine());
        for (String name : welt) {
            Satz stand = stand(name, u);
            Satz zeile = stand == UeberfallSatz.MENUE_WELT_BEREIT ? UeberfallSatz.CHAT_WELT_BEREIT
                    : stand == UeberfallSatz.MENUE_WELT_BELEGT ? UeberfallSatz.CHAT_WELT_BELEGT
                    : UeberfallSatz.CHAT_WELT_RUHT;
            senden.accept(zeile, Einsatz.von("welt", welten.anzeige(name)));
        }
        senden.accept(UeberfallSatz.CHAT_REGEL, Einsatz.von("umkreis", u.pruefRadius())
                .mit("hoechstens", u.hoechstensGleichzeitig()).mit("laufen", laufende.getAsInt())
                .mit("mindest", u.spielerSchadenMindestProzent()));
        // Hier IMMER frisch lesen: Wer den Befehl tippt, will den heutigen Stand.
        staende.remove(wer);
        auffrischen(wer, s -> {
            Satz zeile = s == null ? UeberfallSatz.CHAT_STAND_STOERUNG
                    : s.ab() < 0 ? UeberfallSatz.CHAT_STAND_OHNE
                    : s.ab() > 0 ? UeberfallSatz.CHAT_STAND_NAECHSTE
                    : UeberfallSatz.CHAT_STAND_HOECHSTE;
            senden.accept(zeile, s == null ? Einsatz.keine() : Einsatz.von("siege", s.siege())
                    .mit("ab", s.ab()).mit("noch", s.noch()));
        });
    }
}
