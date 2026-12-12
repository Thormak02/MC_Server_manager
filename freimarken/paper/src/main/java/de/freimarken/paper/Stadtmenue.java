package de.freimarken.paper;

import de.freimarken.kern.Freistadtbuch;
import de.freimarken.kern.Parzelle;
import de.freimarken.kern.Stadtfeldplan;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

/**
 * Das Stadtmenue [09.12.2026, E12]: die Seiten des Ortsmenues {@code ratsherr} - beim
 * Ratsherrn und ueber {@code /freistadt} ohne Argument in einer Stadt.
 *
 * <p>Die Stadt ist die, in der die FIGUR steht (Block {@code x/z} der Figur), nicht die
 * des Spielers. Jede Tat geht durch die Nahten von {@link FreistadtBefehle} (benenne,
 * baueAus, setzeGebuehr, kasse, hebeAb) - Besitz, Recht und Steuersperre prueft dort das
 * Buch bzw. die Naht; das Menue graut fuer Fremde nur aus und hat keinen eigenen Riegel.
 * Der Ja-Knopf des Ausbaus traegt die ZIELSTUFE im Seitennamen: Ein zweites Ja kauft nie
 * eine zweite Stufe, das Buch sagt dann "veraltet".
 */
final class Stadtmenue implements Ortsmenues.Ortsseite {

    /** Das Ortsmenue der Figuren (Figurenliste.MENUES). */
    static final String MENUE = "ratsherr";
    /** Die Kennung einer Stadtfigur: davor, dahinter die UUID der Stadtkasse. */
    static final String KENNUNG = "ratsherr-";

    static final String UMBENENNEN = "st-umbenennen";
    static final String AUSBAU = "st-ausbau";
    static final String TU_AUSBAU = "st-tu-ausbau:";
    static final String GEBUEHR = "st-gebuehr";
    static final String TU_GEBUEHR = "st-tu-gebuehr:";
    static final String KASSE = "st-kasse";
    static final String KASSENBUCH = "st-kassenbuch";
    static final String ABHEBEN = "st-abheben";
    /** Das Stadtwappen [E14]: die Ja-Seite; {@code st-tu-wappen:<preis>} traegt es ein. */
    static final String WAPPEN = "st-wappen";
    static final String TU_WAPPEN = "st-tu-wappen:";
    /** Der Ratsherr je Stadt [E15]: Seite, Ja-Seiten, Taten (Ort bzw. 1/0 im Namen). */
    static final String RATSHERR = "st-ratsherr";
    static final String HIER = "st-hier";
    static final String TU_HIER = "st-tu-hier:";
    static final String AUS = "st-aus";
    static final String TU_AUS = "st-tu-aus:";
    /** Das Stadtfest [E18]: Seite, Paket, Ja-Seite, Tat, Absage (Werte im Seitennamen). */
    static final String FEST = "st-fest";
    static final String FEST_PAKET = "st-fest-paket:";
    static final String FEST_JA = "st-fest-ja:";
    static final String TU_FEST = "st-tu-fest:";
    static final String FEST_ABSAGE = "st-fest-absage";
    static final String TU_FEST_ABSAGE = "st-tu-fest-absage:";
    /** [A39, Pruefer] Die Buendnis-Auskunft beim Ratsherrn. */
    static final String BUENDNIS = "st-buendnis";
    /** [C40] Die Seite des Buendnisses: Auskunft in den Chat, Name per Eingabefenster. */
    static final String BUENDNIS_AUSKUNFT = "st-buendnis-auskunft";
    static final String BUENDNIS_NAME = "st-buendnis-name";
    /**
     * Hoechstens so viele Beginn-Knoepfe [E27] - mehr passen nicht in die Zeile (ab acht beginnt
     * sie ganz links, E23). Die Liste selbst steht in {@code stadtfest.beginn-stunden}.
     */
    static final int BEGINN_HOECHSTENS = 9;

    /** Laenger nimmt die Eingabe keinen Stadtnamen; die Regel selbst prueft das Buch. */
    static final int NAME_LAENGE = 32;
    /** Ein Betrag hat hoechstens so viele Ziffern. */
    static final int BETRAG_LAENGE = 12;

    private final Supplier<FreistadtBefehle> befehle;
    private final Sprache sprache;
    private Dialogeingabe fenster;
    private Spaeter spaeter;
    private Hausseiten.Oeffner oeffner;
    private de.freimarken.kern.Wappenbuch wappenbuch;
    private java.util.function.LongFunction<String> goldmark;
    private java.util.function.Consumer<java.util.UUID> nachWappen = kasse -> { };
    private java.util.function.Consumer<String> klage = zeile -> { };
    /** [E31] Die Wartesperre nach einem ungewissen Stadtwappen - dieselbe Regel wie Banner. */
    private Wappensperre wappensperre;
    private volatile de.freimarken.kern.Ratsherrorte orte;
    private Runnable neuStellen = () -> { };
    /** Das Stadtfest [E18] - null, bis gibFest lief; dann fehlt der Knopf. */
    private Supplier<de.freimarken.kern.Festbuch> festbuch;
    private Supplier<java.time.Instant> jetzt = java.time.Instant::now;
    private java.util.function.Function<java.time.Instant, String> uhrzeit = Object::toString;
    /**
     * [E29, Pruefer 27] Hielt die Drossel die Ansage DIESES Fests zurueck? (Festdrossel, nur
     * lesen) - Vorgabe: nein, ohne Drossel kein Hinweis.
     */
    private java.util.function.LongPredicate festGedrosselt = id -> false;
    /** Die Buendnisse [A39] - null, bis gibBuendnis lief; dann fehlt der Knopf. */
    private Supplier<de.freimarken.kern.Buendnisbuch> buendnisbuch;

    Stadtmenue(Supplier<FreistadtBefehle> befehle, Sprache sprache) {
        if (befehle == null || sprache == null) {
            throw new IllegalArgumentException("Das Stadtmenue braucht Befehle und Sprache");
        }
        this.befehle = befehle;
        this.sprache = sprache;
    }

    /** Das Eingabefenster (Umbenennen, Abheben) - einmal beim Start; ohne es kein Knopf. */
    void gibEingabe(Dialogeingabe fenster, Spaeter spaeter, Hausseiten.Oeffner oeffner) {
        if (fenster == null || spaeter == null || oeffner == null) {
            throw new IllegalArgumentException("Die Eingabe braucht Fenster, Spaeter und"
                    + " Oeffner");
        }
        this.fenster = fenster;
        this.spaeter = spaeter;
        this.oeffner = oeffner;
    }

    /**
     * Die Wappenrolle fuer die Seite [Stadtwappen] [09.12.2026, E14] - einmal beim Start;
     * ohne sie fehlt der Knopf.
     *
     * @param nachWappen wer nach einem Eintrag (auch einem ungewissen) die Kasse erfaehrt
     * @param klage      eine Zeile ins Protokoll (Stoerung)
     * @param sperre     [E31] die Wartesperre nach einer ungewissen Zahlung (Wappensperre,
     *                   wie beim Banner [A20]); sie schreibt die EINE Protokollzeile dazu
     */
    void gibWappen(de.freimarken.kern.Wappenbuch buch,
                   java.util.function.LongFunction<String> gold,
                   java.util.function.Consumer<java.util.UUID> nachWappen,
                   java.util.function.Consumer<String> klage, Wappensperre sperre) {
        if (buch == null || gold == null) {
            throw new IllegalArgumentException("Das Stadtwappen braucht Wappenbuch und"
                    + " Goldmark");
        }
        if (sperre == null) {
            throw new IllegalArgumentException("Das Stadtwappen braucht die Wartesperre");
        }
        this.wappensperre = sperre;
        this.wappenbuch = buch;
        this.goldmark = gold;
        this.nachWappen = nachWappen == null ? kasse -> { } : nachWappen;
        this.klage = klage == null ? zeile -> { } : klage;
    }

    /**
     * Die Ratsherren-Orte [09.12.2026, E15] - einmal beim Start; ohne sie fehlt der Knopf.
     *
     * @param neuStellen stellt die Ratsherren neu (der Abgleich nimmt nur die geaenderte)
     */
    void gibRatsherr(de.freimarken.kern.Ratsherrorte orte, Runnable neuStellen) {
        if (orte == null || neuStellen == null) {
            throw new IllegalArgumentException("Der Ratsherr braucht Orte und Neustellen");
        }
        this.orte = orte;
        this.neuStellen = neuStellen;
    }

    /**
     * Das Festbuch fuer die Seite [Stadtfest] [09.12.2026, E18] - einmal beim Start; ohne es
     * fehlt der Knopf.
     *
     * @param jetzt   die Uhr des Plugins
     * @param uhrzeit ein Zeitpunkt als Text (Zone der Wirtschaft)
     */
    void gibFest(Supplier<de.freimarken.kern.Festbuch> buch,
                 Supplier<java.time.Instant> jetzt,
                 java.util.function.Function<java.time.Instant, String> uhrzeit) {
        if (buch == null || jetzt == null || uhrzeit == null) {
            throw new IllegalArgumentException("Das Stadtfest braucht Festbuch, Uhr und"
                    + " Uhrzeit");
        }
        this.festbuch = buch;
        this.jetzt = jetzt;
        this.uhrzeit = uhrzeit;
    }

    /**
     * Die Buendnisse [A39, Pruefer] - einmal beim Start; ohne sie fehlt der Knopf. Die
     * Auskunft ist dieselbe wie bei {@code /buendnis} (BuendnisBefehle.infoZeilen).
     */
    void gibBuendnis(Supplier<de.freimarken.kern.Buendnisbuch> buch) {
        if (buch == null) {
            throw new IllegalArgumentException("Die Buendnisse brauchen ihr Buch");
        }
        this.buendnisbuch = buch;
    }

    /**
     * Die Frage an die Drossel der Fest-Ansagen [10.12.2026, E27] - einmal beim Start, nach
     * richteFestTaktEin; ohne sie hoert der Bucher keinen Hinweis.
     *
     * @param gedrosselt hielt die Drossel die Ansage des Fests mit dieser Nummer zurueck
     *                   (Festdrossel.gedrosselt) [E29]
     */
    void gibFestDrossel(java.util.function.LongPredicate gedrosselt) {
        if (gedrosselt == null) {
            throw new IllegalArgumentException("Die Drossel-Frage fehlt");
        }
        this.festGedrosselt = gedrosselt;
    }

    // --- Die Stadtfigur: Kennung aus der Kasse, Ort am Landepunkt -------------------------

    /** Die Kennung der Figur einer Stadt - aus der STADTKASSE, nie aus der Parzellennummer. */
    static String kennung(Parzelle stadt) {
        return KENNUNG + stadt.kasse();
    }

    /**
     * Der Ratsherr einer Stadt [E13]: am Landepunkt des Warps (Feldmitte, Fusshoehe) PLUS
     * {@code ratsherr.versatz}, Name/Beruf/Typ/Blick aus {@code ratsherr:}. Die EINE
     * Rechnung fuer die gestellte Figur UND fuer {@code /freistadt} ohne Argument; die
     * Figur haelt das Menue ueber ihre Kennung, die Stadt ueber ihren Ort.
     */
    static Optional<Figurenliste.Figur> figur(Parzelle stadt, Stadtfeldplan plan,
                                              String welt, Ratsherrliste.Werte w,
                                              de.freimarken.kern.Ratsherrablage.Ratsherrort ort) {
        // JE STADT [09.12.2026, E15]: abgeschaltet -> keine Figur; eigener Ort vor Vorgabe.
        if (ort.aus()) {
            return Optional.empty();
        }
        boolean eigen = ort.eigenerOrt();
        int x = eigen ? ort.x() : plan.feldMitte(stadt.x()) + w.versatzX();
        int y = eigen ? ort.y() : Feldboden.BODEN + 1;
        int z = eigen ? ort.z() : plan.feldMitte(stadt.z()) + w.versatzZ();
        return Optional.of(new Figurenliste.Figur(kennung(stadt), welt, x, y, z, w.blick(),
                w.beruf(), w.typ(), w.name(), MENUE, List.of()));
    }

    /**
     * Die Figur, an der {@code /freistadt} das Menue oeffnet [E15] - auch ohne Ratsherrn:
     * dieselbe Rechnung, nur der Schalter zaehlt nicht (es wird nichts gestellt).
     */
    static Figurenliste.Figur menuefigur(Parzelle stadt, Stadtfeldplan plan, String welt,
                                         Ratsherrliste.Werte w,
                                         de.freimarken.kern.Ratsherrorte orte) {
        return figur(stadt, plan, welt, w, orte.von(stadt.id()).mitAus(false)).orElseThrow();
    }

    /**
     * Die Ratsherren aller Staedte [E13] - je Stadt mit Kasse genau einer, Kennung aus der
     * Kasse. Leer, wenn {@code ratsherr.an} aus ist.
     */
    static List<Figurenliste.Figur> alle(List<Parzelle> staedte, Stadtfeldplan plan,
                                         String welt, Ratsherrliste.Werte w,
                                         de.freimarken.kern.Ratsherrorte orte) {
        if (!w.an()) {
            return List.of();
        }
        List<Figurenliste.Figur> figuren = new ArrayList<>();
        for (Parzelle s : staedte) {
            if (s.istFreistadt() && s.kasse() != null) {
                figur(s, plan, welt, w, orte.von(s.id())).ifPresent(figuren::add);
            }
        }
        return List.copyOf(figuren);
    }

    /** Die Figur zu einer Kennung - oder {@code null} (fremde Kennung, keine Stadt). */
    static Figurenliste.Figur figurZu(String id, List<Parzelle> staedte, Stadtfeldplan plan,
                                      String welt, Ratsherrliste.Werte w,
                                      de.freimarken.kern.Ratsherrorte orte) {
        if (id == null || !id.startsWith(KENNUNG)) {
            return null;
        }
        for (Parzelle s : staedte) {
            if (s.kasse() != null && kennung(s).equals(id)) {
                // Auch abgeschaltet [E15]: Die Kennung muss fuer die Seitenwechsel des ueber
                // /freistadt geoeffneten Menues aufloesbar bleiben; gestellt wird nur alle().
                return menuefigur(s, plan, welt, w, orte);
            }
        }
        return null;
    }

    // --- Die Seiten ----------------------------------------------------------------------

    @Override
    public Menuetafel seite(Player wer, Figurenliste.Figur figur, String seite) {
        FreistadtBefehle b = befehle.get();
        if (b == null || b.buch() == null || b.weltschluessel().isEmpty()) {
            return fertig(wer, sprache.bau(StadtmenueSatz.KEINE_STADT, 1L, Einsatz.keine()));
        }
        Optional<Parzelle> stadt = b.buch().stadtAn(b.weltschluessel(), figur.x(), figur.z());
        if (stadt.isEmpty()) {
            return fertig(wer, sprache.bau(StadtmenueSatz.KEINE_STADT, 1L, Einsatz.keine()));
        }
        Parzelle s = stadt.get();
        int x = figur.x();
        int z = figur.z();
        if (seite.startsWith(TU_AUSBAU)) {
            return fertig(wer, b.baueAus(wer, x, z, zahl(
                    seite.substring(TU_AUSBAU.length()))));
        }
        if (seite.startsWith(TU_WAPPEN) && wappenbuch != null) {
            return wappenJa(wer, figur, b, s, seite.substring(TU_WAPPEN.length()));
        }
        if (seite.startsWith(TU_HIER) && orte != null) {
            return hierJa(wer, s, seite.substring(TU_HIER.length()));
        }
        if (seite.startsWith(TU_AUS) && orte != null) {
            return ausJa(wer, s, seite.substring(TU_AUS.length()));
        }
        if (festbuch != null && festbuch.get() != null) {
            if (seite.startsWith(TU_FEST)) {
                return festTat(wer, figur, b, s, seite.substring(TU_FEST.length()));
            }
            if (seite.startsWith(TU_FEST_ABSAGE)) {
                return festAbsageTat(wer, s, seite.substring(TU_FEST_ABSAGE.length()));
            }
            if (seite.startsWith(FEST_PAKET)) {
                return festPaket(wer, figur, b, s, seite.substring(FEST_PAKET.length()));
            }
            if (seite.startsWith(FEST_JA)) {
                return festJa(wer, figur, b, s, seite.substring(FEST_JA.length()));
            }
            if (seite.equals(FEST)) {
                return fest(wer, figur, b, s);
            }
            if (seite.equals(FEST_ABSAGE)) {
                return festAbsage(wer, figur, b, s);
            }
        }
        if (seite.startsWith(TU_GEBUEHR)) {
            return fertig(wer, b.setzeGebuehr(wer, x, z, zahl(
                    seite.substring(TU_GEBUEHR.length()))));
        }
        return switch (seite) {
            case AUSBAU -> ausbau(wer, figur, b, s);
            case GEBUEHR -> gebuehr(wer, figur, b, s);
            case KASSE -> kasse(wer, figur, b, s);
            case KASSENBUCH -> fertig(wer, b.kasse(wer, x, z));
            case UMBENENNEN -> umbenennen(wer, figur, b, s);
            case ABHEBEN -> abheben(wer, figur, b, s);
            case WAPPEN -> wappenbuch == null ? start(wer, figur, b, s)
                    : wappen(wer, figur, b, s);
            case RATSHERR -> orte == null ? start(wer, figur, b, s)
                    : ratsherr(wer, figur, b, s);
            case HIER -> orte == null ? start(wer, figur, b, s) : hier(wer, figur, b, s);
            case AUS -> orte == null ? start(wer, figur, b, s) : aus(wer, figur, s);
            case BUENDNIS -> buendnisDa() ? buendnisSeite(wer, figur, s)
                    : start(wer, figur, b, s);
            case BUENDNIS_AUSKUNFT -> buendnisDa() ? buendnis(wer, b, s)
                    : start(wer, figur, b, s);
            case BUENDNIS_NAME -> buendnisDa() ? buendnisName(wer, figur, b, s)
                    : start(wer, figur, b, s);
            default -> start(wer, figur, b, s);
        };
    }

    /** Start: Name, Stufe, Kasse; Knoepfe fuer den Besitzer, grau fuer Fremde. */
    Menuetafel start(Player wer, Figurenliste.Figur figur, FreistadtBefehle b, Parzelle s) {
        boolean besitzer = s.gehoert(wer.getUniqueId());
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        e.add(info(4, b, s));
        e.add(tat(20, besitzer && fenster != null, StadtmenueSatz.UMBENENNEN_NAME,
                StadtmenueSatz.UMBENENNEN_ERKLAERUNG, "name_tag", UMBENENNEN));
        e.add(tat(22, besitzer, StadtmenueSatz.AUSBAU_NAME, StadtmenueSatz.AUSBAU_ERKLAERUNG,
                "bricks", AUSBAU));
        e.add(tat(24, besitzer, StadtmenueSatz.GEBUEHR_NAME,
                StadtmenueSatz.GEBUEHR_ERKLAERUNG, "gold_nugget", GEBUEHR));
        // Die Kasse LESEN darf jeder, der in der Stadt steht (wie /freistadt kasse).
        e.add(e(31, StadtmenueSatz.KASSE_NAME, StadtmenueSatz.KASSE_ERKLAERUNG, "chest",
                new Menuetafel.Ziel.Seite(KASSE), Einsatz.keine()));
        if (wappenbuch != null) {
            e.add(wappenknopf(33, wer, b, s));
        }
        if (orte != null) {
            e.add(tat(26, besitzer, StadtmenueSatz.RATSHERR_NAME,
                    StadtmenueSatz.RATSHERR_ERKLAERUNG, "villager_spawn_egg", RATSHERR));
        }
        if (festbuch != null && festbuch.get() != null) {
            e.add(tat(35, besitzer, StadtmenueSatz.FEST_NAME, StadtmenueSatz.FEST_ERKLAERUNG,
                    "firework_rocket", FEST));
        }
        // [A39, Pruefer] Das Buendnis der Stadt LESEN darf jeder, der hier steht (wie
        // /buendnis); die Taten bleiben beim Befehl mit Rueckfrage.
        if (buendnisDa()) {
            e.add(e(29, BuendnisSatz.KNOPF_NAME, BuendnisSatz.KNOPF_ERKLAERUNG,
                    "white_banner", new Menuetafel.Ziel.Seite(BUENDNIS), Einsatz.keine()));
        }
        e.add(schliessen(40));
        return tafel(figur, 5, e);
    }

    private boolean buendnisDa() {
        return buendnisbuch != null && buendnisbuch.get() != null;
    }

    /**
     * Die Buendnis-Seite [C40]: die Auskunft fuer jeden, der hier steht; fuer den Besitzer
     * "Gruenden" (ohne Buendnis) bzw. "Umbenennen" (seine Stadt fuehrt) per Eingabefenster.
     * Die Tat selbst bleibt beim Befehl mit Rueckfrage - das Fenster fuehrt nur bis zu ihr.
     */
    Menuetafel buendnisSeite(Player wer, Figurenliste.Figur figur, Parzelle s) {
        de.freimarken.kern.Buendnisbuch buch = buendnisbuch.get();
        if (!buch.werte().an()) {
            return fertig(wer, sprache.bau(BuendnisSatz.AUS, 1L, Einsatz.keine()));
        }
        java.util.Optional<de.freimarken.kern.Buendnisbuch.Buendnis> eigenes;
        try {
            eigenes = buch.vonStadt(s.kasse());
        } catch (RuntimeException fehler) {
            return fertig(wer, sprache.bau(BuendnisSatz.GESTOERT, 1L, Einsatz.keine()));
        }
        boolean darf = s.gehoert(wer.getUniqueId()) && fenster != null;
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        e.add(e(11, BuendnisSatz.SEITE_AUSKUNFT_NAME, BuendnisSatz.SEITE_AUSKUNFT_ERKLAERUNG,
                "white_banner", new Menuetafel.Ziel.Seite(BUENDNIS_AUSKUNFT), Einsatz.keine()));
        if (eigenes.isEmpty()) {
            e.add(nameKnopf(15, darf, BuendnisSatz.SEITE_GRUENDEN_NAME,
                    BuendnisSatz.SEITE_GRUENDEN_ERKLAERUNG, buch.werte().gruendung()));
        } else if (s.kasse().equals(eigenes.get().fuehrung())) {
            e.add(nameKnopf(15, darf, BuendnisSatz.SEITE_UMBENENNEN_NAME,
                    BuendnisSatz.SEITE_UMBENENNEN_ERKLAERUNG, buch.werte().umbenennen()));
        }
        e.add(zurueck(22));
        return tafel(figur, 3, e);
    }

    private Menuetafel.Eintrag nameKnopf(int fach, boolean darf, Satz name, Satz erklaerung,
                                         long kosten) {
        if (!darf) {
            return tat(fach, false, name, erklaerung, "name_tag", BUENDNIS_NAME);
        }
        return e(fach, name, erklaerung, "name_tag", new Menuetafel.Ziel.Seite(BUENDNIS_NAME),
                Einsatz.von("kosten", sprache.betrag(kosten)));
    }

    /**
     * Der Name per Eingabefenster [C40] - wie beim Stadtnamen. Danach die Rueckfrage mit der
     * Gebuehr (dieselbe wie bei {@code /buendnis gruenden NAME}); erst
     * {@code ... bestaetigen} gruendet bzw. benennt. Ob gruenden oder umbenennen, entscheidet
     * das Buendnis der Stadt BEIM ABSCHICKEN, nicht beim Oeffnen.
     */
    Menuetafel buendnisName(Player wer, Figurenliste.Figur figur, FreistadtBefehle b,
                            Parzelle s) {
        if (fenster == null || !s.gehoert(wer.getUniqueId())) {
            return start(wer, figur, b, s);
        }
        de.freimarken.kern.Buendnisbuch buch = buendnisbuch.get();
        de.freimarken.kern.Buendniswerte w = buch.werte();
        Texteingabe eingabe = new Texteingabe(BuendnisSatz.EINGABE_TITEL,
                BuendnisSatz.EINGABE_FELD, Einsatz.von("min", w.nameMin()).mit("max",
                w.nameMax()), NAME_LAENGE, BuendnisBefehle::nameTippbar, "");
        frage(wer, figur, eingabe, text -> senden(wer, BuendnisBefehle.rueckfrageName(
                sprache, buch, s, text.trim())));
        return null;
    }

    /** Die Buendnis-Auskunft: Menue zu, dieselben Zeilen wie /buendnis in den Chat. */
    Menuetafel buendnis(Player wer, FreistadtBefehle b, Parzelle s) {
        de.freimarken.kern.Buendnisbuch buch = buendnisbuch.get();
        if (!buch.werte().an()) {
            return fertig(wer, sprache.bau(BuendnisSatz.AUS, 1L, Einsatz.keine()));
        }
        try {
            return fertig(wer, BuendnisBefehle.infoZeilen(sprache, buch, s,
                    b.buch().staedte(b.weltschluessel())));
        } catch (RuntimeException fehler) {
            return fertig(wer, sprache.bau(BuendnisSatz.GESTOERT, 1L, Einsatz.keine()));
        }
    }

    /** Ausbau: Stufe, naechste, Preis; Ja traegt die Zielstufe. */
    Menuetafel ausbau(Player wer, Figurenliste.Figur figur, FreistadtBefehle b, Parzelle s) {
        Freistadtbuch.Ausbauentscheid ent = b.ausbau(wer, figur.x(), figur.z(), 0);
        if (ent.bescheid() != Freistadtbuch.Ausbaubescheid.STAND) {
            return fertig(wer, b.baueAus(wer, figur.x(), figur.z(), 0));
        }
        de.freimarken.kern.Ausbauwerte werte = b.ausbauwerte();
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        e.add(info(4, b, s));
        if (werte.stufe(ent.stufe() + 1).isEmpty()) {
            e.add(e(13, StadtmenueSatz.AUSBAU_HOECHST_NAME,
                    StadtmenueSatz.AUSBAU_HOECHST_ERKLAERUNG, "nether_star",
                    new Menuetafel.Ziel.Nichts(), Einsatz.von("stufe", ent.stufe())));
        } else {
            int ziel = ent.stufe() + 1;
            e.add(e(13, StadtmenueSatz.AUSBAU_JA_NAME, StadtmenueSatz.AUSBAU_JA_ERKLAERUNG,
                    "lime_concrete", new Menuetafel.Ziel.Seite(TU_AUSBAU + ziel),
                    Einsatz.von("stufe", ziel).mit("preis", sprache.betrag(ent.preis()))
                            .mit("kante", werte.kante(ziel))
                            .mit("stand", sprache.betrag(ent.stand()))));
        }
        e.add(zurueck(22));
        return tafel(figur, 3, e);
    }

    /** Gebuehr: je Prozent im Bereich ein Knopf; der wirksame Satz leuchtet. */
    Menuetafel gebuehr(Player wer, Figurenliste.Figur figur, FreistadtBefehle b, Parzelle s) {
        Freistadtbuch.Gebuehrentscheid ent = b.gebuehr(wer, figur.x(), figur.z(), null);
        if (ent.bescheid() != Freistadtbuch.Gebuehrbescheid.STAND) {
            return fertig(wer, b.setzeGebuehr(wer, figur.x(), figur.z(), null));
        }
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        e.add(info(4, b, s));
        int fach = 9;
        for (int p = ent.untergrenze(); p <= ent.hoechst() && fach < 45; p++) {
            boolean wirksam = p == ent.wirksam();
            e.add(e(fach++, StadtmenueSatz.GEBUEHR_KNOPF_NAME,
                    wirksam ? StadtmenueSatz.GEBUEHR_KNOPF_WIRKSAM
                            : StadtmenueSatz.GEBUEHR_KNOPF_ERKLAERUNG,
                    wirksam ? "lime_dye" : "gray_dye",
                    wirksam ? new Menuetafel.Ziel.Nichts()
                            : new Menuetafel.Ziel.Seite(TU_GEBUEHR + p),
                    Einsatz.von("prozent", p)));
        }
        e.add(zurueck(49));
        return tafel(figur, 6, e);
    }

    /** Kasse: Stand, Verlauf in den Chat, Abheben (nur der Besitzer, ueber das Fenster). */
    Menuetafel kasse(Player wer, Figurenliste.Figur figur, FreistadtBefehle b, Parzelle s) {
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        e.add(info(4, b, s));
        e.add(e(20, StadtmenueSatz.KASSENBUCH_NAME, StadtmenueSatz.KASSENBUCH_ERKLAERUNG,
                "writable_book", new Menuetafel.Ziel.Seite(KASSENBUCH), Einsatz.keine()));
        e.add(tat(24, s.gehoert(wer.getUniqueId()) && fenster != null,
                StadtmenueSatz.ABHEBEN_NAME, StadtmenueSatz.ABHEBEN_ERKLAERUNG, "gold_ingot",
                ABHEBEN));
        e.add(zurueck(31));
        return tafel(figur, 4, e);
    }

    // --- Das Stadtwappen [09.12.2026, E14, Plan B8] -------------------------------------

    /**
     * Ob die Stadt verfallen ist [E15, Pruefer-14 Befund 3] - dieselbe Frage wie beim
     * Stadtschmuck im Kosmetikhaus: Schmuck endet mit dem Verfall, also kein neuer.
     */
    static boolean verfallen(Parzelle s) {
        return s.zustand() == de.freimarken.kern.Zustand.VERFALLEN;
    }

    /** Ob die Stufe der Stadt fuer Stadtschmuck (wie das Stadtbanner) reicht. */
    static boolean stufeReicht(FreistadtBefehle b, Parzelle s) {
        return b.buch().ausbau().map(a -> a.schmuckErlaubt(s,
                de.freimarken.kern.Kosmetikart.STADTBANNER)).orElse(true);
    }

    /**
     * Warum der Wappenknopf grau ist - leer, wenn er geht. Reihenfolge: Besitz, Verfall
     * (derselbe Satz wie der Stadtschmuck im Kosmetikhaus [E15]), Stufe, Entwurf.
     */
    static Optional<Satz> wappenGrau(boolean besitzer, boolean verfallen, boolean stufe,
                                     boolean entwurf) {
        if (!besitzer) {
            return Optional.of(StadtmenueSatz.NUR_BESITZER);
        }
        if (verfallen) {
            return Optional.of(KosmetikSatz.STADT_VERFALLEN);
        }
        if (!stufe) {
            return Optional.of(StadtmenueSatz.WAPPEN_STUFE);
        }
        if (!entwurf) {
            return Optional.of(StadtmenueSatz.WAPPEN_KEIN_ENTWURF);
        }
        return Optional.empty();
    }

    /**
     * Die Tat hinter der Ja-Seite, ohne Bukkit: Besitz und Stufe ZUERST (ein grauer Knopf
     * ist kein Riegel), dann das Wappenbuch. Leer heisst "verweigert, nichts gebucht".
     *
     * @param gezeigt der Preis auf der Ja-Seite; negativ: nur fragen
     */
    static Optional<de.freimarken.kern.Wappenbuch.Entscheid> wappenTat(
            de.freimarken.kern.Wappenbuch buch, java.util.UUID wer, boolean besitzer,
            boolean verfallen, boolean stufe, java.util.UUID kasse, long gezeigt) {
        if (!besitzer || verfallen || !stufe || kasse == null) {
            return Optional.empty();
        }
        return Optional.of(buch.trageEinFuerStadt(wer, kasse, gezeigt));
    }

    private Menuetafel.Eintrag wappenknopf(int fach, Player wer, FreistadtBefehle b,
                                           Parzelle s) {
        Optional<Satz> grau = wappenGrau(s.gehoert(wer.getUniqueId()), verfallen(s),
                stufeReicht(b, s), wappenbuch.entwurf(wer.getUniqueId()).isPresent());
        if (grau.isPresent()) {
            return e(fach, StadtmenueSatz.WAPPEN_NAME, grau.get(), "gray_stained_glass_pane",
                    new Menuetafel.Ziel.Nichts(), Einsatz.keine());
        }
        return e(fach, StadtmenueSatz.WAPPEN_NAME, StadtmenueSatz.WAPPEN_ERKLAERUNG,
                "white_banner", new Menuetafel.Ziel.Seite(WAPPEN), Einsatz.keine());
    }

    /**
     * [E31] Wartet dieser Spieler nach einer ungewissen Zahlung? Dann [E32] die Wartezeile des
     * Ratsherrn und kein Angebot, keine Tat - vor der Ja-Seite UND vor der Tat (alte Ja-Seite).
     * {@code true}: der Satz ist gesendet, das Menue zu.
     */
    private boolean wappenWartet(Player wer) {
        long sekunden = wappensperre.rest(wer.getUniqueId());
        if (sekunden <= 0L) {
            return false;
        }
        fertig(wer, sprache.bau(StadtmenueSatz.WAPPEN_WARTE, 1L, Einsatz.von("sekunden",
                sekunden)));
        return true;
    }

    /** Die Ja-Seite: Vorschau des Entwurfs, Preis (gemerkt im Seitennamen). */
    private Menuetafel wappen(Player wer, Figurenliste.Figur figur, FreistadtBefehle b,
                              Parzelle s) {
        if (wappenWartet(wer)) {
            return null;
        }
        Optional<Satz> grau = wappenGrau(s.gehoert(wer.getUniqueId()), verfallen(s),
                stufeReicht(b, s), wappenbuch.entwurf(wer.getUniqueId()).isPresent());
        if (grau.isPresent()) {
            return fertig(wer, sprache.bau(grau.get(), 1L, Einsatz.keine()));
        }
        Optional<de.freimarken.kern.Wappenbuch.Entscheid> a = wappenTat(wappenbuch,
                wer.getUniqueId(), true, verfallen(s), true, s.kasse(), -1L);
        if (a.isEmpty()) {
            return start(wer, figur, b, s);
        }
        if (a.get().bescheid() != de.freimarken.kern.Wappenbuch.Bescheid.ANGEBOT) {
            return wappenAbsage(wer, s, a.get());
        }
        return wappenSeite(figur, s, a.get());
    }

    private Menuetafel wappenSeite(Figurenliste.Figur figur, Parzelle s,
                                   de.freimarken.kern.Wappenbuch.Entscheid a) {
        de.freimarken.kern.Wappen w = a.wappen().orElseThrow();
        long preis = a.preis();
        Einsatz werte = Einsatz.von("preis", goldmark.apply(preis));
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        e.add(e(4, StadtmenueSatz.WAPPEN_JA_NAME, StadtmenueSatz.WAPPEN_JA_ERKLAERUNG,
                w.grund() + "_banner", new Menuetafel.Ziel.Nichts(),
                werte.mit("stadt", s.name())));
        e.add(e(Schmiedmenue.FACH_JA, MenueSatz.ORT_JA_NAME, WappenSatz.JA_ERKLAERUNG,
                "lime_concrete", new Menuetafel.Ziel.Seite(TU_WAPPEN + preis), werte));
        e.add(e(Schmiedmenue.FACH_NEIN, MenueSatz.ORT_NEIN_NAME, MenueSatz.ORT_NEIN_ERKLAERUNG,
                "red_concrete", new Menuetafel.Ziel.Seite(Figurmenue.START), Einsatz.keine()));
        return tafel(figur, 3, e);
    }

    /** Ja: Riegel erneut, dann buchen; Abweichung im Preis zeigt eine neue Ja-Seite. */
    private Menuetafel wappenJa(Player wer, Figurenliste.Figur figur, FreistadtBefehle b,
                                Parzelle s, String zahl) {
        if (!zahl.matches("[0-9]{1,18}")) {
            return start(wer, figur, b, s);
        }
        if (wappenWartet(wer)) {
            return null;
        }
        Optional<de.freimarken.kern.Wappenbuch.Entscheid> a = wappenTat(wappenbuch,
                wer.getUniqueId(), s.gehoert(wer.getUniqueId()), verfallen(s),
                stufeReicht(b, s), s.kasse(), Long.parseLong(zahl));
        if (a.isEmpty()) {
            Satz grau = wappenGrau(s.gehoert(wer.getUniqueId()), verfallen(s),
                    stufeReicht(b, s), true)
                    .orElse(StadtmenueSatz.NUR_BESITZER);
            return fertig(wer, sprache.bau(grau, 1L, Einsatz.keine()));
        }
        de.freimarken.kern.Wappenbuch.Entscheid ent = a.get();
        switch (ent.bescheid()) {
            case EINGETRAGEN -> {
                nachWappen.accept(s.kasse());
                return fertig(wer, sprache.bau(StadtmenueSatz.WAPPEN_EINGETRAGEN, 1L,
                        Einsatz.von("stadt", s.name()).mit("preis", goldmark.apply(ent.preis()))));
            }
            case NEUES_ANGEBOT -> {
                senden(wer, sprache.bau(WappenSatz.NEUES_ANGEBOT, 1L,
                        Einsatz.von("preis", goldmark.apply(ent.preis()))));
                Optional<de.freimarken.kern.Wappenbuch.Entscheid> neu = wappenTat(wappenbuch,
                        wer.getUniqueId(), true, verfallen(s), true, s.kasse(), -1L);
                return neu.isPresent() && neu.get().bescheid()
                        == de.freimarken.kern.Wappenbuch.Bescheid.ANGEBOT
                        ? wappenSeite(figur, s, neu.get()) : start(wer, figur, b, s);
            }
            default -> {
                return wappenAbsage(wer, s, ent);
            }
        }
    }

    /**
     * Eine Absage des Wappenbuchs in den Chat (Saetze der Wappenrolle). Bei UNGEWISS den
     * Eintrag der Kasse frisch lesen, die Wartesperre setzen [E31] - sie schreibt die EINE
     * Protokollzeile - und "vielleicht gebucht".
     */
    private Menuetafel wappenAbsage(Player wer, Parzelle s,
                                    de.freimarken.kern.Wappenbuch.Entscheid a) {
        if (a.bescheid() == de.freimarken.kern.Wappenbuch.Bescheid.ZAHLUNG_UNGEWISS) {
            String steht;
            try {
                steht = wappenbuch.eingetragen(s.kasse()).isPresent() ? "liegt bei der Stadt"
                        : "liegt NICHT bei der Stadt";
            } catch (RuntimeException fehler) {
                steht = "nicht lesbar (" + fehler.getClass().getSimpleName() + ")";
            }
            nachWappen.accept(s.kasse());
            wappensperre.ungewiss(wer.getUniqueId(), "Stadtwappen " + s.name() + " (Kasse "
                    + s.kasse() + ", " + a.preis() + " Goldmark, WAPPEN) - das"
                    + " Bild " + steht + ",", a.stoerung().orElseGet(
                            () -> new IllegalStateException("ohne Stoerung")));
        } else {
            a.stoerung().ifPresent(fehler -> klage.accept("Stadtwappen " + s.name() + ": "
                    + a.bescheid() + " - " + fehler.getClass().getSimpleName() + ": "
                    + fehler.getMessage()));
        }
        Satz satz = Wappenmenue.satz(a.bescheid());
        return fertig(wer, sprache.bau(satz, 1L, satz.platzhalter().contains("preis")
                ? Einsatz.von("preis", goldmark.apply(a.preis())) : Einsatz.keine()));
    }

    // --- Der Ratsherr je Stadt [09.12.2026, E15, Gutachten 6 Befund 0] ------------------

    /**
     * Warum der Ratsherr NICHT hierher darf - leer, wenn er darf. Reihenfolge: Besitz,
     * abgeschaltet [E16: erst zeigen], Welt und Stadtfeld (dieselbe Frage stadtAn wie das
     * Menue, also findet es danach dieselbe Stadt), Landepunkt, Fuss- und Kopfblock.
     */
    static Optional<Satz> hierherAbsage(FreistadtBefehle b, Parzelle s, java.util.UUID wer,
                                        boolean aus, String welt, int x, int z, boolean frei) {
        if (!s.gehoert(wer)) {
            return Optional.of(StadtmenueSatz.NUR_BESITZER);
        }
        if (aus) {
            return Optional.of(StadtmenueSatz.RATSHERR_ERST_ZEIGEN);
        }
        Optional<Parzelle> dort;
        try {
            dort = welt.equals(b.weltschluessel()) ? b.buch().stadtAn(welt, x, z)
                    : Optional.empty();
        } catch (RuntimeException fehler) {
            return Optional.of(StadtmenueSatz.RATSHERR_GESTOERT);
        }
        if (dort.isEmpty() || dort.get().id() != s.id()) {
            return Optional.of(StadtmenueSatz.RATSHERR_FREMD);
        }
        if (x == b.buch().plan().feldMitte(s.x()) && z == b.buch().plan().feldMitte(s.z())) {
            return Optional.of(StadtmenueSatz.RATSHERR_LANDEPUNKT);
        }
        if (!frei) {
            return Optional.of(StadtmenueSatz.RATSHERR_BELEGT);
        }
        return Optional.empty();
    }

    /**
     * Die Tat "Ratsherr hierher", ohne Bukkit: erst alle Riegel, dann Ablage und Speicher.
     * Leer heisst versetzt; sonst der Grund, und nichts ist geschrieben.
     */
    static Optional<Satz> versetze(de.freimarken.kern.Ratsherrorte orte, FreistadtBefehle b,
                                   Parzelle s, java.util.UUID wer, String welt, int x, int y,
                                   int z, boolean frei) {
        // Abgeschaltet? Die Tat fragt den Speicher ERNEUT [E16] - das Menue kann alt sein.
        Optional<Satz> absage = hierherAbsage(b, s, wer, orte.von(s.id()).aus(), welt, x, z,
                frei);
        if (absage.isPresent()) {
            return absage;
        }
        try {
            orte.versetze(s.id(), x, y, z);
        } catch (RuntimeException fehler) {
            return Optional.of(StadtmenueSatz.RATSHERR_GESTOERT);
        }
        return Optional.empty();
    }

    /** Die Tat "abschalten/zeigen", ohne Bukkit: nur der Besitzer. Leer heisst geschaltet. */
    static Optional<Satz> schalte(de.freimarken.kern.Ratsherrorte orte, Parzelle s,
                                  java.util.UUID wer, boolean aus) {
        if (!s.gehoert(wer)) {
            return Optional.of(StadtmenueSatz.NUR_BESITZER);
        }
        try {
            orte.schalte(s.id(), aus);
        } catch (RuntimeException fehler) {
            return Optional.of(StadtmenueSatz.RATSHERR_GESTOERT);
        }
        return Optional.empty();
    }

    /** Ein Ort als Text - Koordinaten ohne Tausenderpunkt, mit Vorzeichen. */
    static Einsatz wo(int x, int y, int z) {
        return Einsatz.von("x", String.valueOf(x)).mit("y", String.valueOf(y))
                .mit("z", String.valueOf(z));
    }

    /** Fuss- und Kopfblock frei - die EINE Frage fuer "hierher" und fuers Stellen. */
    static boolean frei(org.bukkit.World welt, int x, int y, int z) {
        return welt.getBlockAt(x, y, z).isPassable() && welt.getBlockAt(x, y + 1, z).isPassable();
    }

    private Menuetafel ratsherr(Player wer, Figurenliste.Figur figur, FreistadtBefehle b,
                                Parzelle s) {
        if (!s.gehoert(wer.getUniqueId())) {
            return start(wer, figur, b, s);
        }
        org.bukkit.Location ort = wer.getLocation();
        Optional<Satz> grau = hierherAbsage(b, s, wer.getUniqueId(), orte.von(s.id()).aus(),
                wer.getWorld().getKey().asString(), ort.getBlockX(), ort.getBlockZ(),
                frei(wer.getWorld(), ort.getBlockX(), ort.getBlockY(), ort.getBlockZ()));
        Einsatz wo = wo(ort.getBlockX(), ort.getBlockY(), ort.getBlockZ());
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        e.add(grau.isPresent()
                ? e(11, StadtmenueSatz.RATSHERR_HIER_NAME, grau.get(), "gray_stained_glass_pane",
                        new Menuetafel.Ziel.Nichts(), Einsatz.keine())
                : e(11, StadtmenueSatz.RATSHERR_HIER_NAME, StadtmenueSatz.RATSHERR_HIER_ERKLAERUNG,
                        "compass", new Menuetafel.Ziel.Seite(HIER), wo));
        boolean aus = orte.von(s.id()).aus();
        e.add(aus ? e(15, StadtmenueSatz.RATSHERR_ZEIGEN_NAME,
                        StadtmenueSatz.RATSHERR_ZEIGEN_ERKLAERUNG, "villager_spawn_egg",
                        new Menuetafel.Ziel.Seite(AUS), Einsatz.keine())
                : e(15, StadtmenueSatz.RATSHERR_AUS_NAME, StadtmenueSatz.RATSHERR_AUS_ERKLAERUNG,
                        "barrier", new Menuetafel.Ziel.Seite(AUS), Einsatz.keine()));
        e.add(zurueck(22));
        return tafel(figur, 3, e);
    }

    /** Ja-Seite "hierher": der Ort steht im Seitennamen; die Tat prueft ihn erneut. */
    private Menuetafel hier(Player wer, Figurenliste.Figur figur, FreistadtBefehle b,
                            Parzelle s) {
        org.bukkit.Location ort = wer.getLocation();
        int x = ort.getBlockX();
        int y = ort.getBlockY();
        int z = ort.getBlockZ();
        Optional<Satz> grau = hierherAbsage(b, s, wer.getUniqueId(), orte.von(s.id()).aus(),
                wer.getWorld().getKey().asString(), x, z, frei(wer.getWorld(), x, y, z));
        if (grau.isPresent()) {
            return fertig(wer, sprache.bau(grau.get(), 1L, Einsatz.keine()));
        }
        Einsatz wo = wo(x, y, z);
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        e.add(e(4, StadtmenueSatz.RATSHERR_HIER_NAME, StadtmenueSatz.RATSHERR_HIER_ERKLAERUNG,
                "villager_spawn_egg", new Menuetafel.Ziel.Nichts(), wo));
        e.add(e(Schmiedmenue.FACH_JA, StadtmenueSatz.JA_NAME,
                StadtmenueSatz.RATSHERR_HIER_ERKLAERUNG, "lime_concrete",
                new Menuetafel.Ziel.Seite(TU_HIER + x + ":" + y + ":" + z), wo));
        e.add(e(Schmiedmenue.FACH_NEIN, MenueSatz.ORT_NEIN_NAME, MenueSatz.ORT_NEIN_ERKLAERUNG,
                "red_concrete", new Menuetafel.Ziel.Seite(Figurmenue.START), Einsatz.keine()));
        return tafel(figur, 3, e);
    }

    /** Ja: Ort aus dem Seitennamen, alle Riegel erneut, dann nur neu stellen. */
    private Menuetafel hierJa(Player wer, Parzelle s, String ort) {
        String[] teile = ort.split(":", -1);
        if (teile.length != 3 || !java.util.Arrays.stream(teile)
                .allMatch(t -> t.matches("-?[0-9]{1,8}"))) {
            return fertig(wer, sprache.bau(StadtmenueSatz.RATSHERR_FREMD, 1L, Einsatz.keine()));
        }
        int x = Integer.parseInt(teile[0]);
        int y = Integer.parseInt(teile[1]);
        int z = Integer.parseInt(teile[2]);
        FreistadtBefehle b = befehle.get();
        Optional<Satz> absage = versetze(orte, b, s, wer.getUniqueId(),
                wer.getWorld().getKey().asString(), x, y, z, frei(wer.getWorld(), x, y, z));
        if (absage.isPresent()) {
            return fertig(wer, sprache.bau(absage.get(), 1L, Einsatz.keine()));
        }
        neuStellen.run();
        return fertig(wer, sprache.bau(StadtmenueSatz.RATSHERR_VERSETZT, 1L,
                wo(x, y, z)));
    }

    /** Ja-Seite abschalten/zeigen: der Zielzustand steht im Seitennamen. */
    private Menuetafel aus(Player wer, Figurenliste.Figur figur, Parzelle s) {
        if (!s.gehoert(wer.getUniqueId())) {
            return fertig(wer, sprache.bau(StadtmenueSatz.NUR_BESITZER, 1L, Einsatz.keine()));
        }
        boolean ziel = !orte.von(s.id()).aus();
        Satz name = ziel ? StadtmenueSatz.RATSHERR_AUS_NAME : StadtmenueSatz.RATSHERR_ZEIGEN_NAME;
        Satz erklaerung = ziel ? StadtmenueSatz.RATSHERR_AUS_ERKLAERUNG
                : StadtmenueSatz.RATSHERR_ZEIGEN_ERKLAERUNG;
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        e.add(e(4, name, erklaerung, "villager_spawn_egg", new Menuetafel.Ziel.Nichts(),
                Einsatz.keine()));
        e.add(e(Schmiedmenue.FACH_JA, StadtmenueSatz.JA_NAME, erklaerung, "lime_concrete",
                new Menuetafel.Ziel.Seite(TU_AUS + (ziel ? "1" : "0")), Einsatz.keine()));
        e.add(e(Schmiedmenue.FACH_NEIN, MenueSatz.ORT_NEIN_NAME, MenueSatz.ORT_NEIN_ERKLAERUNG,
                "red_concrete", new Menuetafel.Ziel.Seite(Figurmenue.START), Einsatz.keine()));
        return tafel(figur, 3, e);
    }

    /** Ja: schalten, dann nur neu stellen. */
    private Menuetafel ausJa(Player wer, Parzelle s, String ziel) {
        if (!ziel.equals("1") && !ziel.equals("0")) {
            return fertig(wer, sprache.bau(StadtmenueSatz.NUR_BESITZER, 1L, Einsatz.keine()));
        }
        boolean aus = ziel.equals("1");
        Optional<Satz> absage = schalte(orte, s, wer.getUniqueId(), aus);
        if (absage.isPresent()) {
            return fertig(wer, sprache.bau(absage.get(), 1L, Einsatz.keine()));
        }
        neuStellen.run();
        return fertig(wer, sprache.bau(aus ? StadtmenueSatz.RATSHERR_ABGESCHALTET
                : StadtmenueSatz.RATSHERR_GEZEIGT, 1L, Einsatz.keine()));
    }

    // --- Das Stadtfest [09.12.2026, E18, J3]: buchen und absagen beim Ratsherrn ----------

    /**
     * Warum der Spieler hier KEIN Fest buchen darf - leer, wenn er darf. Reihenfolge: Besitz,
     * dann der Festplatz (sein Standort) in SEINER Stadt - dieselbe Frage stadtAn wie das
     * Menue. Die Seite und die Tat fragen beide; das Festbuch fragt den Besitz noch einmal.
     */
    static Optional<Satz> festAbsage(FreistadtBefehle b, Parzelle s, java.util.UUID wer,
                                     String welt, int x, int z) {
        Optional<Satz> fremd = festBesitz(s, wer);
        if (fremd.isPresent()) {
            return fremd;
        }
        Optional<Parzelle> dort;
        try {
            dort = welt.equals(b.weltschluessel()) ? b.buch().stadtAn(welt, x, z)
                    : Optional.empty();
        } catch (RuntimeException fehler) {
            return Optional.of(StadtmenueSatz.FEST_GESTOERT);
        }
        if (dort.isEmpty() || dort.get().id() != s.id()) {
            return Optional.of(StadtmenueSatz.FEST_FREMD);
        }
        return Optional.empty();
    }

    /**
     * Der Besitz-Riegel des Stadtfests [10.12.2026, E27]: DIE EINE Regel fuer die Seiten
     * [Stadtfest], Beginn und Absage (ueber {@link #festFremd}) und die Festplatz-Frage - leer,
     * wenn {@code wer} die Stadt besitzt.
     */
    static Optional<Satz> festBesitz(Parzelle s, java.util.UUID wer) {
        return s.gehoert(wer) ? Optional.empty() : Optional.of(StadtmenueSatz.NUR_BESITZER);
    }

    /** Die Seiten-Form des Besitz-Riegels [E27]: fremd heisst Satz in den Chat, Menue zu. */
    private boolean festFremd(Player wer, Parzelle s) {
        Optional<Satz> fremd = festBesitz(s, wer.getUniqueId());
        fremd.ifPresent(satz -> fertig(wer, sprache.bau(satz, 1L, Einsatz.keine())));
        return fremd.isPresent();
    }

    /**
     * Ein Festzeitpunkt als Uhrzeit {@code dd.MM. HH:mm} in {@code zone} [E22] - DIE EINE
     * Stelle fuer das Stadtmenue (ueber das Plugin) und die Rueckfrage zum Stadtende.
     */
    static String festZeit(java.time.Instant zeitpunkt, java.time.ZoneId zone) {
        return java.time.format.DateTimeFormatter.ofPattern("dd.MM. HH:mm")
                .format(zeitpunkt.atZone(zone));
    }

    /** Der Satz zu einem Bescheid des Festbuchs - jeder Bescheid hat genau einen. */
    static Satz festSatz(de.freimarken.kern.Festbuch.Bescheid bescheid) {
        return switch (bescheid) {
            case ANGEBOT, NEUES_ANGEBOT -> StadtmenueSatz.FEST_NEUES_ANGEBOT;
            case GEBUCHT -> StadtmenueSatz.FEST_GEBUCHT;
            case ABGESAGT -> StadtmenueSatz.FEST_ABGESAGT;
            case AUS -> StadtmenueSatz.FEST_AUS;
            case KEINE_STADT -> StadtmenueSatz.KEINE_STADT;
            case FREMDE_STADT -> StadtmenueSatz.NUR_BESITZER;
            case UNBEKANNTES_PAKET -> StadtmenueSatz.FEST_PAKET_UNBEKANNT;
            case STEUERSCHULD -> StadtmenueSatz.FEST_STEUERSCHULD;
            case ABSTAND -> StadtmenueSatz.FEST_ABSTAND;
            case ZU_WENIG -> StadtmenueSatz.FEST_ZU_WENIG;
            case KEIN_FEST -> StadtmenueSatz.FEST_KEIN_FEST;
            case ZU_SPAET -> StadtmenueSatz.FEST_ZU_SPAET;
            case UNGEWISS -> StadtmenueSatz.FEST_UNGEWISS;
            case GESTOERT -> StadtmenueSatz.FEST_GESTOERT;
            case SCHON_GEPLANT -> StadtmenueSatz.FEST_SCHON_GEPLANT;
            case ZU_WEIT -> StadtmenueSatz.FEST_ZU_WEIT;
            case ZU_FRUEH -> StadtmenueSatz.FEST_ZU_FRUEH;
        };
    }

    /**
     * Der Satz zum Bescheid einer ABSAGE [E26]: wie {@link #festSatz}, nur UNGEWISS heisst hier
     * "vielleicht abgesagt" - der allgemeine Satz sagt "vielleicht gebucht".
     */
    static Satz festAbsageSatz(de.freimarken.kern.Festbuch.Bescheid bescheid) {
        return bescheid == de.freimarken.kern.Festbuch.Bescheid.UNGEWISS
                ? StadtmenueSatz.FEST_ABSAGE_UNGEWISS : festSatz(bescheid);
    }

    /**
     * Die Werte zu einem Satz aus {@link #festSatz} - nur die, die der Satz kennt. {@code paket}
     * ist das gewaehlte Paket (null bei der Absage) - eine Ablehnung traegt kein Fest [E23].
     */
    private Einsatz festWerte(Satz satz, Parzelle s, de.freimarken.kern.Festbuch.Antwort a,
                              String paket) {
        Einsatz werte = Einsatz.keine();
        if (satz.platzhalter().contains("preis")) {
            werte = werte.mit("preis", sprache.betrag(a.preis()));
        }
        if (satz.platzhalter().contains("erstattung")) {
            werte = werte.mit("erstattung", sprache.betrag(a.erstattung()));
        }
        if (satz.platzhalter().contains("stadt")) {
            werte = werte.mit("stadt", s.name());
        }
        if (satz.platzhalter().contains("paket")) {
            werte = werte.mit("paket", a.fest().map(de.freimarken.kern.Festablage.Fest::paket)
                    .orElse(paket == null ? "?" : paket));
        }
        if (satz.platzhalter().contains("beginn")) {
            werte = werte.mit("beginn", a.fest().or(a::naechstes)
                    .map(f -> uhrzeit.apply(f.beginn())).orElse("?"));
        }
        if (satz == StadtmenueSatz.FEST_ZU_FRUEH) {
            // [E23] Der Mindestvorlauf DES Pakets, nicht der Vorlauf.
            de.freimarken.kern.Festwerte.Paket p = paket == null ? null
                    : festbuch.get().werte().pakete().get(paket);
            werte = werte.mit("stunden", p == null ? 0 : p.mindestVorlaufStunden());
        } else if (satz.platzhalter().contains("stunden")) {
            werte = werte.mit("stunden", festbuch.get().werte().vorlaufStunden());
        }
        return werte;
    }

    /** Der Standort des Spielers als Festplatz-Frage. */
    private Optional<Satz> festplatz(Player wer, FreistadtBefehle b, Parzelle s) {
        org.bukkit.Location ort = wer.getLocation();
        return festAbsage(b, s, wer.getUniqueId(), wer.getWorld().getKey().asString(),
                ort.getBlockX(), ort.getBlockZ());
    }

    /** Seite [Stadtfest]: das offene Fest mit [Absagen] - oder die Pakete. */
    private Menuetafel fest(Player wer, Figurenliste.Figur figur, FreistadtBefehle b,
                            Parzelle s) {
        if (festFremd(wer, s)) {
            return null;
        }
        de.freimarken.kern.Festbuch buch = festbuch.get();
        Optional<de.freimarken.kern.Festablage.Fest> offen;
        try {
            offen = buch.naechstes(s);
        } catch (RuntimeException fehler) {
            return fertig(wer, sprache.bau(StadtmenueSatz.FEST_GESTOERT, 1L, Einsatz.keine()));
        }
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        if (offen.isPresent()) {
            de.freimarken.kern.Festablage.Fest f = offen.get();
            e.add(e(4, StadtmenueSatz.FEST_OFFEN_NAME, StadtmenueSatz.FEST_OFFEN_ERKLAERUNG,
                    "firework_rocket", new Menuetafel.Ziel.Nichts(),
                    Einsatz.von("paket", f.paket()).mit("beginn", uhrzeit.apply(f.beginn()))
                            .mit("ende", uhrzeit.apply(f.ende()))));
            e.add(absageknopf(13, buch.werte(), f, jetzt.get()));
            e.add(zurueck(22));
            return tafel(figur, 3, e);
        }
        Optional<Satz> grau = festplatz(wer, b, s);
        if (grau.isPresent()) {
            return fertig(wer, sprache.bau(grau.get(), 1L, Einsatz.keine()));
        }
        List<Integer> faecher = paketFaecher(buch.werte().pakete().size());
        int i = 0;
        for (java.util.Map.Entry<String, de.freimarken.kern.Festwerte.Paket> p
                : buch.werte().pakete().entrySet()) {
            if (i >= faecher.size()) {
                break;
            }
            e.add(e(faecher.get(i), StadtmenueSatz.FEST_PAKET_NAME,
                    StadtmenueSatz.FEST_PAKET_ERKLAERUNG,
                    "cake", new Menuetafel.Ziel.Seite(FEST_PAKET + p.getKey()),
                    Einsatz.von("paket", p.getKey())
                            .mit("preis", sprache.betrag(p.getValue().preis()))
                            .mit("minuten", p.getValue().minuten())));
            i++;
        }
        int zeilen = paketZeilen(faecher.size());
        e.add(zurueck((zeilen - 1) * 9 + 4));
        return tafel(figur, zeilen, e);
    }

    /** So viele Pakete passen auf die Stadtfest-Seite (vier Zeilen zu vier) [E19, Pruefer 18]. */
    static final int PAKETE_HOECHSTENS = 16;

    /**
     * Die Faecher der Paketknoepfe [E19, Pruefer 18]: je Zeile vier (Spalten 1, 3, 5, 7), ab
     * Zeile 1 - bis vier Pakete wie bisher 10, 12, 14, 16; danach weitere Zeilen statt eines
     * stumm fehlenden Knopfes. Hoechstens {@link #PAKETE_HOECHSTENS}.
     */
    static List<Integer> paketFaecher(int anzahl) {
        List<Integer> faecher = new ArrayList<>();
        for (int i = 0; i < Math.min(anzahl, PAKETE_HOECHSTENS); i++) {
            faecher.add((1 + i / 4) * 9 + 1 + 2 * (i % 4));
        }
        return List.copyOf(faecher);
    }

    /** Zeilen der Stadtfest-Seite: Kopfzeile, die Paketzeilen, die Zeile mit [Zurueck]. */
    static int paketZeilen(int anzahl) {
        return 2 + Math.max(1, (Math.min(anzahl, PAKETE_HOECHSTENS) + 3) / 4);
    }

    /** [Absagen]: ein Knopf bis zur Frist, danach grau mit dem Grund. */
    static Menuetafel.Eintrag absageknopf(int fach, de.freimarken.kern.Festwerte w,
                                          de.freimarken.kern.Festablage.Fest f,
                                          java.time.Instant jetzt) {
        java.time.Instant frist = f.beginn().minus(
                java.time.Duration.ofMinutes(w.absageBisMinuten()));
        if (!de.freimarken.kern.Festablage.GEPLANT.equals(f.zustand()) || jetzt.isAfter(frist)) {
            return e(fach, StadtmenueSatz.FEST_ABSAGEN_NAME, StadtmenueSatz.FEST_ZU_SPAET,
                    "gray_stained_glass_pane", new Menuetafel.Ziel.Nichts(), Einsatz.keine());
        }
        return e(fach, StadtmenueSatz.FEST_ABSAGEN_NAME, StadtmenueSatz.FEST_ABSAGEN_ERKLAERUNG,
                "barrier", new Menuetafel.Ziel.Seite(FEST_ABSAGE), Einsatz.keine());
    }

    /**
     * Die Knoepfe fuer den Beginn: mindestens der Mindestvorlauf des Pakets, hoechstens der
     * Vorlauf (0 = keine Grenze) [E23]. Liegt der Mindestvorlauf zwischen zwei Knoepfen, steht
     * er selbst vorn - so hat jedes buchbare Paket einen Knopf. Nur Anzeige: der Riegel ist im
     * Festbuch. [E27] Die Stunden kommen aus {@code stadtfest.beginn-stunden}; hoechstens
     * {@link #BEGINN_HOECHSTENS} Knoepfe (der groesste faellt zuerst).
     */
    static List<Integer> beginnKnoepfe(List<Integer> stunden, int mindestStunden,
                                       int vorlaufStunden) {
        List<Integer> knoepfe = new ArrayList<>();
        if (mindestStunden > 0 && !stunden.contains(mindestStunden)
                && (vorlaufStunden == 0 || mindestStunden <= vorlaufStunden)) {
            knoepfe.add(mindestStunden);
        }
        stunden.stream().filter(h -> h >= mindestStunden)
                .filter(h -> vorlaufStunden == 0 || h <= vorlaufStunden).forEach(knoepfe::add);
        return List.copyOf(knoepfe.subList(0, Math.min(knoepfe.size(), BEGINN_HOECHSTENS)));
    }

    /** Paket gewaehlt: Beginn sofort oder in N Stunden. */
    private Menuetafel festPaket(Player wer, Figurenliste.Figur figur, FreistadtBefehle b,
                                 Parzelle s, String paket) {
        if (festFremd(wer, s)) {
            return null;
        }
        de.freimarken.kern.Festwerte w = festbuch.get().werte();
        if (!w.pakete().containsKey(paket)) {
            return fertig(wer, sprache.bau(StadtmenueSatz.FEST_PAKET_UNBEKANNT, 1L,
                    Einsatz.keine()));
        }
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        List<Integer> knoepfe = beginnKnoepfe(w.beginnStunden(),
                w.pakete().get(paket).mindestVorlaufStunden(), w.vorlaufStunden());
        // Ab acht Knoepfen beginnt die Zeile ganz links, sonst bricht der neunte um [E23].
        int fach = knoepfe.size() > 7 ? 9 : 10;
        for (int h : knoepfe) {
            Menuetafel.Ziel ziel = new Menuetafel.Ziel.Seite(FEST_JA + paket + ":" + h);
            e.add(h == 0
                    ? e(fach, StadtmenueSatz.FEST_SOFORT_NAME,
                            StadtmenueSatz.FEST_BEGINN_ERKLAERUNG, "clock", ziel,
                            Einsatz.von("paket", paket))
                    : e(fach, StadtmenueSatz.FEST_SPAETER_NAME,
                            StadtmenueSatz.FEST_BEGINN_ERKLAERUNG, "clock", ziel,
                            Einsatz.von("paket", paket).mit("stunden", h)));
            fach++;
        }
        e.add(e(22, MenueSatz.FG_ZURUECK_NAME, MenueSatz.FG_ZURUECK_ERKLAERUNG, "arrow",
                new Menuetafel.Ziel.Seite(FEST), Einsatz.keine()));
        return tafel(figur, 3, e);
    }

    /** Ja-Seite: Preis aus dem Festbuch (dieselben Riegel), gemerkt im Seitennamen. */
    private Menuetafel festJa(Player wer, Figurenliste.Figur figur, FreistadtBefehle b,
                              Parzelle s, String wahl) {
        String[] teile = wahl.split(":", -1);
        if (teile.length != 2 || !teile[1].matches("[0-9]{1,3}")) {
            return fest(wer, figur, b, s);
        }
        Optional<Satz> grau = festplatz(wer, b, s);
        if (grau.isPresent()) {
            return fertig(wer, sprache.bau(grau.get(), 1L, Einsatz.keine()));
        }
        java.time.Instant nun = jetzt.get();
        int stunden = Integer.parseInt(teile[1]);
        // DER BEGINN STEHT ABSOLUT IM SEITENNAMEN [09.12.2026, E20, Gutachten 11]: gebucht
        // wird, was die Ja-Seite zeigt - nicht "in N Std." ab dem Klick. Sofort bleibt 0.
        long beginnMs = stunden == 0 ? 0L
                : nun.plus(java.time.Duration.ofHours(stunden)).toEpochMilli();
        java.time.Instant beginn = festBeginn(beginnMs, nun);
        de.freimarken.kern.Festbuch.Antwort a = festbuch.get().biete(s, wer.getUniqueId(),
                teile[0], beginn, nun);
        if (a.bescheid() != de.freimarken.kern.Festbuch.Bescheid.ANGEBOT) {
            Satz satz = festSatz(a.bescheid());
            return fertig(wer, sprache.bau(satz, 1L, festWerte(satz, s, a, teile[0])));
        }
        return festJaSeite(figur, s, teile[0], beginnMs, beginn, a.preis());
    }

    /**
     * Der Beginn aus dem Seitennamen [E20, Gutachten 11]: 0 heisst sofort, also die Klickzeit
     * {@code nun} - nie epoch 0 ans Festbuch; sonst der bestaetigte Zeitpunkt.
     */
    static java.time.Instant festBeginn(long beginnMs, java.time.Instant nun) {
        return beginnMs == 0L ? nun : java.time.Instant.ofEpochMilli(beginnMs);
    }

    private Menuetafel festJaSeite(Figurenliste.Figur figur, Parzelle s, String paket,
                                   long beginnMs, java.time.Instant beginn, long preis) {
        de.freimarken.kern.Festwerte.Paket p = festbuch.get().werte().pakete().get(paket);
        Einsatz werte = Einsatz.von("preis", sprache.betrag(preis))
                .mit("minuten", p == null ? 0 : p.minuten())
                .mit("beginn", uhrzeit.apply(beginn));
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        e.add(e(4, StadtmenueSatz.FEST_JA_NAME, StadtmenueSatz.FEST_JA_ERKLAERUNG, "cake",
                new Menuetafel.Ziel.Nichts(), werte.mit("paket", paket)));
        e.add(e(Schmiedmenue.FACH_JA, MenueSatz.ORT_JA_NAME, StadtmenueSatz.FEST_JA_ERKLAERUNG,
                "lime_concrete", new Menuetafel.Ziel.Seite(TU_FEST + paket + ":" + beginnMs
                        + ":" + preis), werte));
        e.add(e(Schmiedmenue.FACH_NEIN, MenueSatz.ORT_NEIN_NAME, MenueSatz.ORT_NEIN_ERKLAERUNG,
                "red_concrete", new Menuetafel.Ziel.Seite(Figurmenue.START), Einsatz.keine()));
        return tafel(figur, 3, e);
    }

    /** Ja: Festplatz erneut, dann buchen; ein anderer Preis zeigt eine neue Ja-Seite. */
    private Menuetafel festTat(Player wer, Figurenliste.Figur figur, FreistadtBefehle b,
                               Parzelle s, String wahl) {
        String[] teile = wahl.split(":", -1);
        if (teile.length != 3 || !teile[1].matches("[0-9]{1,15}")
                || !teile[2].matches("[0-9]{1,18}")) {
            return fest(wer, figur, b, s);
        }
        Optional<Satz> grau = festplatz(wer, b, s);
        if (grau.isPresent()) {
            return fertig(wer, sprache.bau(grau.get(), 1L, Einsatz.keine()));
        }
        org.bukkit.Location ort = wer.getLocation();
        java.time.Instant nun = jetzt.get();
        long beginnMs = Long.parseLong(teile[1]);
        java.time.Instant beginn = festBeginn(beginnMs, nun);
        // [E20, Gutachten 11] Schon vorbei: NICHTS buchen (das Festbuch zoege still auf
        // jetzt), zurueck auf die Seite [Stadtfest] mit dem Grund.
        if (beginn.isBefore(nun)) {
            senden(wer, sprache.bau(StadtmenueSatz.FEST_BEGINN_VORBEI, 1L,
                    Einsatz.von("beginn", uhrzeit.apply(beginn))));
            return fest(wer, figur, b, s);
        }
        de.freimarken.kern.Festbuch.Antwort a = festbuch.get().buche(s, wer.getUniqueId(),
                teile[0], wer.getWorld().getKey().asString(), ort.getBlockX(),
                ort.getBlockY(), ort.getBlockZ(), beginn, Long.parseLong(teile[2]), nun);
        if (a.bescheid() == de.freimarken.kern.Festbuch.Bescheid.NEUES_ANGEBOT) {
            senden(wer, sprache.bau(StadtmenueSatz.FEST_NEUES_ANGEBOT, 1L,
                    Einsatz.von("preis", sprache.betrag(a.preis()))));
            return festJaSeite(figur, s, teile[0], beginnMs, beginn, a.preis());
        }
        if (a.bescheid() == de.freimarken.kern.Festbuch.Bescheid.UNGEWISS) {
            klage.accept("Stadtfest " + s.name() + " (Kasse " + s.kasse() + "): Buchung von "
                    + wer.getUniqueId() + " ungewiss (" + a.preis() + ", STADTKASSE_FEST)"
                    + " - das Fest ist " + (a.fest().isPresent() ? "da" : "NICHT da")
                    + "; keine Ansage an alle.");
        }
        Satz satz = festSatz(a.bescheid());
        List<Component> zeilen = new ArrayList<>(sprache.bau(satz, 1L,
                festWerte(satz, s, a, teile[0])));
        // [E27] Gedrosselt: der Bucher erfaehrt es - EINE Zeile nach dem Buchungssatz.
        // [E29, Pruefer 27] Die EINE Frage: hielt die Drossel GENAU dieses Fest zurueck (der
        // Haken der Buchung lief schon, im Festbuch vor der Antwort)? Keine Frage nach
        // kuendigtAn oder "nicht angesagt" daneben: ein Wurf vor der Drossel hiesse sonst
        // faelschlich gedrosselt, und ein zweiter Riegel verdeckte den ersten.
        if (a.bescheid() == de.freimarken.kern.Festbuch.Bescheid.GEBUCHT && a.fest().isPresent()
                && festGedrosselt.test(a.fest().get().id())) {
            zeilen.addAll(sprache.bau(StadtmenueSatz.FEST_ANSAGE_GEDROSSELT, 1L,
                    Einsatz.keine()));
        }
        return fertig(wer, zeilen);
    }

    /** Ja-Seite der Absage: Erstattung nennen; die Nummer steht im Seitennamen. */
    private Menuetafel festAbsage(Player wer, Figurenliste.Figur figur, FreistadtBefehle b,
                                  Parzelle s) {
        if (festFremd(wer, s)) {
            return null;
        }
        Optional<de.freimarken.kern.Festablage.Fest> offen;
        try {
            offen = festbuch.get().naechstes(s);
        } catch (RuntimeException fehler) {
            return fertig(wer, sprache.bau(StadtmenueSatz.FEST_GESTOERT, 1L, Einsatz.keine()));
        }
        if (offen.isEmpty()) {
            return fertig(wer, sprache.bau(StadtmenueSatz.FEST_KEIN_FEST, 1L, Einsatz.keine()));
        }
        de.freimarken.kern.Festablage.Fest f = offen.get();
        de.freimarken.kern.Festwerte w = festbuch.get().werte();
        Einsatz werte = Einsatz.von("erstattung", sprache.betrag(w.erstattung(f.preis())))
                .mit("frist", uhrzeit.apply(f.beginn().minus(
                        java.time.Duration.ofMinutes(w.absageBisMinuten()))));
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        e.add(e(4, StadtmenueSatz.FEST_ABSAGEN_NAME, StadtmenueSatz.FEST_ABSAGEN_ERKLAERUNG,
                "barrier", new Menuetafel.Ziel.Nichts(), werte));
        e.add(e(Schmiedmenue.FACH_JA, StadtmenueSatz.JA_NAME,
                StadtmenueSatz.FEST_ABSAGEN_ERKLAERUNG, "lime_concrete",
                new Menuetafel.Ziel.Seite(TU_FEST_ABSAGE + f.id()), werte));
        e.add(e(Schmiedmenue.FACH_NEIN, MenueSatz.ORT_NEIN_NAME, MenueSatz.ORT_NEIN_ERKLAERUNG,
                "red_concrete", new Menuetafel.Ziel.Seite(Figurmenue.START), Einsatz.keine()));
        return tafel(figur, 3, e);
    }

    /** Ja der Absage: das Festbuch prueft Besitz, Zustand und Frist. */
    private Menuetafel festAbsageTat(Player wer, Parzelle s, String nummer) {
        if (!nummer.matches("[0-9]{1,18}")) {
            return fertig(wer, sprache.bau(StadtmenueSatz.FEST_KEIN_FEST, 1L, Einsatz.keine()));
        }
        de.freimarken.kern.Festbuch.Antwort a = festbuch.get().sageAb(s, wer.getUniqueId(),
                Long.parseLong(nummer), jetzt.get());
        if (a.bescheid() == de.freimarken.kern.Festbuch.Bescheid.UNGEWISS) {
            klage.accept("Stadtfest " + s.name() + " (Kasse " + s.kasse() + "): Absage von "
                    + wer.getUniqueId() + " ungewiss (" + a.erstattung() + ","
                    + " STADTKASSE_FEST_ZURUECK) - Zustand " + a.fest()
                    .map(de.freimarken.kern.Festablage.Fest::zustand).orElse("nicht lesbar")
                    + ".");
        }
        Satz satz = festAbsageSatz(a.bescheid());
        return fertig(wer, sprache.bau(satz, 1L, festWerte(satz, s, a, null)));
    }

    // --- Die Eingaben --------------------------------------------------------------------

    /** Umbenennen: Fenster, dann die Rueckfrage mit Preis ueber den Umbenennungsablauf. */
    private Menuetafel umbenennen(Player wer, Figurenliste.Figur figur, FreistadtBefehle b,
                                  Parzelle s) {
        if (fenster == null) {
            return start(wer, figur, b, s);
        }
        Texteingabe eingabe = new Texteingabe(StadtmenueSatz.UMBENENNEN_TITEL,
                StadtmenueSatz.UMBENENNEN_FELD, Einsatz.von("stadt", s.name()), NAME_LAENGE,
                text -> !text.isBlank(), s.name());
        frage(wer, figur, eingabe, text -> b.benenne(wer, figur.x(), figur.z(), text, false));
        return null;
    }

    /** Abheben: Fenster fuer den Betrag; die Naht fragt Recht, Besitz und Steuersperre. */
    private Menuetafel abheben(Player wer, Figurenliste.Figur figur, FreistadtBefehle b,
                               Parzelle s) {
        if (fenster == null) {
            return kasse(wer, figur, b, s);
        }
        Texteingabe eingabe = new Texteingabe(StadtmenueSatz.ABHEBEN_TITEL,
                StadtmenueSatz.ABHEBEN_FELD, Einsatz.von("stadt", s.name()), BETRAG_LAENGE,
                Stadtmenue::betragBrauchbar, "");
        frage(wer, figur, eingabe, text -> senden(wer, b.hebeAb(wer, figur.x(), figur.z(),
                Long.parseLong(text.trim()))));
        return null;
    }

    /** Eine Zahl aus einem Seitennamen - -1, wenn es keine ist (das Buch sagt dann ab). */
    static int zahl(String text) {
        return text != null && text.matches("[0-9]{1,6}") ? Integer.parseInt(text) : -1;
    }

    /** Ein Betrag: nur Ziffern, groesser als null. */
    static boolean betragBrauchbar(String text) {
        String t = text == null ? "" : text.trim();
        if (!t.matches("[0-9]{1," + BETRAG_LAENGE + "}")) {
            return false;
        }
        return Long.parseLong(t) > 0L;
    }

    /** Das Fenster ist kein Inventar - erst zu, im naechsten Tick fragen (Muster Hausseiten). */
    private void frage(Player wer, Figurenliste.Figur figur, Texteingabe eingabe,
                       java.util.function.Consumer<String> weiter) {
        wer.closeInventory();
        spaeter.in(1L, () -> {
            if (wer.isOnline()) {
                fenster.frage(wer, eingabe, List.of(), weiter,
                        p -> oeffner.oeffne(p, figur, Figurmenue.START));
            }
        });
    }

    // --- Bausteine -----------------------------------------------------------------------

    private Menuetafel.Eintrag info(int fach, FreistadtBefehle b, Parzelle s) {
        int stufe = b.buch().ausbau().map(a -> a.stufe(s)).orElse(1);
        long stand;
        try {
            stand = b.buch().kassenstand(s);
        } catch (RuntimeException fehler) {
            stand = 0L;
        }
        String besitzer = Spielername.von(s.eigentuemer());
        return e(fach, StadtmenueSatz.INFO_NAME, StadtmenueSatz.INFO_ERKLAERUNG, "bell",
                new Menuetafel.Ziel.Nichts(), Einsatz.von("stadt", s.name())
                        .mit("stufe", stufe).mit("stand", sprache.betrag(stand))
                        .mit("besitzer", besitzer == null ? "?" : besitzer));
    }

    /** Eine Tat: fuer den Besitzer ein Knopf, fuer Fremde grau "nur der Besitzer". */
    static Menuetafel.Eintrag tat(int fach, boolean darf, Satz name, Satz erklaerung,
                                  String ding, String seite) {
        if (!darf) {
            return e(fach, name, StadtmenueSatz.NUR_BESITZER, "gray_stained_glass_pane",
                    new Menuetafel.Ziel.Nichts(), Einsatz.keine());
        }
        return e(fach, name, erklaerung, ding, new Menuetafel.Ziel.Seite(seite),
                Einsatz.keine());
    }

    private static Menuetafel.Eintrag e(int fach, Satz name, Satz erklaerung, String ding,
                                        Menuetafel.Ziel ziel, Einsatz werte) {
        return new Menuetafel.Eintrag(fach, name, erklaerung, ding, ziel, werte);
    }

    private static Menuetafel.Eintrag schliessen(int fach) {
        return e(fach, MenueSatz.ORT_SCHLIESSEN_NAME, MenueSatz.ORT_SCHLIESSEN_ERKLAERUNG,
                "barrier", new Menuetafel.Ziel.Schliessen(), Einsatz.keine());
    }

    private static Menuetafel.Eintrag zurueck(int fach) {
        return e(fach, MenueSatz.FG_ZURUECK_NAME, MenueSatz.FG_ZURUECK_ERKLAERUNG, "arrow",
                new Menuetafel.Ziel.Seite(Figurmenue.START), Einsatz.keine());
    }

    private static Menuetafel tafel(Figurenliste.Figur figur, int zeilen,
                                    List<Menuetafel.Eintrag> e) {
        return new Menuetafel(MenueSatz.FG_TITEL, zeilen, e, Einsatz.von("name", figur.name()));
    }

    /** Die Tat ist getan (oder abgesagt): Menue zu, Zeilen in den Chat. */
    private static Menuetafel fertig(Player wer, List<Component> zeilen) {
        wer.closeInventory();
        senden(wer, zeilen);
        return null;
    }

    /** Die EINE Sendestelle dieser Klasse. */
    private static void senden(Player an, List<Component> zeilen) {
        zeilen.forEach(an::sendMessage);
    }
}
