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
     * @param klage      eine Zeile ins Protokoll (Stoerung, ungewisse Zahlung)
     */
    void gibWappen(de.freimarken.kern.Wappenbuch buch,
                   java.util.function.LongFunction<String> gold,
                   java.util.function.Consumer<java.util.UUID> nachWappen,
                   java.util.function.Consumer<String> klage) {
        if (buch == null || gold == null) {
            throw new IllegalArgumentException("Das Stadtwappen braucht Wappenbuch und"
                    + " Goldmark");
        }
        this.wappenbuch = buch;
        this.goldmark = gold;
        this.nachWappen = nachWappen == null ? kasse -> { } : nachWappen;
        this.klage = klage == null ? zeile -> { } : klage;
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
    static Figurenliste.Figur figur(Parzelle stadt, Stadtfeldplan plan, String welt,
                                    Ratsherrliste.Werte w) {
        return new Figurenliste.Figur(kennung(stadt), welt,
                plan.feldMitte(stadt.x()) + w.versatzX(), Feldboden.BODEN + 1,
                plan.feldMitte(stadt.z()) + w.versatzZ(), w.blick(), w.beruf(), w.typ(),
                w.name(), MENUE, List.of());
    }

    /**
     * Die Ratsherren aller Staedte [E13] - je Stadt mit Kasse genau einer, Kennung aus der
     * Kasse. Leer, wenn {@code ratsherr.an} aus ist.
     */
    static List<Figurenliste.Figur> alle(List<Parzelle> staedte, Stadtfeldplan plan,
                                         String welt, Ratsherrliste.Werte w) {
        if (!w.an()) {
            return List.of();
        }
        List<Figurenliste.Figur> figuren = new ArrayList<>();
        for (Parzelle s : staedte) {
            if (s.istFreistadt() && s.kasse() != null) {
                figuren.add(figur(s, plan, welt, w));
            }
        }
        return List.copyOf(figuren);
    }

    /** Die Figur zu einer Kennung - oder {@code null} (fremde Kennung, keine Stadt). */
    static Figurenliste.Figur figurZu(String id, List<Parzelle> staedte, Stadtfeldplan plan,
                                      String welt, Ratsherrliste.Werte w) {
        if (id == null || !id.startsWith(KENNUNG)) {
            return null;
        }
        for (Parzelle s : staedte) {
            if (s.kasse() != null && kennung(s).equals(id)) {
                return figur(s, plan, welt, w);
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
        e.add(schliessen(40));
        return tafel(figur, 5, e);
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

    /** Ob die Stufe der Stadt fuer Stadtschmuck (wie das Stadtbanner) reicht. */
    static boolean stufeReicht(FreistadtBefehle b, Parzelle s) {
        return b.buch().ausbau().map(a -> a.schmuckErlaubt(s,
                de.freimarken.kern.Kosmetikart.STADTBANNER)).orElse(true);
    }

    /**
     * Warum der Wappenknopf grau ist - leer, wenn er geht. Reihenfolge: Besitz, Stufe,
     * Entwurf.
     */
    static Optional<Satz> wappenGrau(boolean besitzer, boolean stufe, boolean entwurf) {
        if (!besitzer) {
            return Optional.of(StadtmenueSatz.NUR_BESITZER);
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
            boolean stufe, java.util.UUID kasse, long gezeigt) {
        if (!besitzer || !stufe || kasse == null) {
            return Optional.empty();
        }
        return Optional.of(buch.trageEinFuerStadt(wer, kasse, gezeigt));
    }

    private Menuetafel.Eintrag wappenknopf(int fach, Player wer, FreistadtBefehle b,
                                           Parzelle s) {
        Optional<Satz> grau = wappenGrau(s.gehoert(wer.getUniqueId()), stufeReicht(b, s),
                wappenbuch.entwurf(wer.getUniqueId()).isPresent());
        if (grau.isPresent()) {
            return e(fach, StadtmenueSatz.WAPPEN_NAME, grau.get(), "gray_stained_glass_pane",
                    new Menuetafel.Ziel.Nichts(), Einsatz.keine());
        }
        return e(fach, StadtmenueSatz.WAPPEN_NAME, StadtmenueSatz.WAPPEN_ERKLAERUNG,
                "white_banner", new Menuetafel.Ziel.Seite(WAPPEN), Einsatz.keine());
    }

    /** Die Ja-Seite: Vorschau des Entwurfs, Preis (gemerkt im Seitennamen). */
    private Menuetafel wappen(Player wer, Figurenliste.Figur figur, FreistadtBefehle b,
                              Parzelle s) {
        Optional<Satz> grau = wappenGrau(s.gehoert(wer.getUniqueId()), stufeReicht(b, s),
                wappenbuch.entwurf(wer.getUniqueId()).isPresent());
        if (grau.isPresent()) {
            return fertig(wer, sprache.bau(grau.get(), 1L, Einsatz.keine()));
        }
        Optional<de.freimarken.kern.Wappenbuch.Entscheid> a = wappenTat(wappenbuch,
                wer.getUniqueId(), true, true, s.kasse(), -1L);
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
        Optional<de.freimarken.kern.Wappenbuch.Entscheid> a = wappenTat(wappenbuch,
                wer.getUniqueId(), s.gehoert(wer.getUniqueId()), stufeReicht(b, s), s.kasse(),
                Long.parseLong(zahl));
        if (a.isEmpty()) {
            Satz grau = wappenGrau(s.gehoert(wer.getUniqueId()), stufeReicht(b, s), true)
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
                        wer.getUniqueId(), true, true, s.kasse(), -1L);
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
     * Eintrag der Kasse frisch lesen, ins Protokoll schreiben und "vielleicht gebucht".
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
            klage.accept("Stadtwappen " + s.name() + " (Kasse " + s.kasse() + "): Zahlung von "
                    + wer.getUniqueId() + " ungewiss (" + a.preis() + " Goldmark, WAPPEN) - das"
                    + " Bild " + steht + ".");
        } else {
            a.stoerung().ifPresent(fehler -> klage.accept("Stadtwappen " + s.name() + ": "
                    + a.bescheid() + " - " + fehler.getClass().getSimpleName() + ": "
                    + fehler.getMessage()));
        }
        Satz satz = Wappenmenue.satz(a.bescheid());
        return fertig(wer, sprache.bau(satz, 1L, satz.platzhalter().contains("preis")
                ? Einsatz.von("preis", goldmark.apply(a.preis())) : Einsatz.keine()));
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
