package de.freimarken.kern;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Die Wappenrolle [08.12.2026, E6, J6]: Entwurf, Eintragen und Banner - alles in Goldmark.
 *
 * <p><b>Der Entwurf</b> ist kostenlos und liegt nur im Speicher (eine Karte je Spieler);
 * ein Neustart oder das Verlassen wirft ihn weg.
 *
 * <p><b>Eintragen</b> geht ueber ein gemerktes Angebot ({@link #bieteEintragen}, dann
 * {@link #trageEin}). Die Riegel in dieser Reihenfolge: an, Entwurf gueltig, Steuersperre,
 * gleiches eigenes Bild (nichts zu tun), Bild belegt, Geld. Ein Riegel, der ablehnt, laesst
 * das Angebot stehen; verbraucht wird es erst beim Erfolg (oder bei ungewisser Zahlung).
 * Hat sich der Preis seit dem Angebot geaendert, gibt es ein NEUES Angebot statt einer
 * Buchung.
 *
 * <p><b>Reihenfolge Bild vor Geld:</b> Erst wird das Bild in der Ablage gelegt (dort prallt
 * ein gleichzeitiger zweiter Eintrag am Riegel ab), dann abgebucht. Sagt die Kasse "zu
 * wenig", wird das Bild zurueckgenommen - kein Geld ist geflossen. Wirft die Kasse, ist
 * ungewiss, ob gebucht wurde: Das Bild bleibt, das Angebot ist weg, nichts wird erstattet.
 *
 * <p>Buchungsgrund {@link Buchungsgrund#WAPPEN} im Goldbuch. Steuerschuld sperrt
 * Eintragen, Aendern und Banner (ein Bundkauf); der Entwurf bleibt frei.
 */
public final class Wappenbuch {

    /** Was eine Frage an die Wappenrolle ergab. */
    public enum Bescheid {
        /** Die Wappenrolle ist ausgeschaltet. */
        AUS,
        /** Es gibt keinen Entwurf (zuerst eine Grundfarbe). */
        KEIN_ENTWURF,
        /** Die Farbe oder Form gibt es nicht. */
        UNBEKANNT,
        /** Mehr Zeichen nimmt der Entwurf nicht. */
        ZU_VIELE_ZEICHEN,
        /** Der Entwurf ist geaendert. */
        ENTWURF,
        /** Ein Angebot ist gemerkt - zum Bestaetigen. */
        ANGEBOT,
        /** Kein gemerktes Angebot - erst fragen. */
        KEIN_ANGEBOT,
        /** Preis oder Entwurf haben sich geaendert: neues Angebot gemerkt, nichts gebucht. */
        NEUES_ANGEBOT,
        /** Grundsteuerschuld - nichts gebucht. */
        STEUERSCHULD,
        /** Dieses Bild ist schon das eigene - nichts zu tun. */
        UNVERAENDERT,
        /** Dieses Bild traegt schon ein anderer - nichts gebucht. */
        BELEGT,
        /** Zu wenig Goldmark - nichts gebucht. */
        ZU_WENIG_GOLDMARK,
        /** Kein Platz fuer das Banner - nichts gebucht. */
        KEIN_PLATZ,
        /** Ohne eingetragenes Wappen gibt es kein Banner. */
        KEIN_WAPPEN,
        /** Eingetragen (oder geaendert) und bezahlt. */
        EINGETRAGEN,
        /** Das Banner ist bezahlt - jetzt auszuhaendigen. */
        BANNER_BEZAHLT,
        /** Das Schildwappen ist bezahlt - jetzt auf den Schild legen [A18]. */
        SCHILD_BEZAHLT,
        /** Nicht mehr der Schild der Ja-Seite (getauscht, andere Hand) - nichts gebucht. */
        SCHILD_GETAUSCHT,
        /** Die Kasse hat geworfen: vielleicht gebucht. Nichts wiederholen. */
        ZAHLUNG_UNGEWISS,
        /** Die Ablage hat geworfen, bevor Geld floss. */
        GESTOERT
    }

    /**
     * Die Antwort mit allem, was eine Seite zeigt.
     *
     * @param preis     der Preis des Angebots (Goldmark), sonst 0
     * @param aenderung ob es ein Aendern ist (es gibt schon ein eingetragenes Wappen)
     * @param wappen    das betroffene Wappen, wo es eins gibt
     */
    public record Entscheid(Bescheid bescheid, long preis, boolean aenderung,
                            Optional<Wappen> wappen, Optional<Throwable> stoerung) {

        static Entscheid nur(Bescheid bescheid) {
            return new Entscheid(bescheid, 0L, false, Optional.empty(), Optional.empty());
        }
    }

    private record Angebot(Wappen wappen, long preis) {
    }

    private final Wappenablage ablage;
    private final Goldkasse gold;
    private final Supplier<Wappenwerte> werte;
    private final Supplier<Instant> uhr;
    private final Map<UUID, Wappen> entwuerfe = new ConcurrentHashMap<>();
    private final Map<UUID, Angebot> eintragAngebote = new ConcurrentHashMap<>();
    private final Map<UUID, Long> bannerAngebote = new ConcurrentHashMap<>();
    private volatile Steuersperre steuersperre = Steuersperre.NIE;

    public Wappenbuch(Wappenablage ablage, Goldkasse gold, Supplier<Wappenwerte> werte,
                      Supplier<Instant> uhr) {
        if (ablage == null || gold == null || werte == null || uhr == null) {
            throw new IllegalArgumentException("Die Wappenrolle braucht Ablage, Goldkasse,"
                    + " Werte und Uhr");
        }
        this.ablage = ablage;
        this.gold = gold;
        this.werte = werte;
        this.uhr = uhr;
    }

    /** Die Neukaufsperre der Grundsteuer - ab Werk nie gesperrt, siehe {@link Steuersperre}. */
    public void gibSteuersperre(Steuersperre sperre) {
        this.steuersperre = Steuersperre.pruefe(sperre);
    }

    /** Der Rueckruf nach einem Eintrag [09.12.2026, B18] - ab Werk tut er nichts. */
    private volatile java.util.function.Consumer<UUID> rueckruf = wer -> { };

    /**
     * Wer nach einem neuen oder geaenderten Wappen nachzieht [B18, Hauswappen] - gerufen
     * nach EINGETRAGEN und nach ZAHLUNG_UNGEWISS (das Bild liegt dann beim Spieler). Ein
     * Wurf darin bleibt hier: die Buchung davor gilt.
     */
    public void gibRueckruf(java.util.function.Consumer<UUID> nachzug) {
        this.rueckruf = nachzug == null ? wer -> { } : wer -> {
            try {
                nachzug.accept(wer);
            } catch (RuntimeException | LinkageError fehler) {
                // Die Buchung steht schon; der Nachzug klagt selbst.
            }
        };
    }

    // --- Entwurf --------------------------------------------------------------------------

    /** Der Entwurf dieses Spielers. */
    public Optional<Wappen> entwurf(UUID spieler) {
        return Optional.ofNullable(entwuerfe.get(spieler));
    }

    /** Setzt die Grundfarbe - beginnt einen Entwurf, wenn es keinen gibt. */
    public Bescheid grund(UUID spieler, String farbe) {
        if (Wappenfarbe.zu(farbe).isEmpty()) {
            return Bescheid.UNBEKANNT;
        }
        entwuerfe.compute(spieler, (wer, alt) -> alt == null ? Wappen.nurGrund(farbe)
                : alt.mitGrund(farbe));
        return Bescheid.ENTWURF;
    }

    /** Legt ein Zeichen obenauf. */
    public Bescheid zeichenDazu(UUID spieler, String form, String farbe) {
        Optional<Bannerform> gestalt = Bannerform.ausSchluessel(form);
        if (gestalt.isEmpty() || Wappenfarbe.zu(farbe).isEmpty()) {
            return Bescheid.UNBEKANNT;
        }
        Wappen alt = entwuerfe.get(spieler);
        if (alt == null) {
            return Bescheid.KEIN_ENTWURF;
        }
        if (alt.zeichen().size() >= werte.get().hoechstensZeichen()) {
            return Bescheid.ZU_VIELE_ZEICHEN;
        }
        entwuerfe.put(spieler, alt.mitZeichen(gestalt.get(), farbe));
        return Bescheid.ENTWURF;
    }

    /** Nimmt das oberste Zeichen weg. */
    public Bescheid letztesWeg(UUID spieler) {
        Wappen alt = entwuerfe.get(spieler);
        if (alt == null) {
            return Bescheid.KEIN_ENTWURF;
        }
        entwuerfe.put(spieler, alt.ohneLetztes());
        return Bescheid.ENTWURF;
    }

    /** Wirft den Entwurf und die Angebote weg. */
    public void verwerfen(UUID spieler) {
        entwuerfe.remove(spieler);
        eintragAngebote.remove(spieler);
        bannerAngebote.remove(spieler);
    }

    /** Das eingetragene Wappen dieses Spielers. */
    public Optional<Wappenablage.Eintrag> eingetragen(UUID spieler) {
        return ablage.lies(spieler);
    }

    // --- Eintragen ------------------------------------------------------------------------

    /**
     * Der Preis des gemerkten Eintrag-Angebots - leer ohne Angebot [09.12.2026, A6]. Das
     * Menue vergleicht ihn mit dem Preis im Namen der Ja-Seite: Weicht er ab, bucht es
     * nicht, sondern fragt neu.
     */
    public java.util.OptionalLong eintragAngebot(UUID spieler) {
        Angebot angebot = eintragAngebote.get(spieler);
        return angebot == null ? java.util.OptionalLong.empty()
                : java.util.OptionalLong.of(angebot.preis());
    }

    /** Fragt das Eintragen an: prueft alle Riegel ausser dem Geld und merkt das Angebot. */
    public Entscheid bieteEintragen(UUID spieler) {
        Entscheid geprueft;
        try {
            geprueft = vorab(spieler);
        } catch (RuntimeException fehler) {
            return new Entscheid(Bescheid.GESTOERT, 0L, false, Optional.empty(),
                    Optional.of(fehler));
        }
        if (geprueft.bescheid() == Bescheid.ANGEBOT) {
            eintragAngebote.put(spieler,
                    new Angebot(geprueft.wappen().orElseThrow(), geprueft.preis()));
        }
        return geprueft;
    }

    /** Bestaetigt das gemerkte Angebot. */
    public Entscheid trageEin(UUID spieler) {
        Angebot angebot = eintragAngebote.get(spieler);
        if (angebot == null) {
            return Entscheid.nur(Bescheid.KEIN_ANGEBOT);
        }
        Optional<Wappenablage.Eintrag> vorher;
        Entscheid geprueft;
        try {
            vorher = ablage.lies(spieler);
            geprueft = vorab(spieler);
        } catch (RuntimeException fehler) {
            return new Entscheid(Bescheid.GESTOERT, 0L, false, Optional.empty(),
                    Optional.of(fehler));
        }
        if (geprueft.bescheid() != Bescheid.ANGEBOT) {
            return geprueft;
        }
        Wappen wappen = geprueft.wappen().orElseThrow();
        long preis = geprueft.preis();
        if (!wappen.equals(angebot.wappen()) || preis != angebot.preis()) {
            eintragAngebote.put(spieler, new Angebot(wappen, preis));
            return new Entscheid(Bescheid.NEUES_ANGEBOT, preis, geprueft.aenderung(),
                    Optional.of(wappen), Optional.empty());
        }
        if (preis > 0L && gold.guthaben(spieler) < preis) {
            return new Entscheid(Bescheid.ZU_WENIG_GOLDMARK, preis, geprueft.aenderung(),
                    Optional.of(wappen), Optional.empty());
        }
        Wappenablage.Lage lage;
        try {
            lage = ablage.lege(spieler, Wappenablage.ART_SPIELER, wappen, vorher, uhr.get());
        } catch (RuntimeException fehler) {
            return new Entscheid(Bescheid.GESTOERT, preis, geprueft.aenderung(),
                    Optional.of(wappen), Optional.of(fehler));
        }
        if (lage == Wappenablage.Lage.BELEGT) {
            return new Entscheid(Bescheid.BELEGT, preis, geprueft.aenderung(),
                    Optional.of(wappen), Optional.empty());
        }
        if (lage == Wappenablage.Lage.VERALTET) {
            // Inzwischen von anderer Stelle geaendert: neu fragen, nichts gebucht.
            eintragAngebote.remove(spieler);
            Entscheid neu = bieteEintragen(spieler);
            return neu.bescheid() != Bescheid.ANGEBOT ? neu
                    : new Entscheid(Bescheid.NEUES_ANGEBOT, neu.preis(), neu.aenderung(),
                    neu.wappen(), Optional.empty());
        }
        // AB HIER LIEGT DAS BILD BEIM SPIELER. Was jetzt schiefgeht, laesst es dort.
        if (preis > 0L) {
            boolean bezahlt;
            try {
                bezahlt = gold.abbuchen(spieler, preis, Buchungsgrund.WAPPEN);
            } catch (RuntimeException | LinkageError fehler) {
                eintragAngebote.remove(spieler);
                rueckruf.accept(spieler);
                return new Entscheid(Bescheid.ZAHLUNG_UNGEWISS, preis, geprueft.aenderung(),
                        Optional.of(wappen), Optional.of(fehler));
            }
            if (!bezahlt) {
                try {
                    ablage.nimmZurueck(spieler, vorher);
                } catch (RuntimeException fehler) {
                    return new Entscheid(Bescheid.GESTOERT, preis, geprueft.aenderung(),
                            Optional.of(wappen), Optional.of(fehler));
                }
                return new Entscheid(Bescheid.ZU_WENIG_GOLDMARK, preis, geprueft.aenderung(),
                        Optional.of(wappen), Optional.empty());
            }
        }
        eintragAngebote.remove(spieler);
        rueckruf.accept(spieler);
        return new Entscheid(Bescheid.EINGETRAGEN, preis, geprueft.aenderung(),
                Optional.of(wappen), Optional.empty());
    }

    /** Die Riegel vor dem Geld; ANGEBOT mit Preis, wenn alle offen sind. */
    private Entscheid vorab(UUID spieler) {
        Wappenwerte gilt = werte.get();
        if (!gilt.an()) {
            return Entscheid.nur(Bescheid.AUS);
        }
        Wappen wappen = entwuerfe.get(spieler);
        if (wappen == null) {
            return Entscheid.nur(Bescheid.KEIN_ENTWURF);
        }
        if (wappen.zeichen().size() > gilt.hoechstensZeichen()) {
            return new Entscheid(Bescheid.ZU_VIELE_ZEICHEN, 0L, false, Optional.of(wappen),
                    Optional.empty());
        }
        Optional<Wappenablage.Eintrag> vorher = ablage.lies(spieler);
        boolean aenderung = vorher.isPresent();
        long preis = gilt.preis(wappen, aenderung);
        if (preis > 0L && steuersperre.bundkaufGesperrt(spieler)) {
            return new Entscheid(Bescheid.STEUERSCHULD, preis, aenderung, Optional.of(wappen),
                    Optional.empty());
        }
        if (vorher.isPresent()
                && vorher.get().wappen().fingerabdruck().equals(wappen.fingerabdruck())) {
            return new Entscheid(Bescheid.UNVERAENDERT, 0L, true, Optional.of(wappen),
                    Optional.empty());
        }
        Optional<UUID> traeger = ablage.traegerVon(wappen.fingerabdruck());
        if (traeger.isPresent() && !traeger.get().equals(spieler)) {
            return new Entscheid(Bescheid.BELEGT, preis, aenderung, Optional.of(wappen),
                    Optional.empty());
        }
        return new Entscheid(Bescheid.ANGEBOT, preis, aenderung, Optional.of(wappen),
                Optional.empty());
    }

    // --- Banner ---------------------------------------------------------------------------

    /** Der Preis des gemerkten Banner-Angebots - leer ohne Angebot [09.12.2026, A6]. */
    public java.util.OptionalLong bannerAngebot(UUID spieler) {
        Long gemerkt = bannerAngebote.get(spieler);
        return gemerkt == null ? java.util.OptionalLong.empty()
                : java.util.OptionalLong.of(gemerkt);
    }

    /** Fragt ein Banner mit dem eingetragenen Wappen an und merkt das Angebot. */
    public Entscheid bieteBanner(UUID spieler) {
        Entscheid geprueft = bannerVorab(spieler);
        if (geprueft.bescheid() == Bescheid.ANGEBOT) {
            bannerAngebote.put(spieler, geprueft.preis());
        }
        return geprueft;
    }

    /**
     * Bestaetigt das Banner-Angebot.
     *
     * @param platz ob der Spieler Platz fuer das Banner hat - die Absage kommt VOR dem Geld
     */
    public Entscheid banner(UUID spieler, boolean platz) {
        Long gemerkt = bannerAngebote.get(spieler);
        if (gemerkt == null) {
            return Entscheid.nur(Bescheid.KEIN_ANGEBOT);
        }
        Entscheid geprueft = bannerVorab(spieler);
        if (geprueft.bescheid() != Bescheid.ANGEBOT) {
            return geprueft;
        }
        long preis = geprueft.preis();
        if (preis != gemerkt) {
            bannerAngebote.put(spieler, preis);
            return new Entscheid(Bescheid.NEUES_ANGEBOT, preis, false, geprueft.wappen(),
                    Optional.empty());
        }
        if (!platz) {
            return new Entscheid(Bescheid.KEIN_PLATZ, preis, false, geprueft.wappen(),
                    Optional.empty());
        }
        if (preis > 0L) {
            boolean bezahlt;
            try {
                bezahlt = gold.abbuchen(spieler, preis, Buchungsgrund.WAPPEN);
            } catch (RuntimeException | LinkageError fehler) {
                bannerAngebote.remove(spieler);
                return new Entscheid(Bescheid.ZAHLUNG_UNGEWISS, preis, false,
                        geprueft.wappen(), Optional.of(fehler));
            }
            if (!bezahlt) {
                return new Entscheid(Bescheid.ZU_WENIG_GOLDMARK, preis, false,
                        geprueft.wappen(), Optional.empty());
            }
        }
        bannerAngebote.remove(spieler);
        return new Entscheid(Bescheid.BANNER_BEZAHLT, preis, false, geprueft.wappen(),
                Optional.empty());
    }

    private Entscheid bannerVorab(UUID spieler) {
        Wappenwerte gilt = werte.get();
        if (!gilt.an()) {
            return Entscheid.nur(Bescheid.AUS);
        }
        Optional<Wappenablage.Eintrag> eintrag;
        try {
            eintrag = ablage.lies(spieler);
        } catch (RuntimeException fehler) {
            return new Entscheid(Bescheid.GESTOERT, 0L, false, Optional.empty(),
                    Optional.of(fehler));
        }
        if (eintrag.isEmpty()) {
            return Entscheid.nur(Bescheid.KEIN_WAPPEN);
        }
        long preis = gilt.bannerStueck();
        Optional<Wappen> wappen = Optional.of(eintrag.get().wappen());
        if (preis > 0L && steuersperre.bundkaufGesperrt(spieler)) {
            return new Entscheid(Bescheid.STEUERSCHULD, preis, false, wappen, Optional.empty());
        }
        return new Entscheid(Bescheid.ANGEBOT, preis, false, wappen, Optional.empty());
    }

    // --- Schildwappen [09.12.2026, A18] ---------------------------------------------------
    // Das eingetragene Wappen auf einen Schild beim Ruestungsschmied: Preis
    // wappen.schildwappen (Goldmark, Grund WAPPEN), Prunk erlaubt, Steuersperre wie beim
    // Banner. Ob der Schild taugt (kein Schild, Leihgabe, verziert) fragt das Menue VOR
    // dem Angebot; ob er beim Klick noch DERSELBE ist, sagt der Aufrufer mit "gleich" -
    // die Absage kommt VOR dem Geld.

    /** Das gemerkte Schild-Angebot je Spieler: Wappen und Preis der Ja-Seite. */
    private final Map<UUID, Angebot> schildAngebote = new ConcurrentHashMap<>();

    /** Der Preis des gemerkten Schild-Angebots - leer ohne Angebot. */
    public java.util.OptionalLong schildAngebot(UUID spieler) {
        Angebot angebot = schildAngebote.get(spieler);
        return angebot == null ? java.util.OptionalLong.empty()
                : java.util.OptionalLong.of(angebot.preis());
    }

    /** Fragt das Schildwappen an und merkt das Angebot (Wappen und Preis). */
    public Entscheid bieteSchild(UUID spieler) {
        Entscheid geprueft = schildVorab(spieler);
        if (geprueft.bescheid() == Bescheid.ANGEBOT) {
            schildAngebote.put(spieler,
                    new Angebot(geprueft.wappen().orElseThrow(), geprueft.preis()));
        }
        return geprueft;
    }

    /**
     * Bestaetigt das Schild-Angebot.
     *
     * @param gezeigt der Preis auf der Ja-Seite - weicht er vom gemerkten oder heutigen ab
     *                (oder das Wappen vom gemerkten), gibt es NEUES_ANGEBOT
     * @param gleich  ob in der Haupthand noch DERSELBE Schild liegt wie auf der Ja-Seite -
     *                sonst SCHILD_GETAUSCHT, vor dem Geld
     */
    public Entscheid schild(UUID spieler, long gezeigt, boolean gleich) {
        Angebot gemerkt = schildAngebote.get(spieler);
        if (gemerkt == null) {
            return Entscheid.nur(Bescheid.KEIN_ANGEBOT);
        }
        Entscheid geprueft = schildVorab(spieler);
        if (geprueft.bescheid() != Bescheid.ANGEBOT) {
            return geprueft;
        }
        long preis = geprueft.preis();
        Wappen wappen = geprueft.wappen().orElseThrow();
        if (preis != gemerkt.preis() || gezeigt != gemerkt.preis()
                || !wappen.equals(gemerkt.wappen())) {
            schildAngebote.put(spieler, new Angebot(wappen, preis));
            return new Entscheid(Bescheid.NEUES_ANGEBOT, preis, false, Optional.of(wappen),
                    Optional.empty());
        }
        if (!gleich) {
            return new Entscheid(Bescheid.SCHILD_GETAUSCHT, preis, false, Optional.of(wappen),
                    Optional.empty());
        }
        if (preis > 0L) {
            boolean bezahlt;
            try {
                bezahlt = gold.abbuchen(spieler, preis, Buchungsgrund.WAPPEN);
            } catch (RuntimeException | LinkageError fehler) {
                schildAngebote.remove(spieler);
                return new Entscheid(Bescheid.ZAHLUNG_UNGEWISS, preis, false,
                        Optional.of(wappen), Optional.of(fehler));
            }
            if (!bezahlt) {
                return new Entscheid(Bescheid.ZU_WENIG_GOLDMARK, preis, false,
                        Optional.of(wappen), Optional.empty());
            }
        }
        schildAngebote.remove(spieler);
        return new Entscheid(Bescheid.SCHILD_BEZAHLT, preis, false, Optional.of(wappen),
                Optional.empty());
    }

    private Entscheid schildVorab(UUID spieler) {
        Wappenwerte gilt = werte.get();
        if (!gilt.an()) {
            return Entscheid.nur(Bescheid.AUS);
        }
        Optional<Wappenablage.Eintrag> eintrag;
        try {
            eintrag = ablage.lies(spieler);
        } catch (RuntimeException fehler) {
            return new Entscheid(Bescheid.GESTOERT, 0L, false, Optional.empty(),
                    Optional.of(fehler));
        }
        if (eintrag.isEmpty()) {
            return Entscheid.nur(Bescheid.KEIN_WAPPEN);
        }
        long preis = gilt.schildwappen();
        Optional<Wappen> wappen = Optional.of(eintrag.get().wappen());
        if (preis > 0L && steuersperre.bundkaufGesperrt(spieler)) {
            return new Entscheid(Bescheid.STEUERSCHULD, preis, false, wappen, Optional.empty());
        }
        return new Entscheid(Bescheid.ANGEBOT, preis, false, wappen, Optional.empty());
    }

    // --- Stadtwappen [09.12.2026, E14, Bahn E] --------------------------------------------

    /**
     * Traegt den Entwurf des BESITZERS als Wappen der Stadt ein [E14, Plan B8]: Traeger ist
     * die Stadtkasse, Art {@code "stadt"}; Zahler der Besitzer in Goldmark (Grund
     * {@link Buchungsgrund#WAPPEN}), Preis wie beim Spielerwappen. Besitz und Stufe prueft
     * der Aufrufer. Dasselbe Bild traegt hoechstens EIN Traeger - auch gegen Spielerwappen.
     *
     * @param gezeigt der Preis auf der Ja-Seite; negativ heisst "nur fragen" (ANGEBOT mit
     *                Preis, nichts gebucht). Weicht er vom heutigen ab: NEUES_ANGEBOT.
     */
    public Entscheid trageEinFuerStadt(UUID besitzer, UUID kasse, long gezeigt) {
        Wappenwerte gilt = werte.get();
        if (!gilt.an()) {
            return Entscheid.nur(Bescheid.AUS);
        }
        Wappen wappen = entwuerfe.get(besitzer);
        if (wappen == null) {
            return Entscheid.nur(Bescheid.KEIN_ENTWURF);
        }
        if (wappen.zeichen().size() > gilt.hoechstensZeichen()) {
            return new Entscheid(Bescheid.ZU_VIELE_ZEICHEN, 0L, false, Optional.of(wappen),
                    Optional.empty());
        }
        Optional<Wappenablage.Eintrag> vorher;
        Optional<UUID> traeger;
        try {
            vorher = ablage.lies(kasse);
            traeger = ablage.traegerVon(wappen.fingerabdruck());
        } catch (RuntimeException fehler) {
            return new Entscheid(Bescheid.GESTOERT, 0L, false, Optional.of(wappen),
                    Optional.of(fehler));
        }
        boolean aenderung = vorher.isPresent();
        long preis = gilt.preis(wappen, aenderung);
        if (preis > 0L && steuersperre.bundkaufGesperrt(besitzer)) {
            return new Entscheid(Bescheid.STEUERSCHULD, preis, aenderung, Optional.of(wappen),
                    Optional.empty());
        }
        if (vorher.isPresent()
                && vorher.get().wappen().fingerabdruck().equals(wappen.fingerabdruck())) {
            return new Entscheid(Bescheid.UNVERAENDERT, 0L, true, Optional.of(wappen),
                    Optional.empty());
        }
        if (traeger.isPresent() && !traeger.get().equals(kasse)) {
            return new Entscheid(Bescheid.BELEGT, preis, aenderung, Optional.of(wappen),
                    Optional.empty());
        }
        if (gezeigt < 0L) {
            return new Entscheid(Bescheid.ANGEBOT, preis, aenderung, Optional.of(wappen),
                    Optional.empty());
        }
        if (gezeigt != preis) {
            return new Entscheid(Bescheid.NEUES_ANGEBOT, preis, aenderung, Optional.of(wappen),
                    Optional.empty());
        }
        if (preis > 0L && gold.guthaben(besitzer) < preis) {
            return new Entscheid(Bescheid.ZU_WENIG_GOLDMARK, preis, aenderung,
                    Optional.of(wappen), Optional.empty());
        }
        Wappenablage.Lage lage;
        try {
            lage = ablage.lege(kasse, "stadt", wappen, vorher, uhr.get());
        } catch (RuntimeException fehler) {
            return new Entscheid(Bescheid.GESTOERT, preis, aenderung, Optional.of(wappen),
                    Optional.of(fehler));
        }
        if (lage == Wappenablage.Lage.BELEGT) {
            return new Entscheid(Bescheid.BELEGT, preis, aenderung, Optional.of(wappen),
                    Optional.empty());
        }
        if (lage == Wappenablage.Lage.VERALTET) {
            // Inzwischen von anderer Stelle geaendert: neu fragen (DIESER Traeger), nichts gebucht.
            Entscheid neu = trageEinFuerStadt(besitzer, kasse, -1L);
            return neu.bescheid() != Bescheid.ANGEBOT ? neu
                    : new Entscheid(Bescheid.NEUES_ANGEBOT, neu.preis(), neu.aenderung(),
                    neu.wappen(), Optional.empty());
        }
        // AB HIER LIEGT DAS BILD BEI DER STADT. Was jetzt schiefgeht, laesst es dort.
        if (preis > 0L) {
            boolean bezahlt;
            try {
                bezahlt = gold.abbuchen(besitzer, preis, Buchungsgrund.WAPPEN);
            } catch (RuntimeException | LinkageError fehler) {
                return new Entscheid(Bescheid.ZAHLUNG_UNGEWISS, preis, aenderung,
                        Optional.of(wappen), Optional.of(fehler));
            }
            if (!bezahlt) {
                try {
                    ablage.nimmZurueck(kasse, vorher);
                } catch (RuntimeException fehler) {
                    return new Entscheid(Bescheid.GESTOERT, preis, aenderung,
                            Optional.of(wappen), Optional.of(fehler));
                }
                return new Entscheid(Bescheid.ZU_WENIG_GOLDMARK, preis, aenderung,
                        Optional.of(wappen), Optional.empty());
            }
        }
        return new Entscheid(Bescheid.EINGETRAGEN, preis, aenderung, Optional.of(wappen),
                Optional.empty());
    }
}
