package de.freimarken.paper;

import de.freimarken.kern.Haus;
import de.freimarken.kern.Hausbuch;
import de.freimarken.kern.Hausvertrag;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;

/**
 * Das Hausmenue [09.12.2026, B5 Block 1/2]: die Seiten des Ortsmenues {@code haus} - beim
 * Hausverwalter und am Tuerschild ({@link Hausschildwache}).
 *
 * <p>Start: oben die eigenen Haeuser, darunter alle (frei/belegt), die Hausschuld mit
 * [Zahlen]. {@code hs:<haus>}: frei - Info + [Mieten]; fremd - "bewohnt von X"; eigen -
 * [Zahlen], [Gaeste], [Kuendigen]. Gebucht wird ueber die Nahten von {@link HausBefehle}
 * (merke, mieten, zahlen, kuendigen, gast) - Bestaetigungsseiten zeichnen nur ein GEMERKTES
 * Angebot, und der Ja-Knopf geht auf eine Seite, nicht auf einen Befehl: Die Seite prueft
 * die NAEHE (Hausverwalter oder Tuerschild des Hauses) und bucht erst dann. Wer zwischen
 * Angebot und Ja weggegangen ist, liest eine Absage, nichts ist gebucht. {@code /haus}
 * bleibt der Rueckfall ohne Naeheprobe.
 */
final class Hausseiten implements Ortsmenues.Ortsseite {

    static final String HAUS = "hs:";
    static final String JA_MIETEN = "ja-hs-mieten:";
    static final String TU_MIETEN = "hs-tu-mieten:";
    static final String JA_ZAHLEN = "ja-hs-zahlen";
    static final String TU_ZAHLEN = "hs-tu-zahlen";
    static final String JA_KUENDIGEN = "ja-hs-kuendigen:";
    static final String TU_KUENDIGEN = "hs-tu-kuendigen:";
    static final String GAESTE = "hs-gaeste:";
    static final String GAST_WEG = "hs-gastweg:";
    /** Die Hausschuld beim Kaemmerer [B6]: Ja-Seite, und die Tat mit dem Preis im Namen. */
    static final String KF_JA_ZAHLEN = "ja-kf-hausschuld";
    static final String KF_TU_ZAHLEN = "kf-tu-hausschuld:";
    /** Das Namensschild [B7]: oeffnet das Eingabefenster (nur der Mieter). */
    static final String SCHILD = "hs-schild:";
    /** Der Heimweg [B7]: dieselbe Methode wie /haus heim <haus>. */
    static final String HEIM = "hs-heim:";

    /** Ein Ort, an dem eine Geldtat gilt: Weltname der config.yml und Blockmitte. */
    record Ort(String welt, int x, int y, int z) {
    }

    /** Oeffnet eine Seite dieses Menues neu - nach Abbrechen im Eingabefenster [B7]. */
    interface Oeffner {
        boolean oeffne(Player wer, Figurenliste.Figur figur, String seite);
    }

    private final HausBefehle befehle;
    private final Sprache sprache;
    private final Function<String, World> weltVon;
    /** Das Eingabefenster des Namensschilds [B7] - null: kein Knopf (Kaemmerer, Proben). */
    private Dialogeingabe fenster;
    private Spaeter spaeter;
    private Oeffner oeffner;

    Hausseiten(HausBefehle befehle, Sprache sprache, Function<String, World> weltVon) {
        if (befehle == null || sprache == null || weltVon == null) {
            throw new IllegalArgumentException("Das Hausmenue braucht Befehle, Sprache und"
                    + " Welten");
        }
        this.befehle = befehle;
        this.sprache = sprache;
        this.weltVon = weltVon;
    }

    /**
     * Gibt das Eingabefenster des Namensschilds herein [B7] - einmal beim Start, nur der
     * Instanz am Hausverwalter und Tuerschild. Ohne Fenster kein Knopf [Namensschild].
     */
    void gibEingabe(Dialogeingabe fenster, Spaeter spaeter, Oeffner oeffner) {
        if (fenster == null || spaeter == null || oeffner == null) {
            throw new IllegalArgumentException("Das Namensschild braucht Fenster, Spaeter und"
                    + " Oeffner");
        }
        this.fenster = fenster;
        this.spaeter = spaeter;
        this.oeffner = oeffner;
    }

    @Override
    public Menuetafel seite(Player wer, Figurenliste.Figur figur, String seite) {
        Hausbuch buch = befehle.buch();
        UUID id = wer.getUniqueId();
        if (seite.startsWith(HEIM)) {
            Haus h = haus(seite.substring(HEIM.length()));
            return h == null ? start(wer, figur)
                    : fertig(wer, befehle.heim(wer, h.schluessel()));
        }
        if (seite.startsWith(SCHILD)) {
            Haus h = haus(seite.substring(SCHILD.length()));
            return h == null ? start(wer, figur) : schild(wer, figur, h);
        }
        if (seite.startsWith(HAUS)) {
            Haus h = haus(seite.substring(HAUS.length()));
            return h == null ? start(wer, figur) : haus(wer, figur, h);
        }
        if (seite.startsWith(JA_MIETEN) || seite.startsWith(TU_MIETEN)) {
            boolean tu = seite.startsWith(TU_MIETEN);
            Haus h = haus(seite.substring((tu ? TU_MIETEN : JA_MIETEN).length()));
            if (h == null) {
                return start(wer, figur);
            }
            if (!nahe(wer, orte(figur, List.of(h)))) {
                return fern(wer);
            }
            if (tu) {
                return fertig(wer, befehle.mieten(wer, h.schluessel(), true));
            }
            List<Component> angebot = befehle.merke(wer, h.schluessel());
            long preis = befehle.gemerkt(id, h.schluessel());
            if (preis < 0L) {
                return fertig(wer, angebot);
            }
            return ja(figur, hausknopf(4, h, buch, wer, new Menuetafel.Ziel.Nichts()), sprache.betrag(preis),
                    HausSatz.MENUE_JA_MIETEN, Einsatz.von("haus", h.name())
                            .mit("preis", sprache.betrag(preis)),
                    TU_MIETEN + h.schluessel(), HAUS + h.schluessel());
        }
        if (JA_ZAHLEN.equals(seite) || TU_ZAHLEN.equals(seite)) {
            return zahleSchuld(wer, figur, TU_ZAHLEN.equals(seite), -1L, TU_ZAHLEN,
                    () -> start(wer, figur));
        }
        if (seite.startsWith(JA_KUENDIGEN) || seite.startsWith(TU_KUENDIGEN)) {
            boolean tu = seite.startsWith(TU_KUENDIGEN);
            Haus h = haus(seite.substring((tu ? TU_KUENDIGEN : JA_KUENDIGEN).length()));
            if (h == null) {
                return start(wer, figur);
            }
            if (tu) {
                return fertig(wer, befehle.kuendigen(wer, h.schluessel(), true));
            }
            List<Component> frage = befehle.kuendigen(wer, h.schluessel(), false);
            if (!befehle.kuendigungGefragt(id, h.schluessel())) {
                return fertig(wer, frage);
            }
            return jaOhnePreis(figur, hausknopf(4, h, buch, wer, new Menuetafel.Ziel.Nichts()),
                    HausSatz.MENUE_JA_KUENDIGEN_NAME, HausSatz.MENUE_JA_KUENDIGEN,
                    Einsatz.von("haus", h.name()), TU_KUENDIGEN + h.schluessel(),
                    HAUS + h.schluessel());
        }
        if (seite.startsWith(GAESTE)) {
            Haus h = haus(seite.substring(GAESTE.length()));
            return h == null ? start(wer, figur) : gaeste(wer, figur, h);
        }
        if (seite.startsWith(GAST_WEG)) {
            String[] t = seite.substring(GAST_WEG.length()).split(":", 2);
            Haus h = t.length == 2 ? haus(t[0]) : null;
            if (h == null) {
                return start(wer, figur);
            }
            senden(wer, befehle.gast(wer, t[1], false));
            return gaeste(wer, figur, h);
        }
        return start(wer, figur);
    }

    // --- Die Seiten ----------------------------------------------------------------------

    /** Die Uebersicht: eigene Haeuser oben, dann alle, unten die Hausschuld. */
    Menuetafel start(Player wer, Figurenliste.Figur figur) {
        Hausbuch buch = befehle.buch();
        UUID id = wer.getUniqueId();
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        e.add(e(4, HausSatz.MENUE_INFO_NAME, HausSatz.MENUE_INFO_ERKLAERUNG, "book",
                new Menuetafel.Ziel.Nichts(), Einsatz.keine()));
        List<Hausvertrag> eigene = buch.vertraege(id);
        List<Haus> eigen = eigeneHaeuser(eigene);
        for (int i = 0; i < eigen.size() && i < 9; i++) {
            e.add(hausknopf(9 + i, eigen.get(i), buch, wer, null));
        }
        List<Haus> alle = buch.verzeichnis().alle();
        int fach = 18;
        for (Haus h : alle) {
            if (fach >= 45) {
                break;
            }
            if (!eigen.contains(h)) {
                e.add(hausknopf(fach++, h, buch, wer, null));
            }
        }
        long schuld = buch.schuld(id);
        if (schuld > 0L) {
            e.add(zahlknopf(48, schuld, new Menuetafel.Ziel.Seite(JA_ZAHLEN)));
        }
        e.add(schliessen(49));
        return tafel(figur, 6, e);
    }

    /** Ein Haus: frei, fremd oder eigen. */
    Menuetafel haus(Player wer, Figurenliste.Figur figur, Haus h) {
        Hausbuch buch = befehle.buch();
        Hausvertrag v = buch.vertrag(h.schluessel());
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        e.add(hausknopf(4, h, buch, wer, new Menuetafel.Ziel.Nichts()));
        if (v == null) {
            Long miete = buch.werte().stufen().get(h.stufe());
            if (miete != null && buch.werte().an()) {
                e.add(e(22, HausSatz.MENUE_MIETEN_NAME, HausSatz.MENUE_MIETEN_ERKLAERUNG,
                        "emerald", new Menuetafel.Ziel.Seite(JA_MIETEN + h.schluessel()),
                        Einsatz.von("miete", sprache.betrag(miete))
                                .mit("kaution", sprache.betrag(buch.werte().kaution(miete)))));
            }
        } else if (v.mieter().equals(wer.getUniqueId())) {
            long schuld = buch.schuld(wer.getUniqueId());
            if (schuld > 0L) {
                e.add(zahlknopf(20, schuld, new Menuetafel.Ziel.Seite(JA_ZAHLEN)));
            }
            e.add(e(22, HausSatz.MENUE_GAESTE_NAME, HausSatz.MENUE_GAESTE_ERKLAERUNG,
                    "player_head", new Menuetafel.Ziel.Seite(GAESTE + h.schluessel()),
                    Einsatz.keine()));
            if (!v.gekuendigt()) {
                e.add(e(24, HausSatz.MENUE_KUENDIGEN_NAME, HausSatz.MENUE_KUENDIGEN_ERKLAERUNG,
                        "red_dye", new Menuetafel.Ziel.Seite(JA_KUENDIGEN + h.schluessel()),
                        Einsatz.keine()));
            }
            e.add(e(32, HausSatz.MENUE_HEIM_NAME, HausSatz.MENUE_HEIM_ERKLAERUNG, "compass",
                    new Menuetafel.Ziel.Seite(HEIM + h.schluessel()), Einsatz.keine()));
            if (fenster != null) {
                e.add(e(30, HausSatz.MENUE_SCHILD_NAME, HausSatz.MENUE_SCHILD_ERKLAERUNG,
                        "oak_sign", new Menuetafel.Ziel.Seite(SCHILD + h.schluessel()),
                        Einsatz.keine()));
            }
        }
        e.add(zurueck(Figurmenue.START, 40));
        e.add(schliessen(44));
        return tafel(figur, 5, e);
    }

    /** Die Gaeste: je Kopf ein Knopf (Klick laedt aus), dazu "einladen" als Vorschlag. */
    Menuetafel gaeste(Player wer, Figurenliste.Figur figur, Haus h) {
        Hausbuch buch = befehle.buch();
        Hausvertrag v = buch.vertrag(h.schluessel());
        if (v == null || !v.mieter().equals(wer.getUniqueId())) {
            return haus(wer, figur, h);
        }
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        e.add(hausknopf(4, h, buch, wer, new Menuetafel.Ziel.Nichts()));
        int fach = 9;
        for (UUID g : buch.gaeste(h.schluessel())) {
            if (fach >= 36) {
                break;
            }
            String name = befehle.spielername(g);
            if (name == null || !name.matches("[A-Za-z0-9_]{1,16}")) {
                continue;
            }
            e.add(e(fach++, HausSatz.MENUE_GAST_NAME, HausSatz.MENUE_GAST_ERKLAERUNG,
                    "player_head", new Menuetafel.Ziel.Seite(GAST_WEG + h.schluessel() + ":"
                            + name), Einsatz.von("name", name)));
        }
        e.add(e(38, HausSatz.MENUE_EINLADEN_NAME, HausSatz.MENUE_EINLADEN_ERKLAERUNG,
                "writable_book", new Menuetafel.Ziel.Vorschlag(HausBefehle.ARGUMENT + " "
                        + HausBefehle.GAST), Einsatz.keine()));
        e.add(zurueck(HAUS + h.schluessel(), 40));
        e.add(schliessen(44));
        return tafel(figur, 5, e);
    }

    // --- Das Namensschild [09.12.2026, B7] ---------------------------------------------

    /**
     * Der Knopf [Namensschild]: nur der Mieter, nur mit Fenster. Das Fenster ist kein
     * Inventar - erst zu, im naechsten Tick fragen (Muster Stallmenue). Gespeichert wird
     * ueber {@link HausBefehle#beschrifte} mit dem Mietbeginn von JETZT; Abbrechen oeffnet
     * das Haus wieder. Kostenlos, darum ohne Ja-Seite und ohne Naeheprobe.
     */
    private Menuetafel schild(Player wer, Figurenliste.Figur figur, Haus h) {
        Hausvertrag v = befehle.buch().vertrag(h.schluessel());
        if (fenster == null || v == null || !v.mieter().equals(wer.getUniqueId())) {
            return haus(wer, figur, h);
        }
        int laenge = befehle.buch().werte().namensschildLaenge();
        Texteingabe eingabe = schildEingabe(h, v.schildtext(), laenge);
        java.time.Instant gefragt = v.gemietetAm();
        wer.closeInventory();
        spaeter.in(1L, () -> {
            if (wer.isOnline()) {
                fenster.frage(wer, eingabe, List.of(), text -> senden(wer,
                        befehle.beschrifte(wer, h.schluessel(), text, gefragt)),
                        p -> oeffner.oeffne(p, figur, HAUS + h.schluessel()));
            }
        });
        return null;
    }

    /**
     * Das Eingabefenster des Namensschilds: Hoechstlaenge aus der config, Zeichenregel die
     * des Hausbuchs (keine zweite Logik), vorbelegt mit dem heutigen Text.
     */
    static Texteingabe schildEingabe(Haus h, String jetzt, int laenge) {
        return new Texteingabe(HausSatz.SCHILD_EINGABE_TITEL, HausSatz.SCHILD_EINGABE_FELD,
                Einsatz.von("haus", h.name()).mit("laenge", laenge), laenge,
                text -> Hausbuch.schildtextBrauchbar(text, laenge), jetzt);
    }

    // --- Die Hausschuld: EINE Naht fuer Hausverwalter, Tuerschild und Kaemmerer [B6] ------

    /**
     * Bezahlt die Hausschuld oder zeichnet die Ja-Seite - fuer {@code hs-tu-zahlen} UND den
     * Kaemmerer. Ohne Schuld {@code ohneSchuld} (ein zweites Ja tut nichts). Die Naehe gilt
     * bei der Figur und am Tuerschild eigener Haeuser, sonst Absage und nichts gebucht.
     * {@code genannt} ist der Preis aus dem Seitennamen: weicht er von der Schuld ab, kommt
     * eine NEUE Ja-Seite und nichts ist gebucht; {@code -1} heisst ohne Preis im Namen.
     * Die Steuerschuld sperrt das Tilgen nicht ({@link Hausbuch#zahle} fragt sie nicht).
     */
    Menuetafel zahleSchuld(Player wer, Figurenliste.Figur figur, boolean tu, long genannt,
                           String tuSeite, Supplier<Menuetafel> ohneSchuld) {
        Hausbuch buch = befehle.buch();
        UUID id = wer.getUniqueId();
        long schuld = buch.schuld(id);
        if (schuld <= 0L) {
            return ohneSchuld.get();
        }
        if (!nahe(wer, orte(figur, eigeneHaeuser(buch.vertraege(id))))) {
            return fern(wer);
        }
        if (tu && (genannt < 0L || genannt == schuld)) {
            return fertig(wer, befehle.zahlen(wer));
        }
        String ziel = genannt < 0L ? tuSeite : tuSeite + schuld;
        return ja(figur, zahlknopf(4, schuld, new Menuetafel.Ziel.Nichts()), sprache.betrag(schuld),
                HausSatz.MENUE_JA_ZAHLEN, Einsatz.von("preis", sprache.betrag(schuld)),
                ziel, Figurmenue.START);
    }

    /** Die Seiten des Kaemmerers fuer die Hausschuld [B6]: Ja zeichnen oder bezahlen. */
    Menuetafel kaemmererSeite(Player wer, Figurenliste.Figur figur, String seite,
                              Supplier<Menuetafel> ohneSchuld) {
        if (seite.startsWith(KF_TU_ZAHLEN)) {
            long genannt;
            try {
                genannt = Long.parseLong(seite.substring(KF_TU_ZAHLEN.length()));
            } catch (NumberFormatException falsch) {
                genannt = 0L;
            }
            // Ein Name ohne gueltigen Preis zeichnet nur eine neue Ja-Seite.
            return zahleSchuld(wer, figur, true, Math.max(0L, genannt), KF_TU_ZAHLEN,
                    ohneSchuld);
        }
        return zahleSchuld(wer, figur, false, 0L, KF_TU_ZAHLEN, ohneSchuld);
    }

    /** Die Zeile "Hausschuld" beim Kaemmerer - {@code null} ohne Schuld. */
    Menuetafel.Eintrag kaemmererKnopf(Player wer, int fach) {
        long schuld = befehle.buch().schuld(wer.getUniqueId());
        return schuld <= 0L ? null
                : zahlknopf(fach, schuld, new Menuetafel.Ziel.Seite(KF_JA_ZAHLEN));
    }

    // --- Naehe ---------------------------------------------------------------------------

    /**
     * Wo eine Geldtat gilt [B5 Block 2]: beim Hausverwalter (der Figur dieses Menues) und am
     * Tuerschild jedes genannten Hauses - rein, ohne Server.
     */
    static List<Ort> orte(Figurenliste.Figur figur, List<Haus> haeuser) {
        List<Ort> o = new ArrayList<>();
        if (figur != null) {
            o.add(new Ort(figur.welt(), figur.x(), figur.y(), figur.z()));
        }
        for (Haus h : haeuser) {
            if (h.schild() != null) {
                o.add(new Ort(h.welt(), h.schild().x(), h.schild().y(), h.schild().z()));
            }
        }
        return o;
    }

    /** Ob er nah genug an einem der Orte steht - die Reichweite des Bankfachfensters. */
    private boolean nahe(Player wer, List<Ort> orte) {
        Location hier = wer.getLocation();
        for (Ort o : orte) {
            World welt = weltVon.apply(o.welt());
            if (welt != null && Bankfachfenster.nahGenug(hier, new Location(welt, o.x() + 0.5,
                    o.y(), o.z() + 0.5))) {
                return true;
            }
        }
        return false;
    }

    // --- Bausteine -----------------------------------------------------------------------

    private Haus haus(String schluessel) {
        return befehle.buch().verzeichnis().mitSchluessel(schluessel.toLowerCase(Locale.ROOT));
    }

    private List<Haus> eigeneHaeuser(List<Hausvertrag> eigene) {
        List<Haus> l = new ArrayList<>();
        for (Hausvertrag v : eigene) {
            Haus h = befehle.buch().verzeichnis().mitSchluessel(v.haus());
            if (h != null) {
                l.add(h);
            }
        }
        return l;
    }

    /** Ein Hausknopf: frei, bewohnt (fremd) oder eigen (auch gesperrt). */
    private Menuetafel.Eintrag hausknopf(int fach, Haus h, Hausbuch buch, Player wer,
                                         Menuetafel.Ziel nach) {
        Hausvertrag v = buch.vertrag(h.schluessel());
        Menuetafel.Ziel ziel = nach != null ? nach
                : new Menuetafel.Ziel.Seite(HAUS + h.schluessel());
        if (v == null) {
            Long miete = buch.werte().stufen().get(h.stufe());
            return e(fach, HausSatz.MENUE_HAUS_NAME, HausSatz.MENUE_FREI, "oak_door", ziel,
                    Einsatz.von("haus", h.name()).mit("stufe", h.stufe()).mit("miete",
                            miete == null ? "-" : sprache.betrag(miete)));
        }
        if (!v.mieter().equals(wer.getUniqueId())) {
            String name = befehle.spielername(v.mieter());
            return e(fach, HausSatz.MENUE_HAUS_NAME, HausSatz.MENUE_BEWOHNT, "iron_door",
                    ziel, Einsatz.von("haus", h.name()).mit("stufe", h.stufe())
                            .mit("spieler", name == null ? "?" : name));
        }
        if (v.gesperrt()) {
            return e(fach, HausSatz.MENUE_HAUS_NAME, HausSatz.MENUE_GESPERRT, "iron_bars",
                    ziel, Einsatz.von("haus", h.name()).mit("schuld",
                            sprache.betrag(v.schuld())));
        }
        DateTimeFormatter tag = sprache.muster(HausSatz.TAG_MUSTER);
        return e(fach, HausSatz.MENUE_HAUS_NAME, HausSatz.MENUE_EIGEN, "red_bed", ziel,
                Einsatz.von("haus", h.name()).mit("stufe", h.stufe())
                        .mit("miete", sprache.betrag(v.miete()))
                        .mit("tag", tag.format(v.bezahltBis())));
    }

    private Menuetafel.Eintrag zahlknopf(int fach, long schuld, Menuetafel.Ziel ziel) {
        return e(fach, HausSatz.MENUE_ZAHLEN_NAME, HausSatz.MENUE_ZAHLEN_ERKLAERUNG,
                "gold_ingot", ziel,
                Einsatz.von("schuld", sprache.betrag(schuld)));
    }

    private static Menuetafel.Eintrag e(int fach, Satz name, Satz erklaerung, String ding,
                                        Menuetafel.Ziel ziel, Einsatz werte) {
        return new Menuetafel.Eintrag(fach, name, erklaerung, ding, ziel, werte);
    }

    private static Menuetafel.Eintrag schliessen(int fach) {
        return e(fach, MenueSatz.ORT_SCHLIESSEN_NAME, MenueSatz.ORT_SCHLIESSEN_ERKLAERUNG,
                "barrier", new Menuetafel.Ziel.Schliessen(), Einsatz.keine());
    }

    private static Menuetafel.Eintrag zurueck(String seite, int fach) {
        return e(fach, MenueSatz.FG_ZURUECK_NAME, MenueSatz.FG_ZURUECK_ERKLAERUNG, "arrow",
                new Menuetafel.Ziel.Seite(seite), Einsatz.keine());
    }

    private static Menuetafel tafel(Figurenliste.Figur figur, int zeilen,
                                    List<Menuetafel.Eintrag> e) {
        return new Menuetafel(MenueSatz.FG_TITEL, zeilen, e, Einsatz.von("name", figur.name()));
    }

    /** Bestaetigung mit Preis: Ja geht auf die TU-Seite (Naeheprobe), Nein zurueck. */
    private static Menuetafel ja(Figurenliste.Figur figur, Menuetafel.Eintrag sache,
                                 String preis, Satz jaErklaerung, Einsatz werte, String tu,
                                 String zurueck) {
        return tafel(figur, 3, List.of(sache,
                e(Schmiedmenue.FACH_JA, MenueSatz.ORT_JA_NAME, jaErklaerung, "lime_concrete",
                        new Menuetafel.Ziel.Seite(tu), werte.mit("preis", preis)),
                e(Schmiedmenue.FACH_NEIN, MenueSatz.ORT_NEIN_NAME,
                        MenueSatz.ORT_NEIN_ERKLAERUNG, "red_concrete",
                        new Menuetafel.Ziel.Seite(zurueck), Einsatz.keine())));
    }

    private static Menuetafel jaOhnePreis(Figurenliste.Figur figur, Menuetafel.Eintrag sache,
                                          Satz jaName, Satz jaErklaerung, Einsatz werte,
                                          String tu, String zurueck) {
        return tafel(figur, 3, List.of(sache,
                e(Schmiedmenue.FACH_JA, jaName, jaErklaerung, "lime_concrete",
                        new Menuetafel.Ziel.Seite(tu), werte),
                e(Schmiedmenue.FACH_NEIN, MenueSatz.ORT_NEIN_NAME,
                        MenueSatz.ORT_NEIN_ERKLAERUNG, "red_concrete",
                        new Menuetafel.Ziel.Seite(zurueck), Einsatz.keine())));
    }

    /** Ausser Reichweite: Absage, nichts gebucht, das Menue ist zu. */
    private Menuetafel fern(Player wer) {
        return fertig(wer, sprache.bau(HausSatz.MENUE_FERN, 1L, Einsatz.keine()));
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
