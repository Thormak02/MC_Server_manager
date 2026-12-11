package de.freimarken.paper;

import de.freimarken.kern.Haus;
import de.freimarken.kern.Hausbuch;
import de.freimarken.kern.Hausvertrag;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Consumer;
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
    /** Gast ausladen [B19]: eine Tat, danach die Gaeste-Seite - darum mit der Marke [B23]. */
    static final String GAST_WEG = Ortsmenues.NACH_TAT + "hs-gastweg:";
    /** Die Gaeste-Seite nach der Antwort des Gast-Fensters [B23]: die Tat hat geklungen. */
    static final String GAESTE_NACH_TAT = Ortsmenues.NACH_TAT + GAESTE;
    /** Die Startseite nach "das Haus ist weg" [B25]: der Satz hat geklungen - still. */
    static final String START_NACH_TAT = Ortsmenues.NACH_TAT + Figurmenue.START;
    /** Die Hausschuld beim Kaemmerer [B6]: Ja-Seite, und die Tat mit dem Preis im Namen. */
    static final String KF_JA_ZAHLEN = "ja-kf-hausschuld";
    static final String KF_TU_ZAHLEN = "kf-tu-hausschuld:";
    /** Das Namensschild [B7]: oeffnet das Eingabefenster (nur der Mieter). */
    static final String SCHILD = "hs-schild:";
    /** Der Heimweg [B7]: dieselbe Methode wie /haus heim <haus>. */
    static final String HEIM = "hs-heim:";
    /** Gast einladen [B19]: oeffnet das Eingabefenster fuer den Gastnamen (nur der Mieter). */
    static final String EINLADEN = "hs-einladen:";
    /** Die Namensregel fuer Spielernamen - Gaeste-Koepfe UND das Eingabefenster [B19]. */
    static final String SPIELERNAME = "[A-Za-z0-9_]{1,16}";
    /** So lang ist ein Spielername hoechstens - das Feld des Gast-Fensters [B19]. */
    static final int NAMENSLAENGE = 16;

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
    /** Die Klaenge der Ortsmenues [B21] - null (oder null geliefert): still. */
    private volatile Supplier<Figurenliste.Klaenge> klaenge;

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

    /**
     * Gibt die Klaenge herein [B21] - die der Ortsmenues, frisch je Tat (Neuladen). Gespielt
     * werden nur erfolg und absage, und nur nach einer Tat: Oeffnen, Blaettern und
     * Bestaetigen spielt Ortsmenues beim Zeigen der Seite. Folgt der Tat eine Seite, traegt
     * ihr Name die Marke {@link Ortsmenues#NACH_TAT} - dann blaettert es nicht [B23].
     */
    void gibKlaenge(Supplier<Figurenliste.Klaenge> klaenge) {
        this.klaenge = klaenge;
    }

    @Override
    public Menuetafel seite(Player wer, Figurenliste.Figur figur, String seite) {
        Hausbuch buch = befehle.buch();
        UUID id = wer.getUniqueId();
        // Ein Haus, das zwischen Zeichnen und Klick verschwunden ist: weg(...) [B25].
        if (seite.startsWith(HEIM)) {
            String k = seite.substring(HEIM.length());
            Haus h = haus(k);
            return h == null ? weg(wer, figur, k, false)
                    : fertig(wer, befehle.heimTat(wer, h.schluessel(), nachHeim(wer)));
        }
        if (seite.startsWith(SCHILD)) {
            String k = seite.substring(SCHILD.length());
            Haus h = haus(k);
            return h == null ? weg(wer, figur, k, false) : schild(wer, figur, h);
        }
        if (seite.startsWith(EINLADEN)) {
            String k = seite.substring(EINLADEN.length());
            Haus h = haus(k);
            return h == null ? weg(wer, figur, k, false) : einladen(wer, figur, h);
        }
        if (seite.startsWith(HAUS)) {
            String k = seite.substring(HAUS.length());
            Haus h = haus(k);
            return h == null ? weg(wer, figur, k, false) : haus(wer, figur, h);
        }
        if (seite.startsWith(JA_MIETEN) || seite.startsWith(TU_MIETEN)) {
            boolean tu = seite.startsWith(TU_MIETEN);
            String k = seite.substring((tu ? TU_MIETEN : JA_MIETEN).length());
            Haus h = haus(k);
            if (h == null) {
                return weg(wer, figur, k, false);
            }
            if (!nahe(wer, orte(figur, List.of(h)))) {
                return fern(wer);
            }
            if (tu) {
                return fertig(wer, befehle.mietenTat(wer, h.schluessel(), true));
            }
            List<Component> angebot = befehle.merke(wer, h.schluessel());
            long preis = befehle.gemerkt(id, h.schluessel());
            if (preis < 0L) {
                return fertig(wer, angebot, false);
            }
            return ja(figur, hausknopf(4, h, buch, wer, new Menuetafel.Ziel.Nichts()), sprache.betrag(preis),
                    HausSatz.MENUE_JA_MIETEN, Einsatz.von("haus", h.anzeigename())
                            .mit("preis", sprache.betrag(preis)),
                    TU_MIETEN + h.schluessel(), HAUS + h.schluessel());
        }
        if (JA_ZAHLEN.equals(seite) || TU_ZAHLEN.equals(seite)) {
            return zahleSchuld(wer, figur, TU_ZAHLEN.equals(seite), -1L, TU_ZAHLEN,
                    () -> start(wer, figur));
        }
        if (seite.startsWith(JA_KUENDIGEN) || seite.startsWith(TU_KUENDIGEN)) {
            boolean tu = seite.startsWith(TU_KUENDIGEN);
            String k = seite.substring((tu ? TU_KUENDIGEN : JA_KUENDIGEN).length());
            Haus h = haus(k);
            if (h == null) {
                return weg(wer, figur, k, false);
            }
            if (tu) {
                return fertig(wer, befehle.kuendigenTat(wer, h.schluessel(), true));
            }
            List<Component> frage = befehle.kuendigen(wer, h.schluessel(), false);
            if (!befehle.kuendigungGefragt(id, h.schluessel())) {
                return fertig(wer, frage, false);
            }
            return jaOhnePreis(figur, hausknopf(4, h, buch, wer, new Menuetafel.Ziel.Nichts()),
                    HausSatz.MENUE_JA_KUENDIGEN_NAME, HausSatz.MENUE_JA_KUENDIGEN,
                    Einsatz.von("haus", h.anzeigename()), TU_KUENDIGEN + h.schluessel(),
                    HAUS + h.schluessel());
        }
        if (seite.startsWith(GAESTE) || seite.startsWith(GAESTE_NACH_TAT)) {
            // Nach dem Gast-Fenster hat die Tat schon geklungen - dann nur der Satz.
            boolean geklungen = seite.startsWith(GAESTE_NACH_TAT);
            String k = seite.substring((geklungen ? GAESTE_NACH_TAT : GAESTE).length());
            Haus h = haus(k);
            return h == null ? weg(wer, figur, k, geklungen) : gaeste(wer, figur, h);
        }
        if (seite.startsWith(GAST_WEG)) {
            String[] t = seite.substring(GAST_WEG.length()).split(":", 2);
            Haus h = t.length == 2 ? haus(t[0]) : null;
            if (h == null) {
                return weg(wer, figur, t[0], false);
            }
            // Die Seite bleibt; ihr Name traegt die Marke - es klingt nur die Tat [B23].
            antworte(wer, befehle.gastTat(wer, h.schluessel(), t[1], false));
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
                // [B37] Zeigt das gespeicherte Schild nichts, sagt der Knopf es - dieselbe
                // Regel wie der Beitrittshinweis (HausBefehle.schildNeuSetzen).
                e.add(e(30, HausSatz.MENUE_SCHILD_NAME, HausBefehle.schildNeuSetzen(h, v)
                        ? HausSatz.MENUE_SCHILD_NEU : HausSatz.MENUE_SCHILD_ERKLAERUNG,
                        "oak_sign", new Menuetafel.Ziel.Seite(SCHILD + h.schluessel()),
                        Einsatz.keine()));
            }
        }
        e.add(zurueck(Figurmenue.START, 40));
        e.add(schliessen(44));
        return tafel(figur, 5, e);
    }

    /**
     * Die Gaeste: je Kopf ein Knopf (Klick laedt aus, an DIESEM Haus), dazu "einladen" - mit
     * Eingabefenster als Knopf zum Fenster [B19], ohne Fenster als Befehlsvorschlag.
     */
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
            if (name == null || !name.matches(SPIELERNAME)) {
                continue;
            }
            e.add(e(fach++, HausSatz.MENUE_GAST_NAME, HausSatz.MENUE_GAST_ERKLAERUNG,
                    "player_head", new Menuetafel.Ziel.Seite(GAST_WEG + h.schluessel() + ":"
                            + name), Einsatz.von("name", name)));
        }
        if (fenster != null) {
            e.add(e(38, HausSatz.MENUE_EINLADEN_NAME, HausSatz.MENUE_EINLADEN_FENSTER,
                    "writable_book", new Menuetafel.Ziel.Seite(EINLADEN + h.schluessel()),
                    Einsatz.keine()));
        } else {
            e.add(e(38, HausSatz.MENUE_EINLADEN_NAME, HausSatz.MENUE_EINLADEN_ERKLAERUNG,
                    "writable_book", new Menuetafel.Ziel.Vorschlag(HausBefehle.ARGUMENT + " "
                            + HausBefehle.GAST), Einsatz.keine()));
        }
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
                fenster.frage(wer, eingabe, List.of(),
                        text -> nachSchildFenster(wer, figur, h, text, gefragt),
                        p -> oeffner.oeffne(p, figur, HAUS + h.schluessel()));
            }
        });
        return null;
    }

    /**
     * Der Rueckruf des Namensschild-Fensters [B23]: die Tat und ihr EIN Klang; es folgt
     * keine Seite (das Menue ist schon zu). Ist das Haus inzwischen weg (frisch gefragt),
     * keine Tat: {@link #weg} [B26] - wie beim Gast-Fenster.
     */
    void nachSchildFenster(Player wer, Figurenliste.Figur figur, Haus h, String text,
                           java.time.Instant gefragt) {
        if (haus(h.schluessel()) == null) {
            weg(wer, figur, h.schluessel(), false);
            return;
        }
        antworte(wer, schildAusFenster(wer, h, text, gefragt));
    }

    /**
     * Die Antwort aus dem Namensschild-Fenster [B22] - DIE Schild-Tat mit der Fenster-Weiche:
     * Ist der Vertrag inzwischen ein anderer, sagt sie den Fenstersatz ohne Befehl (der
     * Satz selbst steht in HausBefehle).
     */
    HausBefehle.Antwort schildAusFenster(Player wer, Haus h, String text,
                                         java.time.Instant gefragt) {
        return befehle.beschrifteTat(wer, h.schluessel(), text, gefragt, true);
    }

    /**
     * Das Eingabefenster des Namensschilds: Hoechstlaenge aus der config, Zeichenregel die
     * des Hausbuchs (keine zweite Logik), vorbelegt mit dem heutigen Text.
     */
    static Texteingabe schildEingabe(Haus h, String jetzt, int laenge) {
        // Vorbelegt wird nur ein gespeichertes Schild, das etwas zeigt [B31] - eines nur aus
        // Fuellern (vor B28 gespeichert) wie keins, dieselbe Frage wie das Weltschild.
        return new Texteingabe(HausSatz.SCHILD_EINGABE_TITEL, HausSatz.SCHILD_EINGABE_FELD,
                Einsatz.von("haus", h.anzeigename()).mit("laenge", laenge), laenge,
                text -> Hausbuch.schildtextBrauchbar(text, laenge),
                Hausbuch.schildtextZeigt(jetzt) ? jetzt : "");
    }

    // --- Gast einladen per Eingabefenster [09.12.2026, B19] -----------------------------

    /**
     * Der Knopf [Gast einladen]: nur der Mieter, nur mit Fenster - wie das Namensschild
     * (erst zu, im naechsten Tick fragen). Die Antwort geht durch {@link #nachGastFenster};
     * danach und nach Abbrechen kommt die Gaeste-Seite wieder - nach der Antwort mit der
     * Marke (es klingt nur die Tat), nach Abbrechen ohne (blaettern) [B23]. Esc ist gesperrt
     * [B24]: Nur [Abbrechen] fuehrt hinaus - und damit zurueck zur Gaeste-Seite.
     */
    private Menuetafel einladen(Player wer, Figurenliste.Figur figur, Haus h) {
        Hausvertrag v = befehle.buch().vertrag(h.schluessel());
        if (fenster == null || v == null || !v.mieter().equals(wer.getUniqueId())) {
            return haus(wer, figur, h);
        }
        Texteingabe eingabe = gastEingabe(h);
        java.time.Instant gefragt = v.gemietetAm();
        wer.closeInventory();
        spaeter.in(1L, () -> {
            if (wer.isOnline()) {
                fenster.frage(wer, eingabe, List.of(),
                        name -> nachGastFenster(wer, figur, h, name, gefragt),
                        p -> oeffner.oeffne(p, figur, GAESTE + h.schluessel()), false);
            }
        });
        return null;
    }

    /**
     * Der Rueckruf des Gast-Fensters [B23]: die Tat mit ihrem EIN Klang, dann die
     * Gaeste-Seite mit der Marke {@link Ortsmenues#NACH_TAT} - Ortsmenues blaettert nicht.
     * Ist das Haus inzwischen weg (frisch gefragt), keine Tat: {@link #weg} [B25].
     */
    void nachGastFenster(Player wer, Figurenliste.Figur figur, Haus h, String name,
                         java.time.Instant gefragt) {
        if (haus(h.schluessel()) == null) {
            weg(wer, figur, h.schluessel(), false);
            return;
        }
        antworte(wer, gastAusFenster(wer, h, name, gefragt));
        oeffner.oeffne(wer, figur, GAESTE_NACH_TAT + h.schluessel());
    }

    /**
     * Die Antwort aus dem Gast-Fenster - sie kann viel spaeter kommen. Darum FRISCH: Ist er
     * nicht mehr Mieter dieses Hauses oder ist es ein neuer Vertrag (anderer Mietbeginn als
     * beim Oeffnen), wird nichts geschrieben (GAST_VERALTET, eigener Satz ohne Befehl [B20]).
     * Sonst DIE Gast-Tat mit diesem Haus, mit der Fenster-Weiche: Auch ein Wettlauf danach
     * (VERALTET) und UNGEWISS sagen ihre Saetze ohne /haus [B23].
     */
    HausBefehle.Antwort gastAusFenster(Player wer, Haus h, String name,
                                       java.time.Instant gefragt) {
        Hausvertrag v = befehle.buch().vertrag(h.schluessel());
        if (v == null || !v.mieter().equals(wer.getUniqueId())
                || !v.gemietetAm().equals(gefragt)) {
            return HausBefehle.Antwort.nein(sprache.bau(HausSatz.GAST_VERALTET, 1L,
                    Einsatz.von("haus", h.anzeigename())));
        }
        return befehle.gastTat(wer, h.schluessel(), name, true, true);
    }

    /** Das Eingabefenster des Gastnamens: die Namensregel der Gaeste-Koepfe, leer vorbelegt. */
    static Texteingabe gastEingabe(Haus h) {
        return new Texteingabe(HausSatz.GAST_EINGABE_TITEL, HausSatz.GAST_EINGABE_FELD,
                Einsatz.von("haus", h.anzeigename()).mit("laenge", NAMENSLAENGE), NAMENSLAENGE,
                text -> text.matches(SPIELERNAME), "");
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
            return fertig(wer, befehle.zahlenTat(wer));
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
                    Einsatz.von("haus", h.anzeigename()).mit("stufe", h.stufe()).mit("miete",
                            miete == null ? "-" : sprache.betrag(miete)));
        }
        if (!v.mieter().equals(wer.getUniqueId())) {
            String name = befehle.spielername(v.mieter());
            return e(fach, HausSatz.MENUE_HAUS_NAME, HausSatz.MENUE_BEWOHNT, "iron_door",
                    ziel, Einsatz.von("haus", h.anzeigename()).mit("stufe", h.stufe())
                            .mit("spieler", name == null ? "?" : name));
        }
        if (v.gesperrt()) {
            return e(fach, HausSatz.MENUE_HAUS_NAME, HausSatz.MENUE_GESPERRT, "iron_bars",
                    ziel, Einsatz.von("haus", h.anzeigename()).mit("schuld",
                            sprache.betrag(v.schuld())));
        }
        DateTimeFormatter tag = sprache.muster(HausSatz.TAG_MUSTER);
        return e(fach, HausSatz.MENUE_HAUS_NAME, HausSatz.MENUE_EIGEN, "red_bed", ziel,
                Einsatz.von("haus", h.anzeigename()).mit("stufe", h.stufe())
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

    /**
     * Das Haus ist weg [B25] - zwischen Zeichnen und Klick aus dem Verzeichnis gefallen. DIE
     * Stelle fuer alle Zweige: EIN Satz ({@link HausBefehle#hausWeg} [B27]) mit
     * EINEM absage, dann die Startseite mit der Marke - still. {@code geklungen}: die Tat
     * davor hat schon geklungen (Gaeste-Seite nach dem Gast-Fenster) - dann nur der Satz.
     * Ohne Oeffner (oder ohne Recht an der Figur) ist das Menue danach zu.
     */
    private Menuetafel weg(Player wer, Figurenliste.Figur figur, String schluessel,
                           boolean geklungen) {
        List<Component> satz = HausBefehle.hausWeg(sprache, schluessel.toLowerCase(Locale.ROOT));
        if (geklungen) {
            senden(wer, satz);
        } else {
            antworte(wer, HausBefehle.Antwort.nein(satz));
        }
        if (oeffner == null || !oeffner.oeffne(wer, figur, START_NACH_TAT)) {
            wer.closeInventory();
        }
        return null;
    }

    /** Ausser Reichweite: Absage, nichts gebucht, das Menue ist zu. */
    private Menuetafel fern(Player wer) {
        return fertig(wer, sprache.bau(HausSatz.MENUE_FERN, 1L, Einsatz.keine()), false);
    }

    /** Die Tat ist getan (oder abgesagt): Menue zu, EIN Klang, Zeilen in den Chat. */
    private Menuetafel fertig(Player wer, List<Component> zeilen, boolean gelungen) {
        return fertig(wer, new HausBefehle.Antwort(zeilen, gelungen));
    }

    /** Die Antwort GANZ weiterreichen - auch {@code unterwegs} [B24]. */
    private Menuetafel fertig(Player wer, HausBefehle.Antwort antwort) {
        wer.closeInventory();
        antworte(wer, antwort);
        return null;
    }

    /**
     * Der Rueckruf nach dem Heim-Sprung [B24]: gelungen - DER erfolg, ueber {@link #antworte};
     * nicht gelungen - still, die Reise sagt selbst ab (und erstattet). Die Reise ruft ihn
     * nur nach einem Sprung, nie nach einer frueheren Absage.
     */
    Consumer<Boolean> nachHeim(Player wer) {
        return gelungen -> {
            if (gelungen) {
                antworte(wer, new HausBefehle.Antwort(List.of(), true));
            }
        };
    }

    /**
     * Die EINE Klangstelle [B21]: gelungen - erfolg, sonst absage (auch UNGEWISS), dann die
     * Zeilen. Fuer fertig UND die Taten, nach denen eine Seite bleibt (Gast ausladen, die
     * Antworten der Eingabefenster). Leerer Schluessel oder keine Klaenge: still. Folgt eine
     * Seite, traegt ihr Name die Marke {@link Ortsmenues#NACH_TAT}: Der Spieler hoert GENAU
     * diesen einen Klang, kein blaettern dazu [B23]. Unterwegs (Heimweg angestossen): still,
     * der Klang kommt ueber {@link #nachHeim} [B24].
     */
    private void antworte(Player wer, HausBefehle.Antwort antwort) {
        Supplier<Figurenliste.Klaenge> k = klaenge;
        Figurenliste.Klaenge satz = k == null ? null : k.get();
        if (satz != null && !antwort.unterwegs()) {
            Ortsmenues.klinge(wer, antwort.gelungen() ? satz.erfolg() : satz.absage());
        }
        senden(wer, antwort.zeilen());
    }

    /** Die EINE Sendestelle dieser Klasse. */
    private static void senden(Player an, List<Component> zeilen) {
        zeilen.forEach(an::sendMessage);
    }
}
