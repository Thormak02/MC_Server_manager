package de.freimarken.paper;

import de.freimarken.kern.Bannerform;
import de.freimarken.kern.Wappen;
import de.freimarken.kern.Wappenablage;
import de.freimarken.kern.Wappenbuch;
import de.freimarken.kern.Wappenfarbe;
import de.freimarken.kern.Wappenwerte;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.LongFunction;
import java.util.function.Supplier;

/**
 * Das Menue des Wappenmeisters [09.12.2026, E6, A6] - die Ortsseite des Menues
 * {@code wappenrolle}. Drei Lagen: kein Entwurf (nur Grundfarbe), Entwurf (Zeichen dazu
 * und weg, verwerfen, eintragen), eingetragen (das Wappen oben links daneben). Der Entwurf
 * ist frei; Eintragen kostet Goldmark (mit Prunk) und laeuft ueber eine Ja-Seite.
 *
 * <p>Gebucht wird auf der Ja-Seite selbst (wie beim Stallmeister). Ihr Name traegt den
 * gezeigten Preis ({@code wj:eintragen:<preis>}); er muss gleich dem gemerkten Angebot des
 * Wappenbuchs sein, sonst kommt NEUES_ANGEBOT und die Bestaetigung neu - nichts gebucht.
 * Ein Doppelklick bucht nie zweimal: Das erste Eintragen verbraucht das Angebot. Jede
 * Ja-Seite prueft zuerst die Reichweite.
 *
 * <p>Die Entscheidung haengt nicht an Bukkit: {@link #seite(UUID, String, String,
 * BooleanSupplier, Sager)} bekommt die Naehe als Frage und den Chat als Sager. Die
 * Bukkit-Naht ist {@link #alsOrtsseite}.
 */
final class Wappenmenue {

    static final String START = Figurmenue.START;
    /** Die Grundfarbenwahl; {@code wg:<farbe>} setzt sie. */
    static final String GRUND = "wg";
    static final String GRUND_SETZEN = "wg:";
    /** Die Formwahl fuer ein neues Zeichen. */
    static final String ZEICHEN = "wz";
    /** Ein Zeichen dazu: {@code wz:<form>:<farbe>}. */
    static final String ZEICHEN_DAZU = "wz:";
    /** Die Farbwahl zu einer Form: {@code wf:<form>}. */
    static final String FORM = "wf:";
    /** Das oberste Zeichen weg. */
    static final String WEG = "wm";
    /** Den Entwurf verwerfen. */
    static final String VERWERFEN = "wv";
    /** Die Bestaetigung des Eintragens. */
    static final String EINTRAGEN = "we";
    /** Ja zum Eintragen: {@code wj:eintragen:<preis>}. */
    static final String EINTRAGEN_JA = "wj:eintragen:";
    /** Die Bestaetigung eines Banners (nur mit eingetragenem Wappen). */
    static final String BANNER = "wb";
    /** Ja zum Banner: {@code wj:banner:<preis>}. */
    static final String BANNER_JA = "wj:banner:";
    private static final String ZAHL = "[0-9]{1,18}";

    /** Ein Satz in den Chat des Spielers. */
    @FunctionalInterface
    interface Sager {
        void sag(Satz satz, Einsatz werte);
    }

    /** Was die Seiten zeichnen: Figur, Entwurf, eingetragenes Wappen, Werte. */
    record Lage(String figur, Optional<Wappen> entwurf, Optional<Wappen> eingetragen,
                Wappenwerte werte) {
    }

    private final Wappenbuch buch;
    private final Supplier<Wappenwerte> werte;
    private final LongFunction<String> gold;
    private final BiFunction<Satz, Einsatz, String> wort;
    private final Wappenbanner<?> banner;
    private final Consumer<String> klage;
    private final Wappensperre sperre;

    /**
     * @param gold       ein Betrag in Goldmark als Text ({@code sprache::goldmark})
     * @param wort       ein WORT als Text ({@code sprache::wort}) - Farben und Formen
     * @param banner     welche Formen im Spiel zu legen sind - die anderen blendet das Menue
     *                   aus, und ein Wappen mit einer solchen gibt kein Banner
     * @param klage      eine Zeile ins Protokoll (Stoerung, ungewisse Zahlung)
     * @param sperre     die Wartesperre nach einem ungewissen Banner [A20]
     */
    Wappenmenue(Wappenbuch buch, Supplier<Wappenwerte> werte, LongFunction<String> gold,
                BiFunction<Satz, Einsatz, String> wort, Wappenbanner<?> banner,
                Consumer<String> klage, Wappensperre sperre) {
        this.buch = java.util.Objects.requireNonNull(buch, "buch");
        this.werte = java.util.Objects.requireNonNull(werte, "werte");
        this.gold = java.util.Objects.requireNonNull(gold, "gold");
        this.wort = java.util.Objects.requireNonNull(wort, "wort");
        this.banner = java.util.Objects.requireNonNull(banner, "banner");
        this.klage = java.util.Objects.requireNonNull(klage, "klage");
        this.sperre = java.util.Objects.requireNonNull(sperre, "sperre");
    }

    /**
     * Die Bukkit-Naht: Spieler, Figur und Welt zu Naehe, Platz, Banner und Chat.
     * {@code muster} ist dasselbe Wappenbanner wie im Bau, mit den Mustern der Registry.
     */
    Ortsmenues.Ortsseite alsOrtsseite(Function<String, org.bukkit.World> weltVon,
                                      Sprache sprache,
                                      Wappenbanner<org.bukkit.block.banner.PatternType> muster) {
        return (wer, figur, seite) -> seite(wer.getUniqueId(), figur.name(), seite,
                () -> Bankfachfenster.nahGenug(wer.getLocation(), new org.bukkit.Location(
                        weltVon.apply(figur.welt()), figur.x() + 0.5, figur.y(),
                        figur.z() + 0.5)),
                () -> java.util.Arrays.stream(wer.getInventory().getStorageContents())
                        .anyMatch(stueck -> stueck == null || stueck.isEmpty()),
                wappen -> wer.getInventory().addItem(Wappenbanner.gegenstand(muster, wappen,
                        wer.getUniqueId(), sprache.bau(WappenSatz.BANNER_LORE, 1L,
                                Einsatz.von("name", wer.getName())))).values()
                        .forEach(rest -> wer.getWorld().dropItem(wer.getLocation(), rest)),
                (satz, einsatz) -> sprache.bau(satz, 1L, einsatz).forEach(wer::sendMessage));
    }

    private Lage lage(UUID wer, String figur) {
        Optional<Wappen> eingetragen = buch.eingetragen(wer).map(Wappenablage.Eintrag::wappen);
        return new Lage(figur, buch.entwurf(wer), eingetragen, werte.get());
    }

    /**
     * Eine Seite fuer diesen Spieler - oder {@code null}, wenn eine Absage im Chat steht.
     * Ein unbekannter oder kaputter Seitenname zeichnet die Startseite.
     */
    Menuetafel seite(UUID wer, String figur, String seite, BooleanSupplier nah,
                     BooleanSupplier platz, Consumer<Wappen> gib, Sager sag) {
        String s = seite == null ? START : seite;
        if (s.equals(GRUND)) {
            return farben(lage(wer, figur), GRUND_SETZEN, START, null);
        }
        if (s.startsWith(GRUND_SETZEN)) {
            String farbe = s.substring(GRUND_SETZEN.length());
            if (Wappenfarbe.zu(farbe).isPresent()) {
                buch.grund(wer, farbe);
            }
            return start(lage(wer, figur));
        }
        if (s.equals(ZEICHEN)) {
            Lage lage = lage(wer, figur);
            return lage.entwurf().isPresent() ? formen(lage) : start(lage);
        }
        if (s.startsWith(FORM)) {
            Lage lage = lage(wer, figur);
            Optional<Bannerform> form = form(s.substring(FORM.length()));
            if (form.isEmpty() || lage.entwurf().isEmpty()) {
                return start(lage);
            }
            return farben(lage, ZEICHEN_DAZU + form.get().schluessel() + ":", ZEICHEN,
                    form.get());
        }
        if (s.startsWith(ZEICHEN_DAZU)) {
            String[] t = s.substring(ZEICHEN_DAZU.length()).split(":", -1);
            if (t.length != 2 || form(t[0]).isEmpty() || Wappenfarbe.zu(t[1]).isEmpty()) {
                return start(lage(wer, figur));
            }
            Wappenbuch.Bescheid b = buch.zeichenDazu(wer, t[0], t[1]);
            if (b != Wappenbuch.Bescheid.ENTWURF) {
                sage(sag, b, 0L);
            }
            return start(lage(wer, figur));
        }
        if (s.equals(WEG)) {
            buch.letztesWeg(wer);
            return start(lage(wer, figur));
        }
        if (s.equals(VERWERFEN)) {
            buch.verwerfen(wer);
            return start(lage(wer, figur));
        }
        if (s.equals(EINTRAGEN)) {
            Lage lage = lage(wer, figur);
            Wappenbuch.Entscheid a = buch.bieteEintragen(wer);
            if (a.bescheid() != Wappenbuch.Bescheid.ANGEBOT) {
                return absage(sag, wer, a);
            }
            return eintragenJa(lage, a);
        }
        if (s.startsWith(EINTRAGEN_JA)) {
            String zahl = s.substring(EINTRAGEN_JA.length());
            if (!zahl.matches(ZAHL)) {
                return start(lage(wer, figur));
            }
            if (!nah.getAsBoolean()) {
                sag.sag(WappenSatz.FERN, Einsatz.keine());
                return null;
            }
            long gezeigt = Long.parseLong(zahl);
            OptionalLong gemerkt = buch.eintragAngebot(wer);
            if (gemerkt.isEmpty()) {
                sage(sag, Wappenbuch.Bescheid.KEIN_ANGEBOT, 0L);
                return start(lage(wer, figur));
            }
            if (gemerkt.getAsLong() != gezeigt) {
                return neuGefragt(sag, wer, figur);
            }
            Wappenbuch.Entscheid a = buch.trageEin(wer);
            if (a.bescheid() == Wappenbuch.Bescheid.EINGETRAGEN) {
                sage(sag, a.bescheid(), a.preis());
                return start(lage(wer, figur));
            }
            if (a.bescheid() == Wappenbuch.Bescheid.NEUES_ANGEBOT) {
                sage(sag, a.bescheid(), a.preis());
                return eintragenJa(lage(wer, figur), a);
            }
            return absage(sag, wer, a);
        }
        if (s.equals(BANNER)) {
            // DIE WARTESPERRE [A20] vor dem neuen Angebot - sonst stuende gleich nach einem
            // ungewissen Banner die naechste Ja-Seite da.
            if (wartet(wer, sag)) {
                return null;
            }
            Lage lage = lage(wer, figur);
            if (lage.eingetragen().isPresent() && !banner.legbar(lage.eingetragen().get())) {
                sage(sag, Wappenbuch.Bescheid.UNBEKANNT, 0L);
                return start(lage);
            }
            Wappenbuch.Entscheid a = buch.bieteBanner(wer);
            if (a.bescheid() != Wappenbuch.Bescheid.ANGEBOT) {
                return absage(sag, wer, a);
            }
            return bannerJa(lage, a);
        }
        if (s.startsWith(BANNER_JA)) {
            String zahl = s.substring(BANNER_JA.length());
            if (!zahl.matches(ZAHL)) {
                return start(lage(wer, figur));
            }
            // DIE WARTESPERRE [A20] auch an der Tat: eine Ja-Seite von vorher bucht nicht.
            if (wartet(wer, sag)) {
                return null;
            }
            if (!nah.getAsBoolean()) {
                sag.sag(WappenSatz.FERN, Einsatz.keine());
                return null;
            }
            Lage lage = lage(wer, figur);
            if (lage.eingetragen().isPresent() && !banner.legbar(lage.eingetragen().get())) {
                sage(sag, Wappenbuch.Bescheid.UNBEKANNT, 0L);
                return start(lage);
            }
            OptionalLong gemerkt = buch.bannerAngebot(wer);
            if (gemerkt.isEmpty()) {
                sage(sag, Wappenbuch.Bescheid.KEIN_ANGEBOT, 0L);
                return start(lage);
            }
            if (gemerkt.getAsLong() != Long.parseLong(zahl)) {
                Wappenbuch.Entscheid neu = buch.bieteBanner(wer);
                if (neu.bescheid() != Wappenbuch.Bescheid.ANGEBOT) {
                    return absage(sag, wer, neu);
                }
                sage(sag, Wappenbuch.Bescheid.NEUES_ANGEBOT, neu.preis());
                return bannerJa(lage, neu);
            }
            // PLATZ VOR GELD: banner(platz) sagt KEIN_PLATZ, bevor die Kasse gefragt wird.
            Wappenbuch.Entscheid a = buch.banner(wer, platz.getAsBoolean());
            if (a.bescheid() == Wappenbuch.Bescheid.BANNER_BEZAHLT) {
                gib.accept(a.wappen().orElseThrow());
                sage(sag, a.bescheid(), a.preis());
                return start(lage(wer, figur));
            }
            if (a.bescheid() == Wappenbuch.Bescheid.NEUES_ANGEBOT) {
                sage(sag, a.bescheid(), a.preis());
                return bannerJa(lage, a);
            }
            if (a.bescheid() == Wappenbuch.Bescheid.ZAHLUNG_UNGEWISS) {
                // Vielleicht gebucht: die Sperre beginnt und schreibt die EINE Zeile (Banner,
                // Preis, Fehlertyp) - darum nicht ueber absage, die klagte ein zweites Mal.
                sperre.ungewiss(wer, "Banner " + gold.apply(a.preis()),
                        a.stoerung().orElseThrow());
                sage(sag, a.bescheid(), a.preis());
                return null;
            }
            return absage(sag, wer, a);
        }
        return start(lage(wer, figur));
    }

    /** Wartet dieser Spieler nach einem ungewissen Banner [A20]? Dann steht der Satz da. */
    private boolean wartet(UUID wer, Sager sag) {
        long sekunden = sperre.rest(wer);
        if (sekunden <= 0L) {
            return false;
        }
        sag.sag(WappenSatz.WARTE, Einsatz.von("sekunden", sekunden));
        return true;
    }

    /** Der Preis im Ja-Knopf ist nicht der gemerkte: neu fragen, nichts buchen. */
    private Menuetafel neuGefragt(Sager sag, UUID wer, String figur) {
        Wappenbuch.Entscheid a = buch.bieteEintragen(wer);
        if (a.bescheid() != Wappenbuch.Bescheid.ANGEBOT) {
            return absage(sag, wer, a);
        }
        sage(sag, Wappenbuch.Bescheid.NEUES_ANGEBOT, a.preis());
        return eintragenJa(lage(wer, figur), a);
    }

    private static Optional<Bannerform> form(String schluessel) {
        return Bannerform.ausSchluessel(schluessel);
    }

    /**
     * Das Wort einer Form - EIN Schalter ohne Vorgabezweig: eine neue Form ohne Wort bricht
     * die Uebersetzung hier. Jede Anzeige einer Form geht ueber diese Methode.
     */
    static WappenSatz wort(Bannerform form) {
        return switch (form) {
            case STREIFEN_OBEN -> WappenSatz.FORMWORT_STREIFEN_OBEN;
            case STREIFEN_UNTEN -> WappenSatz.FORMWORT_STREIFEN_UNTEN;
            case STREIFEN_LINKS -> WappenSatz.FORMWORT_STREIFEN_LINKS;
            case STREIFEN_RECHTS -> WappenSatz.FORMWORT_STREIFEN_RECHTS;
            case BALKEN -> WappenSatz.FORMWORT_BALKEN;
            case PFAHL -> WappenSatz.FORMWORT_PFAHL;
            case KREUZ -> WappenSatz.FORMWORT_KREUZ;
            case SCHRAEGKREUZ -> WappenSatz.FORMWORT_SCHRAEGKREUZ;
            case SCHRAEG_LINKS -> WappenSatz.FORMWORT_SCHRAEG_LINKS;
            case SCHRAEG_RECHTS -> WappenSatz.FORMWORT_SCHRAEG_RECHTS;
            case RAND -> WappenSatz.FORMWORT_RAND;
            case KREIS -> WappenSatz.FORMWORT_KREIS;
            case RAUTE -> WappenSatz.FORMWORT_RAUTE;
            case HALB_OBEN -> WappenSatz.FORMWORT_HALB_OBEN;
            case HALB_UNTEN -> WappenSatz.FORMWORT_HALB_UNTEN;
            case HALB_LINKS -> WappenSatz.FORMWORT_HALB_LINKS;
            case HALB_RECHTS -> WappenSatz.FORMWORT_HALB_RECHTS;
            case DREIECK_OBEN -> WappenSatz.FORMWORT_DREIECK_OBEN;
            case DREIECK_UNTEN -> WappenSatz.FORMWORT_DREIECK_UNTEN;
        };
    }

    /**
     * Das Wort einer Farbe. Die Farben sind eine LISTE (Wappenfarbe.ALLE), darum kann der
     * Uebersetzer hier nicht zaehlen; eine neue Farbe ohne Wort wirft mit ihrem Namen, und
     * die Probe 31ka-63 geht jede Farbe der Liste durch.
     */
    static WappenSatz wort(Wappenfarbe.Farbe farbe) {
        return switch (farbe.name()) {
            case "white" -> WappenSatz.FARBWORT_WHITE;
            case "orange" -> WappenSatz.FARBWORT_ORANGE;
            case "magenta" -> WappenSatz.FARBWORT_MAGENTA;
            case "light_blue" -> WappenSatz.FARBWORT_LIGHT_BLUE;
            case "yellow" -> WappenSatz.FARBWORT_YELLOW;
            case "lime" -> WappenSatz.FARBWORT_LIME;
            case "pink" -> WappenSatz.FARBWORT_PINK;
            case "gray" -> WappenSatz.FARBWORT_GRAY;
            case "light_gray" -> WappenSatz.FARBWORT_LIGHT_GRAY;
            case "cyan" -> WappenSatz.FARBWORT_CYAN;
            case "purple" -> WappenSatz.FARBWORT_PURPLE;
            case "blue" -> WappenSatz.FARBWORT_BLUE;
            case "brown" -> WappenSatz.FARBWORT_BROWN;
            case "green" -> WappenSatz.FARBWORT_GREEN;
            case "red" -> WappenSatz.FARBWORT_RED;
            case "black" -> WappenSatz.FARBWORT_BLACK;
            default -> throw new IllegalArgumentException("Wappenfarbe ohne Wort: "
                    + farbe.name());
        };
    }

    /** Die Grundfarbe eines Wappens als Wort [A18, Vorschau am Schild]. */
    String grundwort(Wappen w) {
        return farbwort(w.grund());
    }

    /** Ob jedes Zeichen dieses Wappens im Spiel zu legen ist [A18]. */
    boolean legbar(Wappen w) {
        return banner.legbar(w);
    }

    /** Die Farbe als Text - der Name ist schon geprueft (Wappen, Liste). */
    private String farbwort(String name) {
        return wort.apply(wort(Wappenfarbe.zu(name).orElseThrow(
                () -> new IllegalArgumentException("Unbekannte Wappenfarbe: " + name))),
                Einsatz.keine());
    }

    private String formwort(Bannerform form) {
        return wort.apply(wort(form), Einsatz.keine());
    }

    /**
     * Der Satz zu einem Bescheid des Wappenbuchs - fuer JEDEN Bescheid ausser ENTWURF und
     * ANGEBOT (die zeichnen nur die Seite). Die Steuerschuld sagt der vorhandene
     * Steuersatz.
     */
    static Satz satz(Wappenbuch.Bescheid b) {
        return switch (b) {
            case AUS -> WappenSatz.AUS;
            case KEIN_ENTWURF -> WappenSatz.KEIN_ENTWURF;
            case UNBEKANNT -> WappenSatz.UNBEKANNT;
            case ZU_VIELE_ZEICHEN -> WappenSatz.ZU_VIELE_ZEICHEN;
            case KEIN_ANGEBOT -> WappenSatz.KEIN_ANGEBOT;
            case NEUES_ANGEBOT -> WappenSatz.NEUES_ANGEBOT;
            case STEUERSCHULD -> MarkSatz.STEUERSCHULD_KAUF;
            case UNVERAENDERT -> WappenSatz.UNVERAENDERT;
            case BELEGT -> WappenSatz.BELEGT;
            case ZU_WENIG_GOLDMARK -> WappenSatz.ZU_WENIG_GOLDMARK;
            case KEIN_PLATZ -> WappenSatz.KEIN_PLATZ;
            case KEIN_WAPPEN -> WappenSatz.KEIN_WAPPEN;
            case EINGETRAGEN -> WappenSatz.EINGETRAGEN;
            case BANNER_BEZAHLT -> WappenSatz.BANNER_BEZAHLT;
            case SCHILD_BEZAHLT -> WappenSatz.SCHILD_BEZAHLT;
            case SCHILD_GETAUSCHT -> WappenSatz.SCHILD_GETAUSCHT;
            case ZAHLUNG_UNGEWISS -> WappenSatz.ZAHLUNG_UNGEWISS;
            case GESTOERT -> WappenSatz.GESTOERT;
            case ENTWURF, ANGEBOT -> throw new IllegalArgumentException(b
                    + " zeichnet nur die Seite");
        };
    }

    private void sage(Sager sag, Wappenbuch.Bescheid b, long preis) {
        Satz satz = satz(b);
        sag.sag(satz, satz.platzhalter().contains("preis")
                ? Einsatz.von("preis", gold.apply(preis)) : Einsatz.keine());
    }

    /** Eine Absage des Buchs in den Chat (Stoerung auch ins Protokoll); nichts gezeichnet. */
    private Menuetafel absage(Sager sag, UUID wer, Wappenbuch.Entscheid a) {
        a.stoerung().ifPresent(fehler -> klage.accept("Wappenrolle: " + a.bescheid()
                + " fuer " + wer + " - " + fehler.getClass().getSimpleName() + ": "
                + fehler.getMessage()));
        sage(sag, a.bescheid(), a.preis());
        return null;
    }

    // --- Die Seiten -----------------------------------------------------------------------

    private static Menuetafel.Eintrag e(int fach, Satz name, Satz erklaerung, String ding,
                                        Menuetafel.Ziel ziel, Einsatz werte) {
        return new Menuetafel.Eintrag(fach, name, erklaerung, ding, ziel, werte);
    }

    private static Menuetafel.Ziel zu(String seite) {
        return new Menuetafel.Ziel.Seite(seite);
    }

    private static Menuetafel.Ziel nichts() {
        return new Menuetafel.Ziel.Nichts();
    }

    private static Menuetafel.Eintrag schliessen(int fach) {
        return e(fach, MenueSatz.ORT_SCHLIESSEN_NAME, MenueSatz.ORT_SCHLIESSEN_ERKLAERUNG,
                "barrier", new Menuetafel.Ziel.Schliessen(), Einsatz.keine());
    }

    private static Menuetafel.Eintrag zurueck(int fach, String seite) {
        return e(fach, MenueSatz.FG_ZURUECK_NAME, MenueSatz.FG_ZURUECK_ERKLAERUNG, "arrow",
                zu(seite), Einsatz.keine());
    }

    private static Menuetafel tafel(String figur, int zeilen, List<Menuetafel.Eintrag> e) {
        return new Menuetafel(MenueSatz.FG_TITEL, zeilen, e, Einsatz.von("name", figur));
    }

    /** Die Zeichen als Lore-Text in Woertern, von unten nach oben - "-" ohne Zeichen. */
    String zeichen(Wappen w) {
        if (w.zeichen().isEmpty()) {
            return "-";
        }
        List<String> teile = new ArrayList<>();
        for (Wappen.Zeichen eines : w.zeichen()) {
            teile.add(wort.apply(WappenSatz.ZEICHENWORT, Einsatz.von("form",
                    formwort(eines.form())).mit("farbe", farbwort(eines.farbe()))));
        }
        return String.join(", ", teile);
    }

    /**
     * Die Startseite: oben das eingetragene Wappen (Fach 3) und der Entwurf (Fach 5) als
     * Banner der Grundfarbe mit den Zeichen als Text; darunter die Knoepfe der Lage.
     */
    Menuetafel start(Lage lage) {
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        lage.eingetragen().ifPresent(w -> e.add(e(3, WappenSatz.EINGETRAGEN_NAME,
                WappenSatz.EINGETRAGEN_ERKLAERUNG, w.grund() + "_banner", nichts(),
                Einsatz.von("grund", farbwort(w.grund())).mit("zeichen", zeichen(w)))));
        int hoechstens = lage.werte().hoechstensZeichen();
        if (lage.entwurf().isEmpty()) {
            e.add(e(5, WappenSatz.LEER_NAME, WappenSatz.LEER_ERKLAERUNG, "white_banner",
                    nichts(), Einsatz.keine()));
        } else {
            Wappen w = lage.entwurf().get();
            e.add(e(5, WappenSatz.ENTWURF_NAME, WappenSatz.ENTWURF_ERKLAERUNG,
                    w.grund() + "_banner", nichts(), Einsatz.von("grund", farbwort(w.grund()))
                            .mit("zeichen", zeichen(w)).mit("stand", w.zeichen().size())
                            .mit("hoechstens", hoechstens)));
        }
        e.add(e(10, WappenSatz.GRUND_NAME, WappenSatz.GRUND_ERKLAERUNG, "white_wool",
                zu(GRUND), Einsatz.keine()));
        if (lage.entwurf().isPresent()) {
            Wappen w = lage.entwurf().get();
            if (w.zeichen().size() < hoechstens) {
                e.add(e(11, WappenSatz.ZEICHEN_NAME, WappenSatz.ZEICHEN_ERKLAERUNG,
                        "flower_banner_pattern", zu(ZEICHEN), Einsatz.von("stand",
                                w.zeichen().size()).mit("hoechstens", hoechstens)
                                .mit("gewoehnlich", lage.werte().gewoehnlichBis())));
            }
            if (!w.zeichen().isEmpty()) {
                e.add(e(12, WappenSatz.WEG_NAME, WappenSatz.WEG_ERKLAERUNG, "shears",
                        zu(WEG), Einsatz.keine()));
            }
            e.add(e(14, WappenSatz.VERWERFEN_NAME, WappenSatz.VERWERFEN_ERKLAERUNG,
                    "lava_bucket", zu(VERWERFEN), Einsatz.keine()));
            if (lage.werte().an()) {
                e.add(e(16, WappenSatz.EINTRAGEN_NAME, WappenSatz.EINTRAGEN_ERKLAERUNG,
                        "writable_book", zu(EINTRAGEN), Einsatz.keine()));
            }
        }
        if (lage.werte().an() && lage.eingetragen().isPresent()
                && banner.legbar(lage.eingetragen().get())) {
            e.add(e(20, WappenSatz.BANNER_NAME, WappenSatz.BANNER_ERKLAERUNG,
                    lage.eingetragen().get().grund() + "_banner", zu(BANNER),
                    Einsatz.von("preis", gold.apply(lage.werte().bannerStueck()))));
        }
        e.add(schliessen(22));
        return tafel(lage.figur(), 3, e);
    }

    /**
     * Die 16 Farben in zwei Zeilen zu acht. {@code vorsilbe} + Farbe ist das Ziel; mit
     * {@code form} ist es die Farbe eines Zeichens (Farbstoff), sonst der Grund (Wolle).
     */
    Menuetafel farben(Lage lage, String vorsilbe, String zurueck, Bannerform form) {
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        List<Wappenfarbe.Farbe> alle = Wappenfarbe.ALLE;
        for (int i = 0; i < alle.size() && i < 16; i++) {
            String farbe = alle.get(i).name();
            Einsatz werte = Einsatz.von("farbe", wort.apply(wort(alle.get(i)),
                    Einsatz.keine()));
            int fach = (i < 8 ? 9 : 18) + 1 + (i % 8);
            e.add(e(fach, WappenSatz.FARBE_NAME, form == null ? WappenSatz.FARBE_ERKLAERUNG
                            : WappenSatz.ZEICHENFARBE_ERKLAERUNG,
                    farbe + (form == null ? "_wool" : "_dye"), zu(vorsilbe + farbe),
                    form == null ? werte : werte.mit("form", formwort(form))));
        }
        e.add(zurueck(27, zurueck));
        e.add(schliessen(31));
        return tafel(lage.figur(), 4, e);
    }

    /** Die Formen, die im Spiel zu legen sind - je eine Taste, bis zu 27. */
    Menuetafel formen(Lage lage) {
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        int i = 0;
        for (Bannerform form : Bannerform.values()) {
            if (!banner.verfuegbar(form) || i >= 27) {
                continue;
            }
            e.add(e(9 + i, WappenSatz.FORM_NAME, WappenSatz.FORM_ERKLAERUNG, "white_banner",
                    zu(FORM + form.schluessel()), Einsatz.von("form", formwort(form))));
            i++;
        }
        e.add(zurueck(36, START));
        e.add(schliessen(40));
        return tafel(lage.figur(), 5, e);
    }

    /** Die Bestaetigung des Eintragens: Vorschau, Preis inkl. Prunk, Ja mit dem Preis. */
    Menuetafel eintragenJa(Lage lage, Wappenbuch.Entscheid a) {
        Wappen w = a.wappen().orElseThrow();
        long betrag = a.preis();
        Menuetafel.Eintrag sache = e(4, a.aenderung() ? WappenSatz.AENDERN_NAME
                        : WappenSatz.NEU_NAME, WappenSatz.BESTAETIGUNG_ERKLAERUNG,
                w.grund() + "_banner", nichts(), Einsatz.von("preis", gold.apply(betrag))
                        .mit("grund", farbwort(w.grund())).mit("zeichen", zeichen(w))
                        .mit("prunk", w.prunkEbenen(lage.werte().gewoehnlichBis())));
        return ja(lage, sache, betrag, EINTRAGEN_JA + betrag, START);
    }

    /** Die Bestaetigung eines Banners: das eingetragene Wappen, Ja mit dem Preis. */
    Menuetafel bannerJa(Lage lage, Wappenbuch.Entscheid a) {
        Wappen w = a.wappen().orElseThrow();
        long betrag = a.preis();
        Menuetafel.Eintrag sache = e(4, WappenSatz.EINGETRAGEN_NAME,
                WappenSatz.EINGETRAGEN_ERKLAERUNG, w.grund() + "_banner", nichts(),
                Einsatz.von("grund", farbwort(w.grund())).mit("zeichen", zeichen(w)));
        return ja(lage, sache, betrag, BANNER_JA + betrag, START);
    }

    private Menuetafel ja(Lage lage, Menuetafel.Eintrag sache, long betrag, String jaSeite,
                          String zurueck) {
        Einsatz werte = Einsatz.von("preis", gold.apply(betrag));
        return tafel(lage.figur(), 3, List.of(sache,
                e(Schmiedmenue.FACH_JA, MenueSatz.ORT_JA_NAME, WappenSatz.JA_ERKLAERUNG,
                        "lime_concrete", zu(jaSeite), werte),
                e(Schmiedmenue.FACH_NEIN, MenueSatz.ORT_NEIN_NAME, MenueSatz.ORT_NEIN_ERKLAERUNG,
                        "red_concrete", zu(zurueck), Einsatz.keine())));
    }
}
