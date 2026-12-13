package de.freimarken.paper;

import de.freimarken.kern.Auktion;
import de.freimarken.kern.Auktionshaus;
import de.freimarken.kern.Auktionskopf;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Das Menue des Auktionators [12.12.2026, H44b] - die Figur mit {@code menue: auktion}. Die
 * Seiten zeigen die laufenden Auktionen, die eigenen und die mit eigenem Hoechstgebot, je
 * Seite {@link #JE_SEITE} Koepfe aus der Kopfabfrage (nie die Ware selbst, mit LIMIT). Ein
 * Klick auf eine Auktion fuehrt zu ihrer Seite (der Bestaetigung); deren Knoepfe TIPPEN
 * {@code /auktion bieten} bzw. {@code zurueckziehen} - gebucht wird nur dort. Die Knoepfe
 * "Einstellen" tippen {@code /auktion einstellen <stunden>}, der Befehl fragt den Preis im
 * Eingabefenster. "Abholen" tippt {@code /laden abholfach}.
 *
 * <p>Seitennamen: {@code l:<n>} laufend, {@code e:<n>} eigene, {@code g:<n>} Gebote (Seite von
 * 0 an), {@code a:<kennung>} eine Auktion; alles andere ist die erste Seite der laufenden.
 */
final class Auktionmenue {

    static final String START = Figurmenue.START;
    static final String LAUFEND = "l:";
    static final String EIGENE = "e:";
    static final String GEBOTE = "g:";
    static final String AUKTION = "a:";
    /** Koepfe je Seite: vier Reihen. */
    static final int JE_SEITE = 36;
    /** Die Reihe der Einstellknoepfe - eine Reihe, so viele Laufzeiten wie Faecher. */
    static final int REIHE_EINSTELLEN = 36;

    private final Supplier<Auktionshaus> haus;
    private final Sprache sprache;
    private final Supplier<Instant> uhr;

    Auktionmenue(Supplier<Auktionshaus> haus, Sprache sprache, Supplier<Instant> uhr) {
        if (haus == null || sprache == null || uhr == null) {
            throw new IllegalArgumentException("Das Auktionsmenue braucht Haus, Sprache, Uhr");
        }
        this.haus = haus;
        this.sprache = sprache;
        this.uhr = uhr;
    }

    /** Die Naht zum Ortsmenue: Zeichnen oder - bei Stoerung - eine Zeile im Chat. */
    Ortsmenues.Ortsseite alsOrtsseite() {
        return (wer, figur, seite) -> {
            Optional<Menuetafel> tafel = seite(wer.getUniqueId(), seite);
            if (tafel.isEmpty()) {
                sprache.bau(AuktionSatz.GESTOERT, 1L, Einsatz.keine()).forEach(wer::sendMessage);
                return null;
            }
            return tafel.get();
        };
    }

    /** Eine Seite fuer diesen Spieler - leer bei einer Stoerung. */
    Optional<Menuetafel> seite(UUID wer, String seite) {
        Auktionshaus h = haus.get();
        if (h == null) {
            return Optional.empty();
        }
        try {
            Instant jetzt = uhr.get();
            String s = seite == null ? "" : seite;
            if (s.startsWith(AUKTION)) {
                Optional<Auktion> a = kennung(s.substring(AUKTION.length())).flatMap(h::lies);
                if (a.isPresent() && !a.get().vorbei(jetzt)) {
                    return Optional.of(auktion(wer, h, a.get(), jetzt));
                }
                return Optional.of(liste(wer, h, LAUFEND, 0, jetzt));
            }
            for (String art : List.of(LAUFEND, EIGENE, GEBOTE)) {
                if (s.startsWith(art)) {
                    return Optional.of(liste(wer, h, art, nummer(s.substring(art.length())),
                            jetzt));
                }
            }
            return Optional.of(liste(wer, h, LAUFEND, 0, jetzt));
        } catch (RuntimeException fehler) {
            return Optional.empty();
        }
    }

    private static Optional<UUID> kennung(String text) {
        try {
            return Optional.of(UUID.fromString(text));
        } catch (IllegalArgumentException kaputt) {
            return Optional.empty();
        }
    }

    private static int nummer(String text) {
        return text.matches("[0-9]{1,4}") ? Integer.parseInt(text) : 0;
    }

    /** Eine Liste: Koepfe, darunter die Einstellknoepfe, unten Reiter und Blaettern. */
    private Menuetafel liste(UUID wer, Auktionshaus h, String art, int nr, Instant jetzt) {
        UUID einsteller = EIGENE.equals(art) ? wer : null;
        UUID bieter = GEBOTE.equals(art) ? wer : null;
        // Einer mehr als die Seite: so weiss die Seite, ob es eine naechste gibt.
        List<Auktionskopf> koepfe = h.koepfe(jetzt, einsteller, bieter, nr * JE_SEITE,
                JE_SEITE + 1);
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        int fach = 0;
        for (Auktionskopf k : koepfe.subList(0, Math.min(JE_SEITE, koepfe.size()))) {
            e.add(new Menuetafel.Eintrag(fach++, AuktionSatz.MENUE_AUKTION_NAME,
                    k.sofortkauf() > 0L ? AuktionSatz.MENUE_AUKTION_SOFORT_ERKLAERUNG
                            : AuktionSatz.MENUE_AUKTION_ERKLAERUNG,
                    k.art(), new Menuetafel.Ziel.Seite(AUKTION + k.kennung()),
                    werte(h, k, jetzt)));
        }
        if (koepfe.isEmpty()) {
            e.add(new Menuetafel.Eintrag(13, AuktionSatz.MENUE_LEER_NAME,
                    AuktionSatz.MENUE_LEER_ERKLAERUNG, "barrier", new Menuetafel.Ziel.Nichts(),
                    Einsatz.keine()));
        }
        int knopf = REIHE_EINSTELLEN;
        for (int stunden : h.werte().laufzeitenStunden()) {
            e.add(new Menuetafel.Eintrag(knopf++, AuktionSatz.MENUE_EINSTELLEN_NAME,
                    AuktionSatz.MENUE_EINSTELLEN_ERKLAERUNG, "writable_book",
                    new Menuetafel.Ziel.Befehl("auktion einstellen " + stunden),
                    Einsatz.von("stunden", stunden).mit("gebuehr",
                            sprache.betrag(h.werte().einstellgebuehr()))));
        }
        if (nr > 0) {
            e.add(new Menuetafel.Eintrag(45, AuktionSatz.MENUE_VORHER_NAME,
                    AuktionSatz.MENUE_BLAETTERN_ERKLAERUNG, "arrow",
                    new Menuetafel.Ziel.Seite(art + (nr - 1)), Einsatz.keine()));
        }
        e.add(new Menuetafel.Eintrag(47, AuktionSatz.MENUE_LAUFEND_NAME,
                AuktionSatz.MENUE_LAUFEND_ERKLAERUNG, "gold_ingot",
                new Menuetafel.Ziel.Seite(LAUFEND + 0), Einsatz.keine()));
        e.add(new Menuetafel.Eintrag(48, AuktionSatz.MENUE_EIGENE_NAME,
                AuktionSatz.MENUE_EIGENE_ERKLAERUNG, "chest",
                new Menuetafel.Ziel.Seite(EIGENE + 0), Einsatz.keine()));
        e.add(new Menuetafel.Eintrag(49, AuktionSatz.MENUE_GEBOTE_NAME,
                AuktionSatz.MENUE_GEBOTE_ERKLAERUNG, "emerald",
                new Menuetafel.Ziel.Seite(GEBOTE + 0), Einsatz.keine()));
        e.add(new Menuetafel.Eintrag(50, AuktionSatz.MENUE_ABHOLEN_NAME,
                AuktionSatz.MENUE_ABHOLEN_ERKLAERUNG, "barrel",
                new Menuetafel.Ziel.Befehl("laden abholfach"), Einsatz.keine()));
        if (koepfe.size() > JE_SEITE) {
            e.add(new Menuetafel.Eintrag(53, AuktionSatz.MENUE_WEITER_NAME,
                    AuktionSatz.MENUE_BLAETTERN_ERKLAERUNG, "arrow",
                    new Menuetafel.Ziel.Seite(art + (nr + 1)), Einsatz.keine()));
        }
        return new Menuetafel(AuktionSatz.MENUE_TITEL, 6, e);
    }

    private Einsatz werte(Auktionshaus h, Auktionskopf k, Instant jetzt) {
        Einsatz e = Einsatz.von("ware", k.beschriftung())
                .mit("nr", AuktionBefehle.nr(k.kennung()))
                .mit("gebot", k.bieter() == null ? "-" : sprache.betrag(k.gebot()))
                .mit("naechstes", sprache.betrag(h.naechstesGebot(k)))
                .mit("stunden", AuktionBefehle.reststunden(k.ende(), jetzt));
        return k.sofortkauf() > 0L ? e.mit("sofort", sprache.betrag(k.sofortkauf())) : e;
    }

    /**
     * Die Seite einer Auktion - die Bestaetigung: Bieten (das naechste Mindestgebot) und
     * Sofortkauf fuer andere, Zurueckziehen fuer den Einsteller (nur ohne Gebot).
     */
    private Menuetafel auktion(UUID wer, Auktionshaus h, Auktion a, Instant jetzt) {
        Auktionskopf k = Auktionskopf.von(a);
        String ware = k.beschriftung();
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        e.add(new Menuetafel.Eintrag(4, AuktionSatz.MENUE_AUKTION_NAME,
                k.sofortkauf() > 0L ? AuktionSatz.MENUE_AUKTION_SOFORT_ERKLAERUNG
                        : AuktionSatz.MENUE_AUKTION_ERKLAERUNG,
                k.art(), new Menuetafel.Ziel.Nichts(), werte(h, k, jetzt)));
        if (wer.equals(a.einsteller())) {
            if (a.bieter() == null) {
                e.add(new Menuetafel.Eintrag(11, AuktionSatz.MENUE_RUECKZUG_NAME,
                        AuktionSatz.MENUE_RUECKZUG_ERKLAERUNG, "red_concrete",
                        new Menuetafel.Ziel.Befehl("auktion zurueckziehen " + a.kennung()),
                        Einsatz.von("ware", ware)));
            }
        } else if (!wer.equals(a.bieter())) {
            long naechstes = h.naechstesGebot(a);
            boolean sofortErreicht = a.sofortkauf() > 0L && naechstes >= a.sofortkauf();
            if (!sofortErreicht) {
                e.add(new Menuetafel.Eintrag(11, AuktionSatz.MENUE_BIETEN_NAME,
                        AuktionSatz.MENUE_BIETEN_ERKLAERUNG, "lime_concrete",
                        new Menuetafel.Ziel.Befehl("auktion bieten " + a.kennung() + " "
                                + naechstes),
                        Einsatz.von("gebot", sprache.betrag(naechstes)).mit("ware", ware)));
            }
            if (a.sofortkauf() > 0L) {
                e.add(new Menuetafel.Eintrag(13, AuktionSatz.MENUE_SOFORT_NAME,
                        AuktionSatz.MENUE_SOFORT_ERKLAERUNG, "emerald_block",
                        new Menuetafel.Ziel.Befehl("auktion bieten " + a.kennung() + " "
                                + a.sofortkauf()),
                        Einsatz.von("sofort", sprache.betrag(a.sofortkauf()))
                                .mit("ware", ware)));
            }
        }
        e.add(new Menuetafel.Eintrag(15, AuktionSatz.MENUE_ZURUECK_NAME,
                AuktionSatz.MENUE_BLAETTERN_ERKLAERUNG, "arrow",
                new Menuetafel.Ziel.Seite(LAUFEND + 0), Einsatz.keine()));
        return new Menuetafel(AuktionSatz.MENUE_TITEL, 3, e);
    }
}
