package de.freimarken.kern;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * DIE GEGNER [12.12.2026, Q45, Entwurf Minibosse]: alles, was {@code gegner.yml} sagt -
 * fertig gelesen und geprueft vom {@link Gegnerleser}.
 *
 * <p>Drei Ebenen: {@link #arten} (WAS ein Gegner ist), {@link #welten} (WO und WIE er
 * erscheint) und {@link #beute} (benannte Tabellen). Das Programm kennt keinen
 * Gegnernamen: Jeder Boss, jeder besondere Mob und jedes Glueckstier ist eine Zeile der
 * Datei, seine Faehigkeiten sind {@link Baustein}e aus einer festen Tafel.
 *
 * <p><b>Goldmark ist hier nicht ausdrueckbar</b>: Es gibt keinen Schluessel dafuer, der
 * Leser klagt ueber jeden Schluessel, der mit {@code gold} beginnt, und Beute ist nur ein
 * Vanilla-Gegenstand - nie ein Los, ein Gutschein oder ein Lockmittel.
 */
public record Gegnerwerte(boolean an, int taktTicks, int hoechstensGleichzeitig,
                          int ankuendigungRadius, int leine, int rueckzugSekunden,
                          int gruppenzuschlagProzent, int gruppenzuschlagBis,
                          int netzHoechstens, int netzSchaden, Set<String> netzWelten,
                          int vorlaufSekunden,
                          Anteilwerte anteil, Map<String, Art> arten,
                          Map<String, Map<String, Auftritt>> welten,
                          Map<String, Beutetabelle> beute, Titelwerte titel,
                          Chronikwerte chronik, int leineTiefe, Ueberfallwerte ueberfall) {

    /** Die Leinentiefe ab Werk [R49 A]: bis 20 Bloecke unter dem Ort (frueher fest im Code). */
    public static final int LEINE_TIEFE_VORGABE = 20;

    /** Ohne Datei: aus, nichts erscheint. */
    public static final Gegnerwerte AUS = new Gegnerwerte(false, 10, 8, 160, 24, 60, 25, 4,
            3, 2, Set.of(), 10, Anteilwerte.VORGABE, Map.of(), Map.of(), Map.of(),
            Titelwerte.LEER, Chronikwerte.VORGABE);

    /** Ohne die Felder der Runde 49 [R49 A]: Leinentiefe 20, keine Ueberfaelle. */
    public Gegnerwerte(boolean an, int taktTicks, int hoechstensGleichzeitig,
                       int ankuendigungRadius, int leine, int rueckzugSekunden,
                       int gruppenzuschlagProzent, int gruppenzuschlagBis,
                       int netzHoechstens, int netzSchaden, Set<String> netzWelten,
                       int vorlaufSekunden, Anteilwerte anteil, Map<String, Art> arten,
                       Map<String, Map<String, Auftritt>> welten,
                       Map<String, Beutetabelle> beute, Titelwerte titel,
                       Chronikwerte chronik) {
        this(an, taktTicks, hoechstensGleichzeitig, ankuendigungRadius, leine,
                rueckzugSekunden, gruppenzuschlagProzent, gruppenzuschlagBis, netzHoechstens,
                netzSchaden, netzWelten, vorlaufSekunden, anteil, arten, welten, beute, titel,
                chronik, LEINE_TIEFE_VORGABE, Ueberfallwerte.AUS);
    }

    /**
     * Die Chronik der Siege [Y47]: hoechstens {@code jeTag} Zeilen je Gegnerart und Welt an
     * einem Tag (0 = keine), dazu hoechstens {@code jeTagGesamt} Zeilen an einem Tag ueber
     * alle Gegner und Welten (0 = ohne diese Grenze) - sonst verdraengten die Siege die
     * uebrige Chronik. {@code name} ist der Text der Zeile mit {gegner} und {welt}.
     */
    public record Chronikwerte(int jeTag, int jeTagGesamt, String name) {
        public static final Chronikwerte VORGABE = new Chronikwerte(1, 3, "{gegner} ({welt})");
    }

    /** Eine Titelstufe [Q45 G3]: ab so vielen Siegen dieser Kosmetik-Posten (nur-belohnung). */
    public record Titelstufe(int ab, String kosmetik) {
    }

    /**
     * Der WOCHENBESTE BEZWINGER [13.12.2026, B48]: wer in einer Woche (Montag bis Sonntag,
     * {@code zeit.zone}) die meisten Siege hat, bekommt einmal {@code mark} (neues Geld,
     * Buchungsgrund gegner_wochenbester) und den Posten {@code kosmetik} (leer = keiner).
     * {@link #KEINER}: 0 Mark und kein Posten - dann gibt es keinen Wochenabschluss.
     */
    public record Wochenbester(long mark, String kosmetik) {
        public static final Wochenbester KEINER = new Wochenbester(0L, null);

        public Wochenbester {
            if (mark < 0L) {
                throw new IllegalArgumentException("Der Wochenbeste bekommt keine Schuld");
            }
        }

        /** Ob es etwas zu vergeben gibt. */
        public boolean an() {
            return mark > 0L || kosmetik != null;
        }
    }

    /**
     * Die Titelstufen je Welt [Q45 G3]. {@code zaehltAls}: Siege dieser Welt zaehlen fuer
     * jene (Vogtei fuer die Kornmark - es gibt keinen Titel nur fuer Zahlende).
     * {@code wochenbester} [B48]: der Preis des Wochenbesten der Rangliste Bezwinger.
     */
    public record Titelwerte(Map<String, String> zaehltAls,
                             Map<String, List<Titelstufe>> welten, Wochenbester wochenbester,
                             Map<String, List<Titelstufe>> arten) {
        public static final Titelwerte LEER = new Titelwerte(Map.of(), Map.of());

        /** Ohne Wochenbesten [Q45 G3]. */
        public Titelwerte(Map<String, String> zaehltAls, Map<String, List<Titelstufe>> welten) {
            this(zaehltAls, welten, Wochenbester.KEINER);
        }

        /** Ohne Titelleitern je Art [B48]. */
        public Titelwerte(Map<String, String> zaehltAls, Map<String, List<Titelstufe>> welten,
                          Wochenbester wochenbester) {
            this(zaehltAls, welten, wochenbester, Map.of());
        }

        public Titelwerte {
            if (wochenbester == null) {
                wochenbester = Wochenbester.KEINER;
            }
            zaehltAls = Map.copyOf(zaehltAls);
            Map<String, List<Titelstufe>> w = new LinkedHashMap<>();
            welten.forEach((k, v) -> w.put(k, List.copyOf(v)));
            welten = java.util.Collections.unmodifiableMap(w);
            Map<String, List<Titelstufe>> a = new LinkedHashMap<>();
            (arten == null ? Map.<String, List<Titelstufe>>of() : arten)
                    .forEach((k, v) -> a.put(k, List.copyOf(v)));
            arten = java.util.Collections.unmodifiableMap(a);
        }

        /**
         * Die Posten der Titelleiter einer ART [R49 A] (Wither, Waerter, Drache, Ueberfall
         * - der Name wie in gegner_kampf.art), die bei so vielen Siegen zustehen.
         */
        public List<String> zustehendArt(String art, int siege) {
            List<String> aus = new java.util.ArrayList<>();
            for (Titelstufe s : arten.getOrDefault(art, List.of())) {
                if (siege >= s.ab()) {
                    aus.add(s.kosmetik());
                }
            }
            return aus;
        }

        /** Fuer welche Titelwelt ein Sieg in dieser Welt zaehlt. */
        public String titelwelt(String welt) {
            return zaehltAls.getOrDefault(welt, welt);
        }

        /** Alle Welten, deren Siege fuer diese Titelwelt zaehlen - sie selbst eingeschlossen. */
        public Set<String> weltenFuer(String titelwelt) {
            Set<String> aus = new java.util.TreeSet<>();
            aus.add(titelwelt);
            zaehltAls.forEach((von, nach) -> {
                if (nach.equals(titelwelt)) {
                    aus.add(von);
                }
            });
            return aus;
        }

        /** Die Posten, die bei so vielen Siegen in dieser Titelwelt zustehen. */
        public List<String> zustehend(String titelwelt, int siege) {
            List<String> aus = new java.util.ArrayList<>();
            for (Titelstufe s : welten.getOrDefault(titelwelt, List.of())) {
                if (siege >= s.ab()) {
                    aus.add(s.kosmetik());
                }
            }
            return aus;
        }
    }

    public Gegnerwerte {
        if (ueberfall == null) {
            ueberfall = Ueberfallwerte.AUS;
        }
        netzWelten = Set.copyOf(netzWelten);
        arten = Map.copyOf(arten);
        Map<String, Map<String, Auftritt>> w = new LinkedHashMap<>();
        welten.forEach((name, liste) -> w.put(name, Map.copyOf(liste)));
        welten = java.util.Collections.unmodifiableMap(w);
        beute = Map.copyOf(beute);
    }

    /**
     * Die Beutetabelle dieser Art, {@code null} ohne eigene Beute (Vanilla-Bosse). Nie
     * {@code beute().get(art.beute())}: Die Tafel ist unveraenderlich, und so eine wirft bei
     * {@code get(null)} - damit fiel am 23.12.2026 der ganze Start um.
     */
    public Beutetabelle tabelleVon(Art art) {
        return art.beute() == null ? null : beute.get(art.beute());
    }

    /** Die Stufe einer Art. Bosse haben Kampf, Topf und Bossleiste; die anderen nicht. */
    public enum Stufe {
        /** Ein besonderer Mob: aufgewertetes natuerliches Wesen, Jaegerlohn mal Faktor. */
        ELITE,
        /** Ein Glueckstier: flieht, verschwindet, gibt nur Werkstoffe. */
        GLUECKSTIER,
        /** Ein Miniboss mit Kampf, Bossleiste, Topf und Beute. */
        MINIBOSS,
        /**
         * Ein VANILLA-BOSS [R49 A]: Wither, Waerter, Enderdrache, Grosser Waechter. Das Plugin
         * erzeugt ihn nie und ersetzt keine KI - es UEBERNIMMT ein vorhandenes Wesen (Weg
         * {@link Gegnerablage.Weg#UEBERNAHME}) und fuehrt den Kampf mit: Topf, persoenliche
         * Beute, Titel, Chronik. Kein Lockmittel, kein wildes Erscheinen.
         */
        VANILLA;

        /** Nur der Miniboss: vom Plugin erzeugt (wild, Lockmittel, Truhenwache). */
        public boolean istBoss() {
            return this == MINIBOSS;
        }

        /** Ein uebernommener Vanilla-Boss [R49 A]. */
        public boolean istVanilla() {
            return this == VANILLA;
        }

        /** Ob ein Kampf mit Topf, Anteil und Titel gefuehrt wird [R49 A]: Miniboss oder Vanilla. */
        public boolean hatKampf() {
            return this == MINIBOSS || this == VANILLA;
        }
    }

    /** Welche Bossleiste ein Kampf zeigt [R49 A]: die des Wesens (umbenannt) oder eine eigene. */
    public enum Leiste { VANILLA, EIGENE }

    /**
     * Ob ein Vanilla-Boss Bloecke aendert [R49 A]: {@code NIE} (die Riegel der Gegnerwache)
     * oder {@code VANILLA} (nur Wither in einer Welt ohne Besitzeinheiten - der Leser prueft).
     * [R50 B50] Beim Enderdrachen ebenso erlaubt: NIE = Blockschutz im Kampfgebiet, VANILLA =
     * aus (alles wie in Minecraft).
     */
    public enum Bloecke { NIE, VANILLA }

    /**
     * Wohin die Vanilla-Beute eines Vanilla-Bosses geht [R49 A] - immer ins Inventar oder
     * Abholfach, nie auf den Boden, ausser {@code BODEN}. {@code ERBAUER}: an den Erbauer
     * (Wither), wenn er mindestens den Mindestanteil hat - sonst an den Bezwinger.
     */
    public enum Vanillabeute { BEZWINGER, ERBAUER, BODEN }

    /**
     * Die Vanilla-Erfahrung eines Vanilla-Bosses [R49 A]: {@code ANTEIL} nach Anteil an die
     * Teilnehmer, {@code VANILLA} wie im Spiel (Kugeln am Boden), {@code KEINE}.
     */
    public enum Erfahrung { ANTEIL, VANILLA, KEINE }

    /** Das Drachenei beim ersten Sieg [R49 A]: an den Bezwinger, wie Vanilla, oder ausgestellt. */
    public enum Erstsiegei { BEZWINGER, VANILLA, AUSSTELLEN }

    /**
     * [R51 E51] Das EI-PODEST ({@code ei-podest: {welt, x, y, z}}): der Block, auf dem das Ei
     * des ersten Sieges bei {@code erstsieg-ei: ausstellen} steht. {@code welt} ist der Name
     * wie unter {@code welten:} der config.yml (nicht der Weltschluessel).
     */
    public record Eipodest(String welt, int x, int y, int z) {
        public Eipodest {
            if (welt == null || welt.isBlank()) {
                throw new IllegalArgumentException("Ein Ei-Podest ohne Welt");
            }
        }

        /** "altfurt 10 -60 20" - fuer Bericht und Protokoll. */
        public String text() {
            return welt + " " + x + " " + y + " " + z;
        }
    }

    /**
     * Bett-, Seelenanker- und eigene Kristallexplosionen am Drachen im Kampfgebiet [R49b F49d]:
     * {@code VANILLA} wie im Spiel (Schaden, zaehlt nicht als Spielerschaden), {@code GESPERRT}
     * ohne Schaden - nur am Abend (im Fenster oder im uebernommenen Kampf), sonst Vanilla.
     */
    public enum Explosionen { VANILLA, GESPERRT }

    /** Die Form des Taktes eines Platzes [R49 A] - je Auftritt genau eine. */
    public enum Taktform { ABKLINGZEIT, TOEPFE_JE_TAG, TERMIN }

    /**
     * Der DRACHENABEND [R49 A]: ein Termin je Woche ({@code wochentag}, {@code uhrzeit} in
     * der Zone der config.yml {@code zeit.zone}), Ansage {@code vorlaufMinuten} vorher. Das
     * Fenster beginnt zur Uhrzeit und dauert {@code kampf-hoechstens-minuten}. Gerechnet wird
     * mit Ortszeit; gespeichert wird ein Zeitpunkt (UTC).
     */
    public record Termin(java.time.DayOfWeek wochentag, java.time.LocalTime uhrzeit,
                         int vorlaufMinuten) {
        public Termin {
            if (wochentag == null || uhrzeit == null || vorlaufMinuten < 0) {
                throw new IllegalArgumentException("Ein Termin braucht Wochentag, Uhrzeit und"
                        + " einen Vorlauf ab 0");
            }
        }

        /** Der letzte Beginn am oder vor {@code jetzt}. */
        public java.time.Instant letzterBeginn(java.time.Instant jetzt, java.time.ZoneId zone) {
            java.time.ZonedDateTime ort = jetzt.atZone(zone);
            java.time.LocalDate tag = ort.toLocalDate().with(
                    java.time.temporal.TemporalAdjusters.previousOrSame(wochentag));
            java.time.Instant beginn = tag.atTime(uhrzeit).atZone(zone).toInstant();
            if (beginn.isAfter(jetzt)) {
                beginn = tag.minusWeeks(1).atTime(uhrzeit).atZone(zone).toInstant();
            }
            return beginn;
        }

        /** Der naechste Beginn NACH {@code jetzt}. */
        public java.time.Instant naechsterBeginn(java.time.Instant jetzt, java.time.ZoneId zone) {
            java.time.LocalDate tag = letzterBeginn(jetzt, zone).atZone(zone).toLocalDate();
            return tag.plusWeeks(1).atTime(uhrzeit).atZone(zone).toInstant();
        }

        /**
         * Das laufende Fenster {@code [beginn, beginn + dauer)} - oder null ausserhalb. Ein
         * Fenster ueber Mitternacht (Samstag 23:30 + 60 Minuten) gehoert zum Samstag.
         */
        public Fenster fenster(java.time.Instant jetzt, java.time.ZoneId zone,
                               int dauerMinuten) {
            java.time.Instant beginn = letzterBeginn(jetzt, zone);
            java.time.Instant ende = beginn.plus(java.time.Duration.ofMinutes(
                    Math.max(1, dauerMinuten)));
            return jetzt.isBefore(ende) ? new Fenster(beginn, ende) : null;
        }
    }

    /** Ein Zeitfenster {@code [beginn, ende)} [R49 A]. */
    public record Fenster(java.time.Instant beginn, java.time.Instant ende) {
    }

    /**
     * Der TAKT eines Platzes [R49 A]: {@code abklingzeit-minuten} (nach dem Sieg so lange
     * kein Topf), {@code toepfe-je-tag} (so viele Siege mit Topf je Welt und Ortstag) oder
     * {@code termin} (nur im Fenster des Termins, ein Topf je Termin). Genau eine Form.
     */
    public record Takt(Taktform form, int minuten, int toepfeJeTag, Termin termin) {
        public Takt {
            if (form == null || (form == Taktform.TERMIN) != (termin != null)) {
                throw new IllegalArgumentException("Ein Takt braucht eine Form - Termin genau"
                        + " bei der Form TERMIN");
            }
        }

        /** Abklingzeit in Minuten. */
        public static Takt abklingzeit(int minuten) {
            return new Takt(Taktform.ABKLINGZEIT, Math.max(1, minuten), 0, null);
        }

        /** So viele Toepfe je Ortstag. */
        public static Takt toepfeJeTag(int toepfe) {
            return new Takt(Taktform.TOEPFE_JE_TAG, 0, Math.max(0, toepfe), null);
        }

        /** Ein Topf je Termin. */
        public static Takt termin(Termin termin) {
            return new Takt(Taktform.TERMIN, 0, 0, termin);
        }

        /**
         * Hoechstens so viele Toepfe an einem Tag - fuer die Obergrenze neuen Geldes:
         * Abklingzeit aufgerundet {@code 1440 / minuten}, Toepfe je Tag, Termin 1 (der
         * hoechste Tag einer Woche).
         */
        public long rundenJeTag() {
            return switch (form) {
                case ABKLINGZEIT -> {
                    long m = Math.max(1L, minuten);
                    yield (1440L + m - 1L) / m;
                }
                case TOEPFE_JE_TAG -> toepfeJeTag;
                case TERMIN -> 1L;
            };
        }
    }

    /**
     * Die UEBERNAHME eines Vanilla-Bosses je Welt [R49 A] - nur bei Stufe vanilla, alles aus
     * der Datei. {@code gruende}: Spawngruende (klein, wie Bukkit), unter denen ein Wesen
     * uebernommen wird (leer = jeder). Wither: {@code ankunftAbstand} (Bloecke von der
     * Ankunft), {@code jeErbauer}, {@code hoechstensJeWelt}, {@code erstattung} (Gegenstand
     * -> Menge beim Neustart). Drache: {@code kampfRadius} um das Portal, {@code wecken}
     * (abend, ritual), {@code ritualRadius}, {@code erstsiegEi}, {@code netzHoechstens} (0 =
     * die allgemeine Zahl), {@code explosionen} (Betten und Anker am Abend), {@code
     * kristallBeitrag} ("abgewehrt" je zerstoertem Heilkristall) [R49b F49d]. Grosser
     * Waechter: {@code struktur} (Paper-Strukturschluessel, leer = ueberall). [R51 E51]
     * {@code eiPodest}: wo das Ei bei {@code erstsieg-ei: ausstellen} steht (null = keins).
     */
    public record Uebernahme(Set<String> gruende, int ankunftAbstand, int jeErbauer,
                             int hoechstensJeWelt, Map<String, Integer> erstattung,
                             int kampfRadius, Set<String> wecken, int ritualRadius,
                             Erstsiegei erstsiegEi, int netzHoechstens, String struktur,
                             Explosionen explosionen, int kristallBeitrag,
                             Eipodest eiPodest) {
        /** Die Wecken-Namen [R49 A]: der Drachenabend des Plugins, das Kristallritual. */
        public static final Set<String> WECKEN_NAMEN = Set.of("abend", "ritual");

        public Uebernahme {
            gruende = Set.copyOf(gruende);
            erstattung = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(erstattung));
            wecken = Set.copyOf(wecken);
            if (erstsiegEi == null) {
                erstsiegEi = Erstsiegei.BEZWINGER;
            }
            if (explosionen == null) {
                explosionen = Explosionen.VANILLA;
            }
        }

        /** [R51 E51] Ohne Ei-Podest - wie bisher. */
        public Uebernahme(Set<String> gruende, int ankunftAbstand, int jeErbauer,
                          int hoechstensJeWelt, Map<String, Integer> erstattung,
                          int kampfRadius, Set<String> wecken, int ritualRadius,
                          Erstsiegei erstsiegEi, int netzHoechstens, String struktur,
                          Explosionen explosionen, int kristallBeitrag) {
            this(gruende, ankunftAbstand, jeErbauer, hoechstensJeWelt, erstattung, kampfRadius,
                    wecken, ritualRadius, erstsiegEi, netzHoechstens, struktur, explosionen,
                    kristallBeitrag, null);
        }

        /** Ob das Kristallritual der Spieler den Drachen wecken darf. */
        public boolean ritualFrei() {
            return wecken.contains("ritual");
        }

        /** Ob das Plugin den Drachen am Termin weckt. */
        public boolean weckeAmAbend() {
            return wecken.contains("abend");
        }
    }

    /**
     * Die UEBERFAELLE [R49 A] (Block {@code ueberfall:}): nur in {@code welten}, nie mit fremdem
     * Besitz im Umkreis {@code pruefRadius}, hoechstens {@code hoechstensGleichzeitig} zugleich.
     * Kein Topf (der Jaegerlohn bleibt der Geldweg). {@code abklingzeitMinuten}: der Platz der
     * persoenlichen Beute je Welt. {@code art}: der Name in gegner_kampf.art und unter
     * titel.arten (Dorfretter). {@code hauptmann}/{@code bannerherr}: Elite-Arten (leer = aus).
     */
    public record Ueberfallwerte(boolean an, Set<String> welten, int pruefRadius,
                                 int hoechstensGleichzeitig, int spielerSchadenMindestProzent,
                                 int abklingzeitMinuten, int kampfHoechstensMinuten,
                                 String art, String anzeige, String beute, String hauptmann,
                                 String bannerherr, boolean flascheZurueck,
                                 int hoechstensMinuten) {
        /** [R50 A50] So lange zaehlt ein Ueberfall hoechstens gegen die Grenze (Vorgabe). */
        public static final int HOECHSTENS_MINUTEN_VORGABE = 60;

        public static final Ueberfallwerte AUS = new Ueberfallwerte(false, Set.of(), 112, 3, 70,
                720, 60, "ueberfall", "Ueberfall", null, null, null, true);

        public Ueberfallwerte {
            welten = Set.copyOf(welten);
        }

        /** Ohne die Hoechstdauer [R50 A50]: es gilt die Vorgabe (60 Minuten). */
        public Ueberfallwerte(boolean an, Set<String> welten, int pruefRadius,
                              int hoechstensGleichzeitig, int spielerSchadenMindestProzent,
                              int abklingzeitMinuten, int kampfHoechstensMinuten,
                              String art, String anzeige, String beute, String hauptmann,
                              String bannerherr, boolean flascheZurueck) {
            this(an, welten, pruefRadius, hoechstensGleichzeitig, spielerSchadenMindestProzent,
                    abklingzeitMinuten, kampfHoechstensMinuten, art, anzeige, beute, hauptmann,
                    bannerherr, flascheZurueck, HOECHSTENS_MINUTEN_VORGABE);
        }

        /**
         * [R50 A50] Ob ein Ueberfall, der seit {@code startMs} besteht, noch gegen die Grenze
         * {@code hoechstens-gleichzeitig} zaehlt: ohne Hoechstdauer (0) oder ohne bekannten
         * Beginn (0) immer; sonst nur, solange er nicht LAENGER als die Hoechstdauer besteht.
         */
        public boolean zaehlt(long startMs, long nunMs) {
            return hoechstensMinuten <= 0 || startMs <= 0L
                    || nunMs - startMs <= hoechstensMinuten * 60_000L;
        }

        /** Ob in dieser Welt ein Ueberfall beginnen darf. */
        public boolean erlaubt(String welt) {
            return an && welten.contains(welt);
        }
    }

    /** Wo ein Boss stehen darf - siehe {@link Gegnerort}. */
    public enum Ortsregel { OFFEN, MEER, EIGENE_EINHEIT }

    /** Tageszeit-Bedingung fuer das wilde Erscheinen. */
    public enum Tageszeit { EGAL, NACHT, TAG }

    /**
     * Eine Faehigkeit: Typ aus der Bausteintafel, dazu die Werte der Zeile. Gemeinsame
     * Felder (fuer jeden Typ): {@code alle-sekunden}, {@code ab-leben-prozent},
     * {@code einmal}, {@code reichweite}.
     */
    public record Baustein(String name, String typ, Map<String, Object> werte) {
        public Baustein {
            werte = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(werte));
        }

        /** Eine ganze Zahl der Zeile - sonst die Vorgabe. */
        public int zahl(String schluessel, int vorgabe) {
            Object w = werte.get(schluessel);
            return w instanceof Number n ? n.intValue() : vorgabe;
        }

        /** Eine Kommazahl der Zeile - sonst die Vorgabe. */
        public double kommazahl(String schluessel, double vorgabe) {
            Object w = werte.get(schluessel);
            return w instanceof Number n ? n.doubleValue() : vorgabe;
        }

        /** Ein Text der Zeile (klein) - sonst die Vorgabe. */
        public String text(String schluessel, String vorgabe) {
            Object w = werte.get(schluessel);
            return w == null ? vorgabe : String.valueOf(w).trim().toLowerCase(java.util.Locale.ROOT);
        }

        /** Ein Ja/Nein der Zeile - sonst die Vorgabe. */
        public boolean jaNein(String schluessel, boolean vorgabe) {
            Object w = werte.get(schluessel);
            return w instanceof Boolean b ? b : vorgabe;
        }

        public int alleSekunden() {
            return zahl("alle-sekunden", 10);
        }

        public int abLebenProzent() {
            return zahl("ab-leben-prozent", 100);
        }

        public boolean einmal() {
            return jaNein("einmal", false);
        }

        public int reichweite() {
            return zahl("reichweite", 16);
        }
    }

    /**
     * Eine Gegnerart.
     *
     * @param topf            ganze Mark je Sieg, fest, nach Beitrag geteilt (0 = kein Topf)
     * @param lockmittelPreis Mark beim Haendler, 0 = kein Lockmittel; nie unter dem Topf
     * @param lohnFaktor      fuer ELITE: Jaegerlohn der Basis mal diesen Faktor
     * @param lockmittelGegenstand der Vanilla-Gegenstand des Lockmittels [Q45 G3]
     * @param lockmittelName       sein Name im Inventar [Q45 G3]
     */
    public record Art(String name, String anzeige, Stufe stufe, String basis,
                      Map<String, Double> attribute, Map<String, String> ausruestung,
                      Set<String> immun, long topf, long lockmittelPreis, String beute,
                      String partikel, int lebensdauerSekunden, int lohnFaktor,
                      List<Baustein> bausteine, String lockmittelGegenstand,
                      String lockmittelName, Schalter schalter) {
        public Art {
            attribute = Map.copyOf(attribute);
            ausruestung = Map.copyOf(ausruestung);
            immun = Set.copyOf(immun);
            bausteine = List.copyOf(bausteine);
            if (schalter == null) {
                schalter = Schalter.VORGABE;
            }
        }

        /** Ohne Schalter der Runde 49: die Vorgabe (wie bisher). */
        public Art(String name, String anzeige, Stufe stufe, String basis,
                   Map<String, Double> attribute, Map<String, String> ausruestung,
                   Set<String> immun, long topf, long lockmittelPreis, String beute,
                   String partikel, int lebensdauerSekunden, int lohnFaktor,
                   List<Baustein> bausteine, String lockmittelGegenstand,
                   String lockmittelName) {
            this(name, anzeige, stufe, basis, attribute, ausruestung, immun, topf,
                    lockmittelPreis, beute, partikel, lebensdauerSekunden, lohnFaktor, bausteine,
                    lockmittelGegenstand, lockmittelName, Schalter.VORGABE);
        }

        /** Die Leine dieser Art in Bloecken - eigene oder die allgemeine; 0 = keine Leine. */
        public int leine(int allgemein) {
            return schalter.leine() < 0 ? allgemein : schalter.leine();
        }

        /** Die Leinentiefe dieser Art - eigene oder die allgemeine. */
        public int leineTiefe(int allgemein) {
            return schalter.leineTiefe() < 0 ? allgemein : schalter.leineTiefe();
        }

        /** Der Mindestanteil dieser Art in Prozent - eigener oder der allgemeine. */
        public int mindestProzent(int allgemein) {
            return schalter.mindestProzent() < 0 ? allgemein : schalter.mindestProzent();
        }

        /** Das Grundleben vor dem Gruppenzuschlag. */
        public double leben() {
            return attribute.getOrDefault("max_health", 20.0);
        }

        public boolean hatLockmittel() {
            return lockmittelPreis > 0L;
        }
    }

    /**
     * Die SCHALTER JE ART [R49 A, Entwurf Vanilla-Bosse 2.1] - alle aus der Datei.
     *
     * @param bleibt          das Wesen bleibt bei Rueckzug und Neustart (nie {@code remove()})
     * @param leine           eigene Leine in Bloecken, 0 = keine; -1 = die allgemeine
     * @param leineTiefe      eigene Leinentiefe, -1 = die allgemeine ({@code leine-tiefe})
     * @param gruppenzuschlag ob das Leben je Teilnehmer waechst
     * @param leiste          Vanilla-Leiste (umbenannt) oder eine eigene
     * @param bloecke         ob er Bloecke aendert (nur Vanilla-Bosse)
     * @param vanillaBeute    wohin die Vanilla-Beute geht (nur Vanilla-Bosse)
     * @param erfahrung       was mit der Vanilla-Erfahrung geschieht (nur Vanilla-Bosse)
     * @param mindestProzent  eigener Mindestanteil fuer Topf und Beute, -1 = der allgemeine
     *                        (Drache 1 - bei 20 Teilnehmern laege jeder bei 5 %)
     */
    public record Schalter(boolean bleibt, int leine, int leineTiefe, boolean gruppenzuschlag,
                           Leiste leiste, Bloecke bloecke, Vanillabeute vanillaBeute,
                           Erfahrung erfahrung, int mindestProzent) {
        /** Wie bisher: Minibosse verschwinden, allgemeine Leine, Zuschlag an, eigene Leiste. */
        public static final Schalter VORGABE = new Schalter(false, -1, -1, true, Leiste.EIGENE,
                Bloecke.NIE, Vanillabeute.BEZWINGER, Erfahrung.KEINE, -1);

        public Schalter {
            if (leiste == null || bloecke == null || vanillaBeute == null || erfahrung == null) {
                throw new IllegalArgumentException("Schalter brauchen Leiste, Bloecke, Beute"
                        + " und Erfahrung");
            }
        }
    }

    /** Das wilde Erscheinen: Ersatz eines natuerlichen Spawns. */
    public record Wild(Set<String> ersetzt, int chancePromille, Set<String> biome,
                       int hoeheVon, int hoeheBis, Tageszeit zeit, boolean nurGewitter) {
        public Wild {
            ersetzt = Set.copyOf(ersetzt);
            biome = Set.copyOf(biome);
        }

        /** Ob ein Spawn dieser Art an diesem Ort ueberhaupt in Frage kommt. */
        public boolean passt(String wesen, String biom, int hoehe, boolean nacht,
                             boolean gewitter) {
            if (!ersetzt.contains(wesen)) {
                return false;
            }
            if (!biome.isEmpty() && !biome.contains(biom)) {
                return false;
            }
            if (hoehe < hoeheVon || hoehe > hoeheBis) {
                return false;
            }
            if (nurGewitter && !gewitter) {
                return false;
            }
            return switch (zeit) {
                case EGAL -> true;
                case NACHT -> nacht;
                case TAG -> !nacht;
            };
        }
    }

    /** Die Truhenwache: das erste Fuellen einer Strukturtruhe weckt den Waechter. */
    public record Truhenwache(Set<String> truhen, int prozent) {
        public Truhenwache {
            truhen = Set.copyOf(truhen);
        }
    }

    /**
     * Wie eine Art in EINER Welt erscheint. {@code wild} und {@code truhenwache} duerfen
     * fehlen (null); {@code lockmittel} gilt nur, wenn die Art ein Lockmittel hat.
     * [R49 A] {@code takt}: der Takt des Platzes (bei Minibossen immer die Abklingzeit);
     * {@code kampfHoechstensMinuten}: so lange haelt ein Kampf seinen Platz, danach laeuft er
     * ohne Topf weiter; {@code uebernahme}: nur bei Vanilla-Bossen (sonst null).
     */
    public record Auftritt(String welt, String art, Ortsregel ort, int abklingzeitMinuten,
                           Wild wild, boolean lockmittel, Truhenwache truhenwache,
                           int mindestInselstufe, Takt takt, int kampfHoechstensMinuten,
                           Uebernahme uebernahme) {
        /** Die Hoechstdauer eines Kampfes ab Werk [R49 A]. */
        public static final int KAMPF_HOECHSTENS_VORGABE = 30;

        public Auftritt {
            if (takt == null) {
                takt = Takt.abklingzeit(abklingzeitMinuten);
            }
            if (kampfHoechstensMinuten < 1) {
                kampfHoechstensMinuten = KAMPF_HOECHSTENS_VORGABE;
            }
        }

        /** Wie bisher (Minibosse): Takt ist die Abklingzeit. */
        public Auftritt(String welt, String art, Ortsregel ort, int abklingzeitMinuten,
                        Wild wild, boolean lockmittel, Truhenwache truhenwache,
                        int mindestInselstufe) {
            this(welt, art, ort, abklingzeitMinuten, wild, lockmittel, truhenwache,
                    mindestInselstufe, Takt.abklingzeit(abklingzeitMinuten),
                    KAMPF_HOECHSTENS_VORGABE, null);
        }
    }

    /** Eine Zeile einer Beutetabelle; {@code gegenstand == null} heisst "nichts". */
    public record Beutezeile(String name, String gegenstand, int von, int bis, int gewicht,
                             String anzeige, Map<String, Integer> verzauberungen) {
        public Beutezeile {
            verzauberungen = Map.copyOf(verzauberungen);
        }
    }

    /** Eine benannte Beutetabelle: so viele Wuerfe je berechtigtem Teilnehmer. */
    public record Beutetabelle(String name, int wuerfe, List<Beutezeile> zeilen) {
        public Beutetabelle {
            zeilen = List.copyOf(zeilen);
        }
    }

    /**
     * Die Gewichte der Anteilsrechnung - siehe {@link Gegnertopf}. Brand [G48]:
     * {@code brandUrsachen} (klein, wie {@code immun:}) zaehlen fuer den Spieler, der den
     * Boss hoechstens {@code brandFristSekunden} vorher zuletzt SELBST traf
     * ({@link Gegnertopf#brandVon}); 0 Sekunden = fuer niemanden. Ein SCHLAG ist nur ein
     * Treffer mit Schaden aus {@code schlagUrsachen} ({@link Gegnertopf#eigenerSchlag}) -
     * Dornen-Rueckschaden und Wuerfe ohne Schaden nicht.
     */
    public record Anteilwerte(int gewichtSchaden, int gewichtHeilung, int gewichtAbgewehrt,
                              int anwesenheitJeMinute, int anwesenheitHoechstensProzent,
                              int mindestProzent, int spielerSchadenMindestProzent,
                              int jaegerFaktorProzent, String jaegerBeruf,
                              int brandFristSekunden, Set<String> brandUrsachen,
                              Set<String> schlagUrsachen) {
        /** Der Beruf, der als Jaeger zaehlt [Q45 G4] - ein Schluessel unter berufe:. */
        public static final String JAEGER_VORGABE = "jaeger";
        /**
         * Die Brandfrist ab Werk [G48]: Feueraspekt II brennt 8 s, Flamme 5 s (Vanilla), dazu
         * 2 s Luft fuer einen langsamen Takt.
         */
        public static final int BRAND_FRIST_VORGABE = 10;
        /**
         * Brandschaden ab Werk [G48]: nur das Nachbrennen (fire_tick - Feueraspekt, Flamme).
         * Nicht fire (Stehen im Feuerblock) und nicht lava: Umgebung, kein Schlag.
         */
        public static final Set<String> BRAND_VORGABE = Set.of("fire_tick");
        /**
         * Was ab Werk ein eigener Schlag ist [G48]: Nahkampf, Rundumschlag, eigenes Geschoss.
         * Nicht thorns - das ist Einstecken.
         */
        public static final Set<String> SCHLAG_VORGABE = Set.of("entity_attack",
                "entity_sweep_attack", "projectile");
        public static final Anteilwerte VORGABE = new Anteilwerte(100, 80, 40, 15, 15, 5, 70,
                125, JAEGER_VORGABE, BRAND_FRIST_VORGABE, BRAND_VORGABE, SCHLAG_VORGABE);

        public Anteilwerte {
            brandUrsachen = Set.copyOf(brandUrsachen);
            schlagUrsachen = Set.copyOf(schlagUrsachen);
        }
    }

    /** Der Auftritt dieser Art in dieser Welt - oder null. */
    public Auftritt auftritt(String welt, String art) {
        Map<String, Auftritt> liste = welten.get(welt);
        return liste == null ? null : liste.get(art);
    }
}
