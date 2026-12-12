package de.freimarken.paper;

import de.freimarken.kern.Drachenbuch;
import de.freimarken.kern.Drachenwerte;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.LongFunction;

/**
 * Das Menue des Drachenwarts [11.12.2026, E40, Plan Anhang B] - die Ortsseite des Menues
 * {@code drachenflug}. Ohne Freischaltung: der Knopf zur Freischaltung (Goldmark) und seine
 * Ja-Seite. Mit: je Route dieser Flugstelle ein Knopf (Ziel, Preis, Dauer) und die Ja-Seite
 * des Flugs. Gebucht wird auf der Ja-Seite selbst wie beim Stallmeister; der Preis steht im
 * Seitennamen, und ein anderer Preis im Buch heisst NEUES_ANGEBOT.
 *
 * <p>Die Entscheidung haengt nicht an Bukkit: {@link #seite} bekommt Naehe, Chat und den
 * Abflug als Fragen herein.
 */
final class Drachenmenue {

    static final String START = Figurmenue.START;
    /** Die Bestaetigung der Freischaltung. */
    static final String FREI = "df";
    /** Ja zur Freischaltung: {@code dfj:<preis>}. */
    static final String FREI_JA = "dfj:";
    /** Die Bestaetigung eines Flugs: {@code dr:<route>}. */
    static final String ROUTE = "dr:";
    /** Ja zum Flug: {@code drj:<route>:<preis>}. */
    static final String FLUG_JA = "drj:";
    private static final String ZAHL = "[0-9]{1,18}";

    /** Ein Satz in den Chat des Spielers. */
    @FunctionalInterface
    interface Sager {
        void sag(Satz satz, Einsatz werte);
    }

    /** Der Abflug - im Plugin {@link Drachenflug#fliege}; sagt selbst, was nicht geht. */
    @FunctionalInterface
    interface Abflug {
        void fliege(Drachenwerte.Route route);
    }

    private final Drachenbuch buch;
    private final LongFunction<String> mark;
    private final LongFunction<String> goldmark;

    Drachenmenue(Drachenbuch buch, LongFunction<String> mark, LongFunction<String> goldmark) {
        this.buch = java.util.Objects.requireNonNull(buch, "buch");
        this.mark = java.util.Objects.requireNonNull(mark, "mark");
        this.goldmark = java.util.Objects.requireNonNull(goldmark, "goldmark");
    }

    /** Die Bukkit-Naht: Naehe zur Figur, Chat, Abflug. */
    Ortsmenues.Ortsseite alsOrtsseite(Function<String, org.bukkit.World> weltVon,
                                      Sprache sprache, Drachenflug flug) {
        return (wer, figur, seite) -> seite(wer.getUniqueId(), figur, seite,
                () -> Stallmenue.nahGenug(wer.getLocation(), weltVon.apply(figur.welt()),
                        figur.x(), figur.y(), figur.z(), buch.werte().reichweite()),
                (satz, einsatz) -> sprache.bau(satz, 1L, einsatz).forEach(wer::sendMessage),
                route -> {
                    wer.closeInventory();
                    flug.fliege(wer, route);
                });
    }

    /**
     * Eine Seite fuer diesen Spieler - oder {@code null}, wenn eine Absage im Chat steht
     * oder der Flug beginnt. Ein unbekannter Seitenname zeichnet die Startseite.
     */
    Menuetafel seite(UUID wer, Figurenliste.Figur figur, String seite, BooleanSupplier nah,
                     Sager sag, Abflug abflug) {
        Drachenwerte w = buch.werte();
        if (!w.an()) {
            sag.sag(DrachenSatz.AUS, Einsatz.keine());
            return null;
        }
        String s = seite == null ? START : seite;
        boolean frei;
        try {
            frei = buch.istFrei(wer);
        } catch (RuntimeException fehler) {
            sag.sag(DrachenSatz.GESTOERT, Einsatz.keine());
            return null;
        }
        if (s.equals(FREI)) {
            Drachenbuch.Ergebnis a = buch.biete(wer);
            return a.bescheid() == Drachenbuch.Bescheid.GUT ? freiJa(a.preis())
                    : start(figur, w, frei);
        }
        if (s.startsWith(FREI_JA)) {
            String zahl = s.substring(FREI_JA.length());
            if (!zahl.matches(ZAHL)) {
                return start(figur, w, frei);
            }
            if (!nah.getAsBoolean()) {
                sag.sag(DrachenSatz.FERN, Einsatz.von("reichweite", w.reichweite()));
                return null;
            }
            Drachenbuch.Ergebnis a;
            try {
                a = buch.schalteFrei(wer, Long.parseLong(zahl));
            } catch (RuntimeException fehler) {
                sag.sag(DrachenSatz.GESTOERT, Einsatz.keine());
                return null;
            }
            switch (a.bescheid()) {
                case GUT -> {
                    sag.sag(DrachenSatz.FREIGESCHALTET, Einsatz.von("preis",
                            goldmark.apply(a.preis())));
                    return start(figur, w, true);
                }
                case SCHON_FREI -> {
                    return start(figur, w, true);
                }
                case NEUES_ANGEBOT -> {
                    sag.sag(DrachenSatz.NEUES_ANGEBOT, Einsatz.von("preis",
                            goldmark.apply(a.preis())));
                    return freiJa(a.preis());
                }
                case STEUERSCHULD -> sag.sag(DrachenSatz.STEUERSCHULD, Einsatz.keine());
                case ZU_WENIG_GOLDMARK -> sag.sag(DrachenSatz.ZU_WENIG_GOLDMARK,
                        Einsatz.von("preis", goldmark.apply(a.preis())));
                case AUS -> sag.sag(DrachenSatz.AUS, Einsatz.keine());
                default -> { }
            }
            return null;
        }
        if (s.startsWith(ROUTE) || s.startsWith(FLUG_JA)) {
            boolean ja = s.startsWith(FLUG_JA);
            String[] t = s.substring(ja ? FLUG_JA.length() : ROUTE.length()).split(":", -1);
            Optional<Drachenwerte.Route> route = routeHier(w, figur, t[0]);
            if (route.isEmpty() || (ja && (t.length != 2 || !t[1].matches(ZAHL)))
                    || (!ja && t.length != 1)) {
                return start(figur, w, frei);
            }
            if (!frei) {
                sag.sag(DrachenSatz.GESPERRT, Einsatz.keine());
                return start(figur, w, false);
            }
            Drachenwerte.Route r = route.get();
            if (!ja) {
                return flugJa(r);
            }
            if (!nah.getAsBoolean()) {
                sag.sag(DrachenSatz.FERN, Einsatz.von("reichweite", w.reichweite()));
                return null;
            }
            if (Long.parseLong(t[1]) != r.preis()) {
                sag.sag(DrachenSatz.NEUES_ANGEBOT, Einsatz.von("preis", mark.apply(r.preis())));
                return flugJa(r);
            }
            abflug.fliege(r);
            return null;
        }
        return start(figur, w, frei);
    }

    /** Die Route mit dieser Kennung - nur, wenn sie von DIESER Flugstelle in IHRER Welt abgeht. */
    static Optional<Drachenwerte.Route> routeHier(Drachenwerte w, Figurenliste.Figur figur,
                                                 String id) {
        Drachenwerte.Route r = w.routen().get(id);
        if (r == null || !r.figur().equals(figur.id()) || !r.welt().equals(figur.welt())) {
            return Optional.empty();
        }
        return Optional.of(r);
    }

    /** Die Routen dieser Flugstelle in ihrer Welt - sortiert, hoechstens 45 (fuenf Zeilen). */
    static List<Drachenwerte.Route> routenHier(Drachenwerte w, Figurenliste.Figur figur) {
        return w.routenVon(figur.id()).stream().filter(r -> r.welt().equals(figur.welt()))
                .limit(45).toList();
    }

    private Menuetafel start(Figurenliste.Figur figur, Drachenwerte w, boolean frei) {
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        if (!frei) {
            e.add(new Menuetafel.Eintrag(13, DrachenSatz.MENUE_FREI_NAME,
                    DrachenSatz.MENUE_FREI_ERKLAERUNG, "dragon_egg",
                    new Menuetafel.Ziel.Seite(FREI), Einsatz.von("preis",
                    goldmark.apply(w.freischaltGoldmark()))));
            return new Menuetafel(DrachenSatz.MENUE_TITEL, 3, e);
        }
        List<Drachenwerte.Route> routen = routenHier(w, figur);
        if (routen.isEmpty()) {
            e.add(new Menuetafel.Eintrag(13, DrachenSatz.MENUE_KEINE_NAME,
                    DrachenSatz.MENUE_KEINE_ERKLAERUNG, "barrier", new Menuetafel.Ziel.Nichts(),
                    Einsatz.keine()));
            return new Menuetafel(DrachenSatz.MENUE_TITEL, 3, e);
        }
        int fach = 0;
        for (Drachenwerte.Route r : routen) {
            e.add(new Menuetafel.Eintrag(fach++, DrachenSatz.MENUE_ROUTE_NAME,
                    DrachenSatz.MENUE_ROUTE_ERKLAERUNG, r.gegenstand(),
                    new Menuetafel.Ziel.Seite(ROUTE + r.id()), Einsatz.von("ziel", r.name())
                    .mit("preis", mark.apply(r.preis())).mit("sekunden", r.sekunden())));
        }
        int zeilen = Math.max(1, (routen.size() + 8) / 9);
        return new Menuetafel(DrachenSatz.MENUE_TITEL, zeilen, e);
    }

    private Menuetafel freiJa(long preis) {
        return new Menuetafel(DrachenSatz.MENUE_TITEL, 3, List.of(new Menuetafel.Eintrag(13,
                DrachenSatz.MENUE_FREI_JA_NAME, DrachenSatz.MENUE_FREI_JA_ERKLAERUNG,
                "lime_wool", new Menuetafel.Ziel.Seite(FREI_JA + preis),
                Einsatz.von("preis", goldmark.apply(preis)))));
    }

    private Menuetafel flugJa(Drachenwerte.Route r) {
        return new Menuetafel(DrachenSatz.MENUE_TITEL, 3, List.of(new Menuetafel.Eintrag(13,
                DrachenSatz.MENUE_FLUG_JA_NAME, DrachenSatz.MENUE_FLUG_JA_ERKLAERUNG,
                "lime_wool", new Menuetafel.Ziel.Seite(FLUG_JA + r.id() + ":" + r.preis()),
                Einsatz.von("ziel", r.name()).mit("preis", mark.apply(r.preis())))));
    }
}
