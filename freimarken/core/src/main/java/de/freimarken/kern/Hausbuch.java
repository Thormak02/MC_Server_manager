package de.freimarken.kern;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Die Hausmiete in Altfurt [08.12.2026, D1]: mieten, zahlen, kuendigen, raeumen und der
 * Wochenlauf. Kein Bukkit. Bauart wie {@link Bankfachbuch}.
 *
 * <p><b>Mieten</b> bucht die erste Woche und die Kaution sofort - das ist zugleich die
 * Mindestlaufzeit von einer Woche. Der Preis wird genannt und zum GENANNTEN Preis
 * bestaetigt; hat sich Miete oder Kaution inzwischen geaendert, kommt ein neues Angebot.
 *
 * <p><b>Wochenlauf</b>: Ist eine Woche faellig, geht die Miete (samt offener Schuld) ab.
 * Reicht das Guthaben nicht, ist das Haus sofort GESPERRT, die Woche bleibt als Schuld
 * ({@code ausfaelle + 1}). Nach {@code ausfaelle-bis-raeumung} Wochen Sperre endet der
 * Vertrag: die Kaution wird mit der Schuld verrechnet, ein Ueberschuss geht zurueck, der
 * Rest bleibt als Hausschuld stehen - bis sie bezahlt ist, mietet der Spieler kein Haus.
 * War der Server aus, wird nicht nachgefordert: die naechste Woche beginnt am Tag des Laufs.
 *
 * <p><b>Kuendigen</b> endet mit der bezahlten Woche; dann kommt die Kaution zurueck. Ein
 * gesperrtes Haus wird erst bezahlt. <b>Team-Raeumung</b>: Vertrag sofort weg, die Kaution
 * verfaellt, offene Miete bleibt als Hausschuld.
 *
 * <p>Steuerschuld sperrt das MIETEN (ein Kauf beim Bund) und das WEITERZAHLEN im Wochenlauf
 * (dann wie ein Zahlungsausfall, Grund {@link #GRUND_STEUERSCHULD}), nie das Nachzahlen.
 */
public final class Hausbuch {

    /** Der Ausgang eines Wunsches. */
    public enum Bescheid {
        GUT, AUS, UNBEKANNTES_HAUS, BELEGT, HOECHSTZAHL, GESPERRT, ZU_WENIG_GELD,
        NEUES_ANGEBOT, KEIN_VERTRAG, NICHTS_OFFEN, TEILWEISE, VERALTET, UNGEWISS,
        STEUERSCHULD, SCHON_GEKUENDIGT,
        /** Gaeste [B2]: schon Gast, keiner, der Mieter selbst. */
        SCHON_GAST, KEIN_GAST, SELBST,
        /** Namensschild [B7]: leer, zu lang oder falsche Zeichen - nichts gespeichert. */
        FALSCHER_TEXT,
        /** Innenausbau [B9]: das Haus wird noch zurueckgebaut - kein neuer Vertrag. */
        WIRD_GERAEUMT
    }

    /**
     * Was aus einem Wunsch geworden ist.
     *
     * @param betrag  gebucht oder verlangt (Mieten: Woche + Kaution, Zahlen: das Gezahlte)
     * @param kaution die Kaution darin (Mieten), sonst 0
     * @param rest    was offen bleibt (Zahlen), sonst 0
     * @param vertrag der betroffene Vertrag, wenn es einen gibt
     */
    public record Ergebnis(Bescheid bescheid, long betrag, long kaution, long rest,
                           Hausvertrag vertrag) {
        static Ergebnis nur(Bescheid b) {
            return new Ergebnis(b, 0L, 0L, 0L, null);
        }
    }

    /** Was der Wochenlauf mit einem Vertrag gemacht hat. */
    public enum Ausgang {
        BEZAHLT, GESPERRT, GERAEUMT, BEENDET, VERALTET, GESTOERT, UNGEWISS
    }

    /**
     * Der Grund an einem {@link Ausgang#GESPERRT}-Posten, wenn nicht das Geld fehlte, sondern
     * die Steuerschuld das Weiterzahlen sperrte [08.12.2026, Merge 3, Regel aus F4] - wie
     * {@link Bankfachbuch#GRUND_STEUERSCHULD}.
     */
    public static final String GRUND_STEUERSCHULD = Bankfachbuch.GRUND_STEUERSCHULD;

    /**
     * Eine Zeile des Laufs.
     *
     * @param betrag gebucht (BEZAHLT), die Schuld danach (GESPERRT), die neue Hausschuld
     *               (GERAEUMT), die zurueckgezahlte Kaution (BEENDET)
     */
    public record Posten(Ausgang ausgang, Hausvertrag vertrag, long betrag, String grund) {
    }

    private final Hausablage ablage;
    private final Kasse kasse;
    private final Zug zug;
    private final Supplier<Hauswerte> werte;
    private final Supplier<Hausverzeichnis> verzeichnis;
    private final Supplier<Instant> uhr;
    private final Supplier<ZoneId> zone;
    private LocalDate zuletzt;

    /** Die Neukaufsperre der Grundsteuer - ab Werk nie gesperrt. */
    private volatile Steuersperre steuersperre = Steuersperre.NIE;
    /**
     * Der Nachzug des Weltschilds [09.12.2026, B6]: bekommt den Hausschluessel nach JEDEM
     * Anlegen und Loeschen eines Vertrags (auch bei Ungewiss) und liest den Stand selbst.
     * Ab Werk nichts; das Plugin gibt ihn beim Start herein.
     */
    private volatile Consumer<String> nachzug = haus -> { };
    /** Die Beitrittshinweise [B8] - ab Werk keine; das Plugin gibt sie beim Start herein. */
    private volatile Haushinweisablage hinweise;
    /** Wohin ein gescheiterter Hinweis geklagt wird [B13] - das Plugin gibt den Logger. */
    private volatile Consumer<String> warnung = zeile -> { };
    /** Ob ein Haus noch zurueckgebaut wird [B9] - ab Werk nie; das Plugin gibt es herein. */
    private volatile Predicate<String> imRueckbau = haus -> false;
    /**
     * Vertrag und Gaeste je Haus im ARBEITSSPEICHER [B12, last-2]: Hausschutz und Ausbauwache
     * fragen bei jedem Schlag, nie die Ablage. Aufgefrischt in {@link #frische} nach JEDEM
     * Anlegen, Loeschen, Sperren, Entsperren, Kuendigen und Gastwechsel; ein fehlender
     * Eintrag wird beim ersten Fragen gelesen.
     */
    private final java.util.Map<String, Stand> speicher =
            new java.util.concurrent.ConcurrentHashMap<>();

    /** Der Stand eines Hauses im Speicher [B12] - Vertrag (null = frei) und Gaeste. */
    private record Stand(Hausvertrag vertrag, List<UUID> gaeste) {
    }

    public Hausbuch(Hausablage ablage, Kasse kasse, Zug zug, Supplier<Hauswerte> werte,
                    Supplier<Hausverzeichnis> verzeichnis, Supplier<Instant> uhr,
                    Supplier<ZoneId> zone) {
        if (ablage == null || kasse == null || zug == null || werte == null
                || verzeichnis == null || uhr == null || zone == null) {
            throw new IllegalArgumentException("Das Hausbuch braucht Ablage, Kasse, Zug,"
                    + " Werte, Verzeichnis, Uhr und Zone");
        }
        this.ablage = ablage;
        this.kasse = kasse;
        this.zug = zug;
        this.werte = werte;
        this.verzeichnis = verzeichnis;
        this.uhr = uhr;
        this.zone = zone;
    }

    /** Die echte Sperre hereingeben - einmal beim Start. */
    public void gibSteuersperre(Steuersperre sperre) {
        this.steuersperre = Steuersperre.pruefe(sperre);
    }

    /** Den Nachzug des Weltschilds hereingeben [B6] - einmal beim Start; null heisst keiner. */
    public void gibNachzug(Consumer<String> nachzug) {
        this.nachzug = nachzug == null ? haus -> { } : nachzug;
    }

    /**
     * Die Ablage der Beitrittshinweise hereingeben [09.12.2026, B8] - einmal beim Start;
     * null heisst keine (dann entsteht kein Hinweis).
     */
    public void gibHinweise(Haushinweisablage hinweise) {
        this.hinweise = hinweise;
    }

    /**
     * Den Rueckbau hereingeben [09.12.2026, B9] - einmal beim Start; null heisst nie. Solange
     * ein Haus Journalzeilen hat, schliesst {@link #bieteMieten} keinen neuen Vertrag.
     */
    public void gibRueckbau(Predicate<String> imRueckbau) {
        this.imRueckbau = imRueckbau == null ? haus -> false : imRueckbau;
    }

    /**
     * DIE EINE Regel, welcher Posten einen Beitrittshinweis anlegt [B8]: Sperre, Raeumung,
     * Vertragsende. Eine Sperre wegen STEUERschuld nicht - die sagt die Steuerwache beim
     * Beitritt schon ({@code Steuerwache.mieteZeilen}); null heisst kein Hinweis.
     *
     * <p>Sperre nur beim UEBERGANG in die Sperre ({@code vertrag} ist der Stand VOR dem Lauf,
     * also noch ohne Ausfall): Der Lauf meldet GESPERRT jede Woche bis zur Raeumung - der
     * Abwesende soll das Ereignis einmal lesen, nicht je Woche. Folgt auf eine Steuersperre
     * eine Geldsperre, gibt es keinen Sperr-Hinweis; die Steuerzeile und spaeter die Raeumung
     * sagen es.
     */
    public static Haushinweis.Art hinweisArt(Posten p) {
        if (p == null || p.vertrag() == null) {
            return null;
        }
        return switch (p.ausgang()) {
            case GESPERRT -> GRUND_STEUERSCHULD.equals(p.grund()) || p.vertrag().gesperrt()
                    ? null : Haushinweis.Art.SPERRE;
            case GERAEUMT -> Haushinweis.Art.RAEUMUNG;
            case BEENDET -> Haushinweis.Art.ENDE;
            default -> null;
        };
    }

    /**
     * Legt den Hinweis an - NACH dem Ereignis, nie im Zug: Ein Wurf hier darf das Ereignis
     * nicht als gescheitert melden. Der Anwesende liest die Meldung ohnehin sofort.
     */
    private void merkeHinweis(Hausvertrag v, Haushinweis.Art art) {
        merkeHinweis(v.mieter(), v.haus(), art);
    }

    /**
     * Derselbe Weg ohne Vertrag [B13]: Ein Wurf geht nicht nach aussen, sondern als Zeile an
     * die {@link #gibWarnung Warnung} - sonst erfaehrt niemand, dass der Hinweis fehlt.
     */
    private void merkeHinweis(UUID mieter, String haus, Haushinweis.Art art) {
        Haushinweisablage ablageHinweise = hinweise;
        if (ablageHinweise == null || art == null) {
            return;
        }
        try {
            ablageHinweise.lege(mieter, haus, art, uhr.get());
        } catch (RuntimeException fehler) {
            warnung.accept("Hausmiete: Beitrittshinweis '" + art.wort() + "' fuer " + mieter
                    + " in Haus " + haus + " nicht gelegt (" + fehler.getClass().getSimpleName()
                    + ") - er liest es beim Beitritt nicht.");
        }
    }

    /**
     * Rueckbau fertig [09.12.2026, B13]: legt den Beitrittshinweis IMMER (Antwort als
     * Zustand). Ist der Mieter da, liest er die Zeile sofort, und der Aufrufer vermerkt den
     * Hinweis danach mit {@link #vermerkeHinweis}. Im Hauptfaden rufen.
     */
    public void merkeRueckbau(UUID mieter, String haus) {
        merkeHinweis(mieter, haus, Haushinweis.Art.RUECKBAU);
    }

    /** Die Warnzeile fuer einen gescheiterten Hinweis [B13] - einmal beim Start. */
    public void gibWarnung(Consumer<String> warnung) {
        this.warnung = warnung == null ? zeile -> { } : warnung;
    }

    /** Die ungelesenen Hinweise eines Spielers, der aelteste zuerst - leer ohne Ablage. */
    public List<Haushinweis> hinweise(UUID spieler) {
        Haushinweisablage ablageHinweise = hinweise;
        return ablageHinweise == null ? List.of() : ablageHinweise.ungelesen(spieler);
    }

    /** Vermerkt Hinweise als gelesen - erst NACH dem Senden rufen. */
    public int vermerkeHinweise(UUID spieler, List<Long> ids) {
        Haushinweisablage ablageHinweise = hinweise;
        return ablageHinweise == null ? 0 : ablageHinweise.vermerkeGelesen(spieler, ids);
    }

    /**
     * Vermerkt die Hinweise zu EINEM Ereignis (Haus und Art) als gelesen - nach der Meldung
     * an den Anwesenden, damit er es beim naechsten Beitritt nicht doppelt liest.
     */
    public int vermerkeHinweis(UUID spieler, String haus, Haushinweis.Art art) {
        List<Long> ids = new ArrayList<>();
        for (Haushinweis h : hinweise(spieler)) {
            if (h.haus().equals(haus) && h.art() == art) {
                ids.add(h.id());
            }
        }
        return ids.isEmpty() ? 0 : vermerkeHinweise(spieler, ids);
    }

    /**
     * Ruft den Nachzug - NACH dem Zug, nie darin. Ein Wurf dort darf eine Buchung nicht als
     * gescheitert melden: Die Miete steht, das Schild zieht beim naechsten Chunk-Laden nach.
     */
    private void zieheNach(String haus) {
        frischeStill(haus);
        try {
            nachzug.accept(haus);
        } catch (RuntimeException fehler) {
            // Bewusst still: Der Nachzug des Plugins klagt selbst mit dem Fehlertyp.
        }
    }

    public Hauswerte werte() {
        return werte.get();
    }

    public Hausverzeichnis verzeichnis() {
        return verzeichnis.get();
    }

    /** Der heutige Tag in der Zone des Servers. */
    public LocalDate heute() {
        return Tagesgrenze.tagVon(uhr.get(), zone.get());
    }

    /** Die Vertraege des Spielers. */
    public List<Hausvertrag> vertraege(UUID spieler) {
        return ablage.vonMieter(spieler);
    }

    /** Der Vertrag eines Hauses, oder null. */
    public Hausvertrag vertrag(String haus) {
        return ablage.vonHaus(haus).orElse(null);
    }

    /** Der Vertrag eines Hauses aus dem Speicher [B12, last-2] - je Schlag, ohne Ablage. */
    public Hausvertrag vertragImSpeicher(String haus) {
        return stand(haus).vertrag();
    }

    /** Die Gaeste eines Hauses aus dem Speicher [B12, last-2]. */
    public List<UUID> gaesteImSpeicher(String haus) {
        return stand(haus).gaeste();
    }

    private Stand stand(String haus) {
        Stand s = speicher.get(haus.toLowerCase(java.util.Locale.ROOT));
        return s != null ? s : frische(haus);
    }

    /** Liest Vertrag und Gaeste neu; ein Wurf leert den Eintrag und fliegt weiter. */
    private Stand frische(String haus) {
        String schluessel = haus.toLowerCase(java.util.Locale.ROOT);
        try {
            Hausvertrag v = ablage.vonHaus(schluessel).orElse(null);
            Stand s = new Stand(v,
                    v == null ? List.of() : List.copyOf(ablage.gaeste(schluessel)));
            speicher.put(schluessel, s);
            return s;
        } catch (RuntimeException fehler) {
            speicher.remove(schluessel);
            throw fehler;
        }
    }

    /**
     * Frischt den Speicher eines Hauses auf [B12] - fuer Proben, die an der Ablage vorbei
     * schreiben. Im Spiel schreibt nur dieses Buch, und es frischt selbst auf.
     */
    public void frischeAuf(String haus) {
        frischeStill(haus);
    }

    /** Auffrischen nach einer Schreibtat - still: der leere Eintrag liest beim Fragen neu. */
    private void frischeStill(String haus) {
        try {
            frische(haus);
        } catch (RuntimeException fehler) {
            // Bewusst still: frische hat den Eintrag geleert.
        }
    }

    /** Die ganze offene Miete des Spielers - gesperrte Haeuser UND Hausschuld. */
    public long schuld(UUID spieler) {
        long s = ablage.hausschuld(spieler);
        for (Hausvertrag v : ablage.vonMieter(spieler)) {
            s = Math.addExact(s, v.schuld());
        }
        return s;
    }

    // --- Mieten --------------------------------------------------------------------------

    /** Nennt den Preis (erste Woche + Kaution) - ohne zu buchen. */
    public Ergebnis bieteMieten(UUID spieler, String haus) {
        Hauswerte w = werte.get();
        if (!w.an()) {
            return Ergebnis.nur(Bescheid.AUS);
        }
        Haus h = verzeichnis.get().mitSchluessel(haus);
        Long miete = h == null ? null : w.stufen().get(h.stufe());
        if (miete == null) {
            return Ergebnis.nur(Bescheid.UNBEKANNTES_HAUS);
        }
        if (steuersperre.bundkaufGesperrt(spieler)) {
            return Ergebnis.nur(Bescheid.STEUERSCHULD);
        }
        // Mietsperre nach einer Raeumung - VOR der Hoechstzahl, denn sie ist der Grund.
        if (schuld(spieler) > 0L) {
            return new Ergebnis(Bescheid.GESPERRT, schuld(spieler), 0L, 0L, null);
        }
        if (ablage.vonHaus(haus).isPresent()) {
            return new Ergebnis(Bescheid.BELEGT, 0L, 0L, 0L, ablage.vonHaus(haus).get());
        }
        // Der Rueckbau des Vormieters [B9]: erst wenn das Journal leer ist, ist das Haus frei.
        if (imRueckbau.test(haus)) {
            return Ergebnis.nur(Bescheid.WIRD_GERAEUMT);
        }
        if (w.hoechstensJeSpieler() > 0
                && ablage.vonMieter(spieler).size() >= w.hoechstensJeSpieler()) {
            return new Ergebnis(Bescheid.HOECHSTZAHL, w.hoechstensJeSpieler(), 0L, 0L, null);
        }
        long kaution = w.kaution(miete);
        return new Ergebnis(Bescheid.GUT, Math.addExact(miete, kaution), kaution, 0L, null);
    }

    /** Mietet zum GENANNTEN Gesamtpreis - erste Woche und Kaution werden sofort gebucht. */
    public Ergebnis miete(UUID spieler, String haus, long angebot) {
        Ergebnis neu = bieteMieten(spieler, haus);
        if (neu.bescheid() != Bescheid.GUT) {
            return neu;
        }
        if (neu.betrag() != angebot) {
            return new Ergebnis(Bescheid.NEUES_ANGEBOT, neu.betrag(), neu.kaution(), 0L, null);
        }
        long gesamt = neu.betrag();
        long kaution = neu.kaution();
        long miete = gesamt - kaution;
        // Die tragende Zeile: der Speicherzug rollt nichts zurueck.
        if (kasse.guthaben(spieler) < gesamt) {
            return new Ergebnis(Bescheid.ZU_WENIG_GELD, gesamt, kaution, 0L, null);
        }
        Hausvertrag entwurf = new Hausvertrag(haus, spieler, miete, kaution,
                heute().plusDays(6), 0, false, "",
                uhr.get().truncatedTo(java.time.temporal.ChronoUnit.MILLIS), 0L);
        try {
            Ergebnis e = zug.fuehreAus(() -> {
                if (!ablage.lege(entwurf)) {
                    return Ergebnis.nur(Bescheid.VERALTET);
                }
                if (miete > 0L && !kasse.abbuchen(spieler, miete, Buchungsgrund.HAUS_MIETE)) {
                    throw new IllegalStateException("Hausmiete nicht gedeckt trotz Pruefung: "
                            + spieler);
                }
                if (kaution > 0L
                        && !kasse.abbuchen(spieler, kaution, Buchungsgrund.HAUS_KAUTION)) {
                    throw new IllegalStateException("Hauskaution nicht gedeckt trotz"
                            + " Pruefung: " + spieler);
                }
                return new Ergebnis(Bescheid.GUT, gesamt, kaution, 0L, entwurf);
            });
            if (e.bescheid() == Bescheid.GUT) {
                zieheNach(haus);
            }
            return e;
        } catch (Zug.Ungewiss ungewiss) {
            zieheNach(haus);
            return new Ergebnis(Bescheid.UNGEWISS, gesamt, kaution, 0L, null);
        }
    }

    // --- Zahlen --------------------------------------------------------------------------

    /**
     * Zahlt die offene Miete - zuerst die Hausschuld, dann je gesperrtem Haus ganz, so weit
     * das Guthaben reicht. Fragt die Steuersperre NICHT: Schuld tilgen bleibt erlaubt.
     */
    public Ergebnis zahle(UUID spieler) {
        long gezahlt = 0L;
        long rest = 0L;
        boolean ungewiss = false;
        long alt = ablage.hausschuld(spieler);
        if (alt > 0L) {
            if (kasse.guthaben(spieler) < alt) {
                rest += alt;
            } else {
                try {
                    boolean ok = zug.fuehreAus(() -> {
                        if (!ablage.tilgeHausschuld(spieler, alt)) {
                            return false;
                        }
                        if (!kasse.abbuchen(spieler, alt, Buchungsgrund.HAUS_MIETE)) {
                            throw new IllegalStateException("Hausschuld nicht gedeckt trotz"
                                    + " Pruefung: " + spieler);
                        }
                        return true;
                    });
                    if (ok) {
                        gezahlt += alt;
                    } else {
                        rest += alt;
                    }
                } catch (Zug.Ungewiss u) {
                    ungewiss = true;
                }
            }
        }
        for (Hausvertrag v : ablage.vonMieter(spieler)) {
            if (!v.gesperrt()) {
                continue;
            }
            long schuld = v.schuld();
            if (kasse.guthaben(spieler) < schuld) {
                rest += schuld;
                continue;
            }
            try {
                boolean ok = zug.fuehreAus(() -> {
                    if (!ablage.setzeMiete(v, v.bezahltBis(), 0)) {
                        return false;
                    }
                    if (!kasse.abbuchen(spieler, schuld, Buchungsgrund.HAUS_MIETE)) {
                        throw new IllegalStateException("Hausschuld nicht gedeckt trotz"
                                + " Pruefung: " + spieler);
                    }
                    return true;
                });
                if (ok) {
                    gezahlt += schuld;
                    // Entsperrt: das Hauswappen kommt wieder [B17].
                    zieheNach(v.haus());
                } else {
                    rest += schuld;
                }
            } catch (Zug.Ungewiss u) {
                zieheNach(v.haus());
                ungewiss = true;
            }
        }
        if (ungewiss) {
            return new Ergebnis(Bescheid.UNGEWISS, gezahlt, 0L, rest, null);
        }
        if (gezahlt == 0L && rest == 0L) {
            return Ergebnis.nur(Bescheid.NICHTS_OFFEN);
        }
        if (gezahlt == 0L) {
            return new Ergebnis(Bescheid.ZU_WENIG_GELD, 0L, 0L, rest, null);
        }
        return new Ergebnis(rest == 0L ? Bescheid.GUT : Bescheid.TEILWEISE, gezahlt, 0L, rest,
                null);
    }

    // --- Kuendigen -----------------------------------------------------------------------

    /** Ob das Haus gekuendigt werden kann - ohne etwas zu tun. */
    public Ergebnis bieteKuendigen(UUID spieler, String haus) {
        Hausvertrag v = ablage.vonHaus(haus).orElse(null);
        if (v == null || !v.mieter().equals(spieler)) {
            return Ergebnis.nur(Bescheid.KEIN_VERTRAG);
        }
        if (v.gekuendigt()) {
            return new Ergebnis(Bescheid.SCHON_GEKUENDIGT, 0L, v.kaution(), 0L, v);
        }
        if (v.gesperrt()) {
            return new Ergebnis(Bescheid.GESPERRT, v.schuld(), 0L, 0L, v);
        }
        return new Ergebnis(Bescheid.GUT, 0L, v.kaution(), 0L, v);
    }

    /**
     * Kuendigt zum Ende der bezahlten Woche. {@code gefragt} ist der Mietbeginn des Vertrags,
     * nach dem gefragt wurde - eine alte Bestaetigung kuendigt nie einen neuen Vertrag.
     */
    public Ergebnis kuendige(UUID spieler, String haus, Instant gefragt) {
        Ergebnis frage = bieteKuendigen(spieler, haus);
        if (frage.bescheid() != Bescheid.GUT) {
            return frage;
        }
        if (!frage.vertrag().gemietetAm().equals(gefragt)) {
            return new Ergebnis(Bescheid.NEUES_ANGEBOT, 0L, 0L, 0L, frage.vertrag());
        }
        boolean ok;
        try {
            ok = ablage.kuendige(frage.vertrag());
        } finally {
            frischeStill(haus);
        }
        return ok ? frage : new Ergebnis(Bescheid.VERALTET, 0L, 0L, 0L, frage.vertrag());
    }

    // --- Das Namensschild [09.12.2026, B7] ---------------------------------------------

    /** Die Zeichen des Namensschilds: Buchstaben, Ziffern, Leerzeichen und . , ' ! ? - */
    private static final Pattern SCHILDZEICHEN = Pattern.compile("[\\p{L}\\p{N} .,'!?-]+");

    /**
     * DIE Zeichenregel des Namensschilds - fuer das Eingabefenster UND fuer
     * {@link #beschrifte}: nicht leer, aussen ohne Leerzeichen, hoechstens {@code hoechstens}
     * Zeichen, nur die Schildzeichen und mindestens ein Buchstabe oder eine Ziffer, der
     * etwas zeigt [B28] - kein Fueller; was sichtbar ist, sagt die EINE Regel
     * {@link Klartext#sichtbaresZeichen} [Pruefer 28]. Fueller bleiben neben echtem Text
     * erlaubt. Keine Mindestlaenge - ein Zeichen ist ein Schild.
     */
    public static boolean schildtextBrauchbar(String text, int hoechstens) {
        return text != null && !text.isEmpty() && text.equals(text.strip())
                && text.length() <= hoechstens && SCHILDZEICHEN.matcher(text).matches()
                && schildtextZeigt(text);
    }

    /**
     * Ob ein Namensschild etwas zeigt [10.12.2026, B31]: mindestens ein Buchstabe oder eine
     * Ziffer, der {@link Klartext#sichtbaresZeichen} ist. Die EINE Frage fuer die Eingabe
     * ({@link #schildtextBrauchbar}) UND fuer jede Anzeige eines gespeicherten Texts: Ein
     * Schild, das vor B28 nur aus Fuellern gespeichert wurde, gilt beim Zeigen wie keins
     * (Weltschild mit dem Hausnamen, Eingabefenster leer). Laenge und Zeichenliste fragt die
     * Anzeige bewusst NICHT - ein altes Schild verschwindet nicht, weil die Grenze sank.
     *
     * <p>Dazu [11.12.2026, B37] die Eingaberegel fuer jeden Text, den ein anderer liest,
     * {@link Klartext#eingabeBrauchbar} ohne Laengengrenze: Ein gespeicherter Text mit
     * Umkehr-, Format- oder Steuerzeichen oder einem Abschnittszeichen (Farbcode) neben echten
     * Buchstaben zeigt ebenfalls nichts Brauchbares - die Eingabe nimmt ihn ohnehin nicht an
     * (Schildzeichen), also stammt er von vorher oder an ihr vorbei.
     */
    public static boolean schildtextZeigt(String text) {
        return text != null && Klartext.eingabeBrauchbar(text, 1, Integer.MAX_VALUE)
                && text.codePoints().anyMatch(
                        z -> Character.isLetterOrDigit(z) && Klartext.sichtbaresZeichen(z));
    }

    /**
     * Ob der Mieter sein Namensschild neu setzen soll [11.12.2026, B37]: Es ist ein Text
     * gespeichert, und er zeigt nichts ({@link #schildtextZeigt}). Am Haus steht dann der
     * Hausname wie ohne Schild - der Mieter liest beim Beitritt und im Hausmenue, warum. Ein
     * nie gesetztes (leeres) Schild ist KEIN Fall: Das ist die Vorgabe, kein Fehler. Die
     * Ablage wird nicht umgeschrieben - die Zeile bleibt, bis der Mieter sie neu setzt.
     */
    public static boolean schildNeuSetzen(String text) {
        return text != null && !text.isEmpty() && !schildtextZeigt(text);
    }

    /**
     * Setzt das Namensschild am eigenen Haus - kostenlos. {@code gefragt} ist der
     * Mietbeginn des Vertrags, an dem das Fenster geoeffnet wurde: Ein Fenster, das einen
     * Mieterwechsel ueberlebt, schreibt nie auf den neuen Vertrag (VERALTET). Danach EINMAL
     * der Nachzug des Weltschilds.
     */
    public Ergebnis beschrifte(UUID spieler, String haus, String text, Instant gefragt) {
        Hausvertrag v = ablage.vonHaus(haus).orElse(null);
        if (v == null || !v.mieter().equals(spieler)) {
            return Ergebnis.nur(Bescheid.KEIN_VERTRAG);
        }
        if (!v.gemietetAm().equals(gefragt)) {
            return new Ergebnis(Bescheid.VERALTET, 0L, 0L, 0L, v);
        }
        if (!schildtextBrauchbar(text, werte.get().namensschildLaenge())) {
            return new Ergebnis(Bescheid.FALSCHER_TEXT, 0L, 0L, 0L, v);
        }
        if (!ablage.setzeSchildtext(v, text)) {
            return new Ergebnis(Bescheid.VERALTET, 0L, 0L, 0L, v);
        }
        zieheNach(haus);
        return new Ergebnis(Bescheid.GUT, 0L, 0L, 0L, v);
    }

    // --- Gaeste [08.12.2026, B2] --------------------------------------------------------

    /** Die Gaeste eines Hauses. */
    public List<UUID> gaeste(String haus) {
        return ablage.gaeste(haus);
    }

    /**
     * Nimmt einen Gast auf: nur der Mieter, nicht gesperrt, hoechstens
     * {@code hoechstens-gaeste} (0 = kein Deckel). HOECHSTZAHL traegt den Deckel als Betrag.
     */
    public Ergebnis ladeEin(UUID spieler, String haus, UUID gast) {
        Hausvertrag v = ablage.vonHaus(haus).orElse(null);
        if (v == null || !v.mieter().equals(spieler)) {
            return Ergebnis.nur(Bescheid.KEIN_VERTRAG);
        }
        if (v.gesperrt()) {
            return new Ergebnis(Bescheid.GESPERRT, v.schuld(), 0L, 0L, v);
        }
        if (gast.equals(spieler)) {
            return new Ergebnis(Bescheid.SELBST, 0L, 0L, 0L, v);
        }
        List<UUID> da = ablage.gaeste(haus);
        if (da.contains(gast)) {
            return new Ergebnis(Bescheid.SCHON_GAST, 0L, 0L, 0L, v);
        }
        int deckel = werte.get().hoechstensGaeste();
        if (deckel > 0 && da.size() >= deckel) {
            return new Ergebnis(Bescheid.HOECHSTZAHL, deckel, 0L, 0L, v);
        }
        boolean ok;
        try {
            ok = ablage.fuegeGastHinzu(v, gast);
        } catch (RuntimeException fehler) {
            return gastUngewiss("eingetragen", haus, gast, v, fehler);
        } finally {
            frischeStill(haus);
        }
        return ok ? new Ergebnis(Bescheid.GUT, 0L, 0L, 0L, v)
                : new Ergebnis(Bescheid.VERALTET, 0L, 0L, 0L, v);
    }

    /** Nimmt einen Gast heraus - nur der Mieter; auch wenn das Haus gesperrt ist. */
    public Ergebnis entferneGast(UUID spieler, String haus, UUID gast) {
        Hausvertrag v = ablage.vonHaus(haus).orElse(null);
        if (v == null || !v.mieter().equals(spieler)) {
            return Ergebnis.nur(Bescheid.KEIN_VERTRAG);
        }
        boolean ok;
        try {
            // Auch wenn die Antwort wirft: vielleicht ist der Gast schon heraus [B12].
            ok = ablage.entferneGast(haus, gast);
        } catch (RuntimeException fehler) {
            return gastUngewiss("ausgetragen", haus, gast, v, fehler);
        } finally {
            frischeStill(haus);
        }
        return ok ? new Ergebnis(Bescheid.GUT, 0L, 0L, 0L, v)
                : new Ergebnis(Bescheid.KEIN_GAST, 0L, 0L, 0L, v);
    }

    /**
     * Die Gaeste-Ablage hat beim SCHREIBEN geworfen [B25]: vielleicht ist es angekommen -
     * UNGEWISS mit dem Vertrag und EINE Klage mit dem Fehlertyp (ein Programmfehler sieht
     * sonst wie ein Netzausfall aus). Den Stand liest der naechste Blick frisch: Der Speicher
     * ist im finally geleert. Wirft schon das Lesen davor, geht der Wurf weiter wie bisher.
     */
    private Ergebnis gastUngewiss(String was, String haus, UUID gast, Hausvertrag v,
                                  RuntimeException fehler) {
        warnung.accept("Hausmiete: Gast " + gast + " in Haus " + haus + " " + was
                + " - ungewiss (" + fehler.getClass().getSimpleName() + ": "
                + fehler.getMessage() + ")");
        return new Ergebnis(Bescheid.UNGEWISS, 0L, 0L, 0L, v);
    }

    // --- Team-Raeumung -------------------------------------------------------------------

    /**
     * Raeumt ein Haus auf Anordnung des Teams: der Vertrag endet sofort, die Kaution
     * verfaellt, offene Miete bleibt als Hausschuld. {@code grund} geht nur ins Protokoll.
     */
    public Ergebnis raeume(String haus, String grund) {
        Hausvertrag v = ablage.vonHaus(haus).orElse(null);
        if (v == null) {
            return Ergebnis.nur(Bescheid.KEIN_VERTRAG);
        }
        Instant jetzt = uhr.get();
        try {
            boolean ok = zug.fuehreAus(() -> {
                if (!ablage.loesche(v)) {
                    return false;
                }
                ablage.mehreHausschuld(v.mieter(), v.schuld(), jetzt);
                return true;
            });
            if (ok) {
                zieheNach(haus);
                merkeHinweis(v, Haushinweis.Art.RAEUMUNG);
            }
            return ok ? new Ergebnis(Bescheid.GUT, v.schuld(), v.kaution(), 0L, v)
                    : new Ergebnis(Bescheid.VERALTET, 0L, 0L, 0L, v);
        } catch (Zug.Ungewiss u) {
            zieheNach(haus);
            return new Ergebnis(Bescheid.UNGEWISS, 0L, 0L, 0L, v);
        }
    }

    // --- Der Wochenlauf ------------------------------------------------------------------

    /** Der Taktschlag: laeuft, wenn der Tag gewechselt hat - sonst eine leere Liste. */
    public synchronized List<Posten> imTakt() {
        LocalDate heute = heute();
        if (heute.equals(zuletzt)) {
            return List.of();
        }
        List<Posten> posten = laufe(heute);
        boolean sauber = true;
        for (Posten p : posten) {
            if (p.ausgang() == Ausgang.GESTOERT || p.ausgang() == Ausgang.UNGEWISS
                    || p.ausgang() == Ausgang.VERALTET) {
                sauber = false;
            }
        }
        if (sauber) {
            zuletzt = heute;
        }
        return posten;
    }

    /** Ein Lauf ueber alle faelligen Vertraege - fuer den Takt und die Probe. */
    public List<Posten> laufe(LocalDate heute) {
        List<Hausvertrag> alle;
        try {
            alle = ablage.alle();
        } catch (RuntimeException fehler) {
            return List.of(new Posten(Ausgang.GESTOERT, null, 0L,
                    fehler.getClass().getSimpleName()));
        }
        List<Posten> posten = new ArrayList<>();
        for (Hausvertrag v : alle) {
            if (!v.bezahltBis().isBefore(heute)) {
                continue;
            }
            try {
                Posten p = einVertrag(v, heute);
                frischeStill(v.haus());
                posten.add(p);
                merkeHinweis(v, hinweisArt(p));
                // Vertrag geloescht (Ende oder Raeumung): das Weltschild zeigt wieder frei;
                // gesperrt: das Hauswappen kommt ab [B17].
                if (p.ausgang() == Ausgang.BEENDET || p.ausgang() == Ausgang.GERAEUMT
                        || p.ausgang() == Ausgang.GESPERRT) {
                    zieheNach(v.haus());
                }
            } catch (Zug.Ungewiss u) {
                zieheNach(v.haus());
                posten.add(new Posten(Ausgang.UNGEWISS, v, 0L, "Zug ungewiss"));
            } catch (RuntimeException fehler) {
                frischeStill(v.haus());
                posten.add(new Posten(Ausgang.GESTOERT, v, 0L,
                        fehler.getClass().getSimpleName()));
            }
        }
        return posten;
    }

    private Posten einVertrag(Hausvertrag v, LocalDate heute) {
        if (v.gekuendigt()) {
            boolean ok = zug.fuehreAus(() -> {
                if (!ablage.loesche(v)) {
                    return false;
                }
                if (v.kaution() > 0L) {
                    kasse.gutschreiben(v.mieter(), v.kaution(),
                            Buchungsgrund.HAUS_KAUTION_ZURUECK);
                }
                return true;
            });
            return ok ? new Posten(Ausgang.BEENDET, v, v.kaution(), "")
                    : new Posten(Ausgang.VERALTET, v, 0L, "");
        }
        LocalDate neuBis = heute.plusDays(6);
        long offen = Math.addExact(v.schuld(), v.miete());
        // Steuerschuld sperrt das Weiterzahlen [08.12.2026, Nutzer, wie Bankfach F4]: dann
        // wie ein Zahlungsausfall - derselbe Weg wie fehlendes Geld (Sperre, Raeumung).
        boolean steuer = steuersperre.bundkaufGesperrt(v.mieter());
        if (!steuer && kasse.guthaben(v.mieter()) >= offen) {
            boolean ok = zug.fuehreAus(() -> {
                if (!ablage.setzeMiete(v, neuBis, 0)) {
                    return false;
                }
                if (offen > 0L && !kasse.abbuchen(v.mieter(), offen,
                        Buchungsgrund.HAUS_MIETE)) {
                    throw new IllegalStateException("Hausmiete nicht gedeckt trotz Pruefung: "
                            + v.mieter());
                }
                return true;
            });
            return ok ? new Posten(Ausgang.BEZAHLT, v, offen, "")
                    : new Posten(Ausgang.VERALTET, v, 0L, "");
        }
        // 0 heisst "nie raeumen" - Mietregel.raeumungsreif wirft bei 0, darum vorher fragen.
        int schranke = werte.get().ausfaelleBisRaeumung();
        if (schranke > 0 && Mietregel.raeumungsreif(v.ausfaelle(), schranke)) {
            return raeumeImLauf(v);
        }
        boolean ok = ablage.setzeMiete(v, neuBis, v.ausfaelle() + 1);
        return ok ? new Posten(Ausgang.GESPERRT, v, offen, steuer ? GRUND_STEUERSCHULD : "")
                : new Posten(Ausgang.VERALTET, v, 0L, "");
    }

    /** Vertrag beenden, Kaution mit der Schuld verrechnen - EIN Zug. */
    private Posten raeumeImLauf(Hausvertrag v) {
        long schuld = v.schuld();
        long ueberschuss = v.kaution() > schuld ? v.kaution() - schuld : 0L;
        long neueSchuld = schuld > v.kaution() ? schuld - v.kaution() : 0L;
        Instant jetzt = uhr.get();
        boolean ok = zug.fuehreAus(() -> {
            if (!ablage.loesche(v)) {
                return false;
            }
            ablage.mehreHausschuld(v.mieter(), neueSchuld, jetzt);
            if (ueberschuss > 0L) {
                kasse.gutschreiben(v.mieter(), ueberschuss,
                        Buchungsgrund.HAUS_KAUTION_ZURUECK);
            }
            return true;
        });
        return ok ? new Posten(Ausgang.GERAEUMT, v, neueSchuld, "")
                : new Posten(Ausgang.VERALTET, v, 0L, "");
    }
}
