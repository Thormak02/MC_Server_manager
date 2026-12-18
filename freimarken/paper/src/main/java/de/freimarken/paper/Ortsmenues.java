package de.freimarken.paper;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Function;
import java.util.function.Supplier;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import org.bukkit.entity.Player;

/**
 * Die Bukkit-Haelfte der Ortsmenues [07.12.2026, O1]: oeffnet das Menue einer Figur,
 * zeichnet Seiten (im naechsten Tick - ein Inventar wird nie mitten im Klickereignis
 * geoeffnet), schlaegt Befehle vor und spielt die Klaenge.
 *
 * <p>Entschieden wird woanders: was ein Klick auf die Figur tut in {@link
 * Figurenliste#antwort}, wie eine Seite aussieht in {@link Schmiedmenue}, was ein Klick im
 * Menue tut in {@link Menuewache}. Gebucht wird nur ueber den Befehl.
 */
final class Ortsmenues implements Menuewache.Seitenwechsel {

    private final Menuehand hand;
    private final SchmiedBefehle schmied;
    private final Function<String, Figurenliste.Figur> figurVon;
    private final Supplier<Figurenliste.Klaenge> klaenge;
    private final Sprache sprache;
    private final Spaeter spaeter;
    private final Dialogeingabe eingabe;
    private final Orte orte;
    /**
     * Die Welt einer Figur nach ihrem kurzen Namen [08.12.2026, Gutachten last] - DERSELBE
     * Aufloeser wie bei den Figuren selbst (FreimarkenPlugin.eigeneWelt). Die Welten tragen
     * den Namensraum, ein Suchen nach dem kurzen Namen findet nichts.
     */
    private final Function<String, org.bukkit.World> weltVon;
    /**
     * Wer einen Seitenwechsel offen hat [07.12.2026, O2, Gutachten O1]: Eine Klickflut auf
     * einen Seitenknopf plant so nur EIN Neuzeichnen je Spieler und Tick.
     */
    private final java.util.Set<java.util.UUID> ausstehend =
            java.util.concurrent.ConcurrentHashMap.newKeySet();
    /**
     * Das Register der Orte [08.12.2026, R0]: Menue auf Seite und Recht. Die alten Orte
     * meldet der Bau selbst (aus {@link Orte}), jeder neue Ort meldet sich ueber
     * {@link #melde} - und nicht mehr ueber eine weitere Komponente von {@link Orte}.
     */
    private final Map<String, Eintrag> register = new LinkedHashMap<>();
    /** Die Hausschuld beim Kaemmerer [B6] - gesetzt in richteHausmenueEin; null bis dahin. */
    private volatile Hausseiten hausschuld;

    /**
     * Die anderen Orte [O2] - jeder Teil darf fehlen (null), dann sagt die Figur "kommt
     * bald". Tafel 31de haelt, dass der Start jeden uebergibt. Seit R0 [08.12.2026]
     * geschlossen: Ein neuer Ort kommt NICHT als Komponente hierher, sondern ueber
     * {@link Ortsmenues#melde}.
     */
    record Orte(SpendenBefehle spenden, Supplier<List<Long>> knoepfe, Jagdwache jagd,
                RennBefehle rennen, boolean rundgang, java.util.logging.Logger protokoll,
                BankfachBefehle bankfach, Bankfachfenster fenster, WerbungBefehle werbung,
                BerufeBefehle meisterbuch) {
        static final Orte KEINE = new Orte(null, List::of, null, null, false, null, null,
                null, null, null);

        /** Ohne Meisterbuch - so bauen es die Proben vor J1. */
        Orte(SpendenBefehle spenden, Supplier<List<Long>> knoepfe, Jagdwache jagd,
             RennBefehle rennen, boolean rundgang, java.util.logging.Logger protokoll,
             BankfachBefehle bankfach, Bankfachfenster fenster, WerbungBefehle werbung) {
            this(spenden, knoepfe, jagd, rennen, rundgang, protokoll, bankfach, fenster,
                    werbung, null);
        }

        /** Ohne Werbung - so bauen es die Proben vor C4. */
        Orte(SpendenBefehle spenden, Supplier<List<Long>> knoepfe, Jagdwache jagd,
             RennBefehle rennen, boolean rundgang, java.util.logging.Logger protokoll,
             BankfachBefehle bankfach, Bankfachfenster fenster) {
            this(spenden, knoepfe, jagd, rennen, rundgang, protokoll, bankfach, fenster, null,
                    null);
        }

        /** Ohne Fenster - so bauen es die Proben vor J5. */
        Orte(SpendenBefehle spenden, Supplier<List<Long>> knoepfe, Jagdwache jagd,
             RennBefehle rennen, boolean rundgang, java.util.logging.Logger protokoll,
             BankfachBefehle bankfach) {
            this(spenden, knoepfe, jagd, rennen, rundgang, protokoll, bankfach, null, null,
                    null);
        }

        /** Ohne Bankfach - so bauen es die Proben der Orte vor C3. */
        Orte(SpendenBefehle spenden, Supplier<List<Long>> knoepfe, Jagdwache jagd,
             RennBefehle rennen, boolean rundgang, java.util.logging.Logger protokoll) {
            this(spenden, knoepfe, jagd, rennen, rundgang, protokoll, null, null, null, null);
        }
    }

    Ortsmenues(Menuehand hand, SchmiedBefehle schmied,
               Function<String, Figurenliste.Figur> figurVon,
               Supplier<Figurenliste.Klaenge> klaenge, Sprache sprache, Spaeter spaeter,
               Dialogeingabe eingabe) {
        this(hand, schmied, figurVon, klaenge, sprache, spaeter, eingabe, Orte.KEINE);
    }

    Ortsmenues(Menuehand hand, SchmiedBefehle schmied,
               Function<String, Figurenliste.Figur> figurVon,
               Supplier<Figurenliste.Klaenge> klaenge, Sprache sprache, Spaeter spaeter,
               Dialogeingabe eingabe, Orte orte) {
        this(hand, schmied, figurVon, klaenge, sprache, spaeter, eingabe, orte, name -> null);
    }

    Ortsmenues(Menuehand hand, SchmiedBefehle schmied,
               Function<String, Figurenliste.Figur> figurVon,
               Supplier<Figurenliste.Klaenge> klaenge, Sprache sprache, Spaeter spaeter,
               Dialogeingabe eingabe, Orte orte, Function<String, org.bukkit.World> weltVon) {
        this.weltVon = weltVon == null ? name -> null : weltVon;
        this.hand = hand;
        this.schmied = schmied;
        this.figurVon = figurVon;
        this.klaenge = klaenge;
        this.sprache = sprache;
        this.spaeter = spaeter;
        this.eingabe = eingabe;
        this.orte = orte == null ? Orte.KEINE : orte;
        meldeAlteOrte();
    }

    /**
     * Eine Seite eines gemeldeten Ortes [R0]: die Tafel - oder {@code null}, wenn die Seite
     * selbst gehandelt hat (Absage im Chat, Dialog offen). Eine Ausnahme faengt
     * {@link #ortsseite} und sagt "gestoert".
     */
    @FunctionalInterface
    interface Ortsseite {
        Menuetafel seite(Player wer, Figurenliste.Figur figur, String seite);
    }

    /** Ein gemeldeter Ort: seine Seiten und das Recht, das Klick und Seitenwechsel fragen. */
    record Eintrag(Ortsseite seite, String recht) {
    }

    /** Die Gedenktafeln beim Spendenverwalter [D12] - gesetzt in richteBahnDEin. */
    private volatile Gedenkseiten gedenken;

    /** Die Gedenktafeln hereingeben [D12] - einmal beim Start. */
    void gibGedenken(Gedenkseiten seiten) {
        this.gedenken = seiten;
    }

    /** Die Hausschuld fuer den Kaemmerer hereingeben [B6] - einmal beim Start. */
    void gibHausschuld(Hausseiten seiten) {
        this.hausschuld = seiten;
    }

    // RUNDE 49 [13.12.2026, N49]: Felder und gib-Methoden der Seiten, je Bahn UEBER ihrem
    // Anker. Einen neuen Ort meldet die Bahn in FreimarkenPlugin (ihre Anmeldung) ueber
    // melde(...), nicht in meldeAlteOrte.
    /**
     * Haengt die Seite "Drachenabend" an den gemeldeten Ort {@code menue} [14.12.2026, R49b
     * F49b] - die Drachenwartin ({@code menue: drachenflug}). Seiten mit
     * {@link Drachenabendseite#SEITE} zeichnet die Drachenabendseite, alle anderen der Ort
     * wie bisher; seine Startseite bekommt den Knopf (eine Reihe mehr). Recht und Seiten des
     * Ortes bleiben.
     *
     * @return ob der Ort gemeldet war (sonst bleibt alles unveraendert)
     */
    boolean gibDrachenabendseite(String menue, Drachenabendseite seite) {
        Eintrag alt = register.get(menue);
        if (alt == null || seite == null) {
            return false;
        }
        register.put(menue, new Eintrag((wer, figur, s) -> {
            if (s != null && s.startsWith(Drachenabendseite.SEITE)) {
                return seite.seite(s);
            }
            Menuetafel tafel = alt.seite().seite(wer, figur, s);
            return s == null || Figurmenue.START.equals(s) ? seite.mitKnopf(tafel) : tafel;
        }, alt.recht()));
        return true;
    }
    // BAHN-F-R49: Drachenwaerter-Seite (naechster Drachenabend) - Felder direkt UEBER dieser Zeile
    //
    // Bahn G: die Seite "Ueberfaelle" an der Jaeger-Figur.
    //
    /**
     * Haengt die Seite "Ueberfaelle" an den gemeldeten Ort {@code menue} [13.12.2026, R49
     * G] - die Jaeger-Figur (Lockmittel-Haendler). Seiten mit {@link Ueberfallseite#SEITE}
     * zeichnet die Ueberfallseite, alle anderen der Ort wie bisher; seine Startseite bekommt
     * den Knopf. Recht und Seiten des Ortes bleiben, wie sie sind.
     *
     * @return ob der Ort gemeldet war (sonst bleibt alles unveraendert)
     */
    boolean gibUeberfallseite(String menue, Ueberfallseite seite) {
        Eintrag alt = register.get(menue);
        if (alt == null || seite == null) {
            return false;
        }
        register.put(menue, new Eintrag((wer, figur, s) -> {
            if (s != null && s.startsWith(Ueberfallseite.SEITE)) {
                return seite.seite(wer, s);
            }
            Menuetafel tafel = alt.seite().seite(wer, figur, s);
            return s == null || Figurmenue.START.equals(s) ? seite.mitKnopf(tafel, wer) : tafel;
        }, alt.recht()));
        return true;
    }
    // BAHN-G-R49: Ueberfall-Seite - Felder und gib-Methoden direkt UEBER dieser Zeile

    /**
     * [R50 F50] Haengt die Seite "Lotterie" an den gemeldeten Ort {@code menue} - den
     * Kontorschreiber ({@code menue: auftragsbrett}). Seiten mit {@link Lotterieseite#SEITE}
     * zeichnet die Lotterieseite (mit "Zurueck" zur Liste); die Liste des Ortes - Startseite
     * und {@code al:}-Seiten - bekommt den Knopf "Lotterie", solange die Lotterie greift
     * (gelesen bei jedem Zeichnen). Recht und Seiten des Ortes bleiben.
     *
     * @return ob der Ort gemeldet war (sonst bleibt alles unveraendert)
     */
    boolean gibLotterieseite(String menue, Lotterieseite seite) {
        Eintrag alt = register.get(menue);
        if (alt == null || seite == null) {
            return false;
        }
        register.put(menue, new Eintrag((wer, figur, s) -> {
            if (s != null && s.startsWith(Lotterieseite.SEITE)) {
                return seite.seite(wer.getUniqueId(), true);
            }
            Menuetafel tafel = alt.seite().seite(wer, figur, s);
            return s == null || Figurmenue.START.equals(s) || s.startsWith(Auftragmenue.LISTE)
                    ? seite.mitKnopf(tafel) : tafel;
        }, alt.recht()));
        return true;
    }
    // BAHN-F50: Lotterie-Seite - gib-Methode direkt UEBER dieser Zeile

    /**
     * Meldet ein Ortsmenue an [08.12.2026, R0] - die EINE Stelle, an der ein neuer Ort
     * dazukommt. Danach oeffnet die Figur mit diesem {@code menue} die Seiten, aber nur
     * fuer den, der {@code recht} hat (wie die Theke des Ortes).
     *
     * <p>Schmiede und Rennleiter haben ihre eigenen Wege und werden nicht gemeldet; ein
     * zweites Melden desselben Menues ist ein Programmfehler (zwei Bahnen, ein Name).
     *
     * @throws IllegalArgumentException bei leerem, doppeltem oder vergebenem Menue oder
     *         leerem Recht
     */
    void melde(String menue, Ortsseite seite, String recht) {
        java.util.Objects.requireNonNull(seite, "seite");
        if (menue == null || !menue.matches("[a-z0-9-]+")
                || menue.startsWith(Figurenliste.SCHMIED)
                || menue.startsWith(Figurenliste.RENNEN)
                || Figurenliste.KEINS.equals(menue)) {
            throw new IllegalArgumentException("Ortsmenue \"" + menue
                    + "\" ist kein meldbarer Name");
        }
        if (recht == null || recht.isBlank()) {
            throw new IllegalArgumentException("Ortsmenue " + menue + " ohne Recht");
        }
        if (register.putIfAbsent(menue, new Eintrag(seite, recht)) != null) {
            throw new IllegalArgumentException("Ortsmenue " + menue + " ist schon gemeldet");
        }
    }

    /** Die gemeldeten Orte in Meldereihenfolge - fuer die Proben. */
    Map<String, Eintrag> gemeldet() {
        return java.util.Collections.unmodifiableMap(register);
    }

    /**
     * Was ein Klick auf diese Figur tut, MIT dem Register [R0]: Ein gemeldeter Ort ist ein
     * Menue fuer den, der sein Recht hat; alles andere entscheidet
     * {@link Figurenliste#antwort(Figurenliste.Figur, Rechtefrage)} wie bisher.
     */
    Figurenliste.Antwort antwort(Figurenliste.Figur figur, Rechtefrage darf) {
        Eintrag eintrag = register.get(figur.menue());
        if (eintrag == null) {
            return Figurenliste.antwort(figur, darf);
        }
        return darf != null && darf.hat(eintrag.recht()) ? Figurenliste.Antwort.MENUE
                : Figurenliste.Antwort.NICHTS;
    }

    /**
     * Die alten Orte [O2 bis J1-Rest] ins Register - IMMER, auch wenn ihr Teil fehlt: Dann
     * sagt die Seite "kommt bald" wie vor dem Register, und die Antwort bleibt MENUE.
     */
    private void meldeAlteOrte() {
        melde("spenden", (wer, figur, seite) -> orte.spenden() == null
                ? kommtBald(wer, figur) : spendenseite(wer, figur, seite),
                Figurenliste.recht("spenden"));
        melde("jagd", this::jagdseite, Figurenliste.recht("jagd"));
        melde("bankfach", (wer, figur, seite) -> orte.bankfach() == null
                ? kommtBald(wer, figur) : bankfachseite(wer, figur, seite),
                Figurenliste.recht("bankfach"));
        melde("werbung", (wer, figur, seite) -> orte.werbung() == null
                ? kommtBald(wer, figur) : werbungseite(wer, figur, seite),
                Figurenliste.recht("werbung"));
        melde("meisterbuch", (wer, figur, seite) -> orte.meisterbuch() == null
                ? kommtBald(wer, figur) : meisterbuchseite(wer, figur, seite),
                Figurenliste.recht("meisterbuch"));
        melde("rundgang", (wer, figur, seite) -> !orte.rundgang() ? kommtBald(wer, figur)
                : Figurmenue.RG_JA_NEU.equals(seite) ? Figurmenue.rundgangJa(figur.name())
                : Figurmenue.rundgang(figur.name()), Figurenliste.recht("rundgang"));
    }

    /** Ein Rechtsklick auf eine Figur. */
    void oeffne(Player wer, Figurenliste.Figur figur) {
        // Das Recht des Ortes an EINER Stelle (Figurenliste.antwort) - auch fuer jeden
        // Seitenwechsel unten [Gutachten O1].
        switch (antwort(figur, wer::hasPermission)) {
            case MENUE -> {
                if (figur.schmiedgruppe() == null) {
                    Menuetafel tafel = ortsseite(wer, figur, Figurmenue.START);
                    if (tafel != null && hand.oeffne(wer, tafel, wer.getUniqueId(),
                            figur.menue(), figur.id())) {
                        klinge(wer, klaenge.get().oeffnen());
                    }
                    return;
                }
                if (schmied == null) {
                    sende(wer, sprache.bau(MenueSatz.FIGUR_BALD, 1L,
                            Einsatz.von("name", figur.name())));
                    return;
                }
                List<Component> sperre = schmied.sperre(wer);
                if (sperre != null) {
                    klinge(wer, klaenge.get().absage());
                    sende(wer, sperre);
                    return;
                }
                Menuetafel tafel = Schmiedmenue.seite(schmied.lage(wer, figur, false),
                        Schmiedmenue.START, sprache::betrag);
                if (hand.oeffne(wer, tafel, wer.getUniqueId(), figur.menue(), figur.id())) {
                    klinge(wer, klaenge.get().oeffnen());
                }
            }
            case PLAUSCH -> {
                List<String> zeilen = figur.plausch();
                String zeile = zeilen.get(ThreadLocalRandom.current().nextInt(zeilen.size()));
                sende(wer, sprache.bau(MenueSatz.FIGUR_PLAUSCH, 1L,
                        Einsatz.von("name", figur.name()).mit("zeile", zeile)));
            }
            case BALD -> sende(wer, sprache.bau(MenueSatz.FIGUR_BALD, 1L,
                    Einsatz.von("name", figur.name())));
            default -> {
            }
        }
    }

    /**
     * Oeffnet eine bestimmte Seite eines gemeldeten Ortes ohne Klick auf die Figur
     * [09.12.2026, B5] - so oeffnet das Tuerschild {@code hs:<haus>}. Die Figur haelt das
     * Menue (Seitenwechsel ueber ihre Kennung); ihr Recht gilt wie beim Klick.
     *
     * @return ob die Seite geplant ist (nein: keine Figur oder kein Recht)
     */
    boolean oeffneSeite(Player wer, Figurenliste.Figur figur, String seite) {
        if (figur == null || figur.schmiedgruppe() != null
                || antwort(figur, wer::hasPermission) != Figurenliste.Antwort.MENUE) {
            return false;
        }
        zeige(wer, figur, seite);
        return true;
    }

    @Override
    public void zeige(Player wer, Menuehalter halter, String seite) {
        Figurenliste.Figur figur = figurVon.apply(halter.figur());
        if (figur == null || antwort(figur, wer::hasPermission)
                != Figurenliste.Antwort.MENUE
                || (figur.schmiedgruppe() != null && schmied == null)) {
            wer.closeInventory();
            return;
        }
        zeige(wer, figur, seite);
    }

    /**
     * Plant einen Seitenwechsel - hoechstens EINEN offenen je Spieler [Gutachten O1]. Die
     * Sperre faellt als ERSTES im geplanten Lauf, auch wenn der Spieler inzwischen weg ist.
     *
     * @return ob geplant wurde
     */
    boolean plane(java.util.UUID wer, Runnable was) {
        if (!ausstehend.add(wer)) {
            return false;
        }
        spaeter.in(1L, () -> {
            ausstehend.remove(wer);
            was.run();
        });
        return true;
    }

    /** Zeichnet eine Seite im naechsten Tick - nie mitten im Klickereignis. */
    private void zeige(Player wer, Figurenliste.Figur figur, String seite) {
        if (figur.schmiedgruppe() == null) {
            plane(wer.getUniqueId(), () -> {
                if (wer.isOnline()) {
                    zeigeOrt(wer, figur, seite);
                }
            });
            return;
        }
        boolean bestaetigung = seite.startsWith("ja-");
        plane(wer.getUniqueId(), () -> {
            if (!wer.isOnline()) {
                return;
            }
            List<Component> sperre = schmied.sperre(wer);
            if (sperre != null) {
                absage(wer, sperre);
                return;
            }
            if (seite.startsWith(Schmiedmenue.GRAVUR_TEXT)) {
                // Die Texteingabe ist ein Fenster und kein Inventar: erst zu, dann fragen.
                wer.closeInventory();
                String farbe = seite.substring(Schmiedmenue.GRAVUR_TEXT.length());
                spaeter.in(1L, () -> frageGravur(wer, figur, farbe));
                return;
            }
            // Eine Bestaetigungsseite MERKT das Angebot - sie ist das gebundene Angebot.
            Menuetafel tafel = tafel(wer, figur, seite);
            if (tafel != null && hand.oeffne(wer, tafel, wer.getUniqueId(), figur.menue(),
                    figur.id())) {
                Figurenliste.Klaenge k = klaenge.get();
                klinge(wer, bestaetigung ? k.bestaetigen() : k.blaettern());
            }
        });
    }

    /**
     * Die Tafel der Seite {@code seite} [O1b] - oder {@code null}, wenn der Schmied das
     * Angebot absagt; der Grund steht dann im Chat, das Menue ist zu.
     */
    private Menuetafel tafel(Player wer, Figurenliste.Figur figur, String seite) {
        boolean reparatur = Schmiedmenue.JA_REPARATUR.equals(seite)
                || Schmiedmenue.JA_ZAEHLER.equals(seite);
        Schmiedmenue.Lage lage = schmied.lage(wer, figur, reparatur);
        if (Schmiedmenue.GRAVUR_FARBE.equals(seite)) {
            return Schmiedmenue.farben(lage, schmied.farben());
        }
        if (seite.startsWith(Schmiedmenue.MUSTER)) {
            return Schmiedmenue.muster(lage, schmied.musterStand(wer), Schmiedmenue
                    .seitenNummer(seite.substring(Schmiedmenue.MUSTER.length())));
        }
        if (seite.startsWith(Schmiedmenue.MATERIAL)) {
            return Schmiedmenue.materialien(lage, seite.substring(
                    Schmiedmenue.MATERIAL.length()), schmied.materialStand(wer));
        }
        if (seite.startsWith(Schmiedmenue.JA_FREI)) {
            String muster = seite.substring(Schmiedmenue.JA_FREI.length());
            SchmiedBefehle.Zusage z = schmied.zusageFrei(wer, muster);
            return z.gut() ? Schmiedmenue.bestaetige(lage, Schmiedmenue.freiVorschau(muster,
                    schmied.vorlage(muster)), Schmiedmenue.freiBefehl(muster), z.preis(),
                    Schmiedmenue.MUSTER + "0") : abgesagt(wer, z);
        }
        if (seite.startsWith(Schmiedmenue.JA_ZIER)) {
            String[] teile = seite.substring(Schmiedmenue.JA_ZIER.length()).split(":", -1);
            if (teile.length != 2) {
                return Schmiedmenue.seite(lage, Schmiedmenue.START, sprache::betrag);
            }
            SchmiedBefehle.Zusage z = schmied.zusageZier(wer, teile[0], teile[1]);
            return z.gut() ? Schmiedmenue.bestaetige(lage, Schmiedmenue.zierVorschau(lage,
                    teile[0], teile[1]), Schmiedmenue.zierBefehl(teile[0], teile[1]),
                    z.preis(), Schmiedmenue.MATERIAL + teile[0]) : abgesagt(wer, z);
        }
        if (Schmiedmenue.JA_ZIER_WEG.equals(seite)) {
            SchmiedBefehle.Zusage z = schmied.zusageZierWeg(wer);
            return z.gut() ? Schmiedmenue.bestaetige(lage, Schmiedmenue.wegVorschau(lage,
                    false), Schmiedmenue.wegBefehl(false), z.preis(), Schmiedmenue.START)
                    : abgesagt(wer, z);
        }
        if (Schmiedmenue.WERKZEUGE.equals(seite)) {
            return Schmiedmenue.werkzeuge(lage, schmied.werkzeugStand(wer));
        }
        if (seite.startsWith(Schmiedmenue.JA_WKAUF) || seite.startsWith(Schmiedmenue.JA_WERSATZ)
                || seite.startsWith(Schmiedmenue.JA_WREP)) {
            return werkzeugSeite(wer, lage, seite);
        }
        if (Schmiedmenue.JA_GRAVUR_WEG.equals(seite)) {
            SchmiedBefehle.Zusage z = schmied.zusageGravurWeg(wer);
            return z.gut() ? Schmiedmenue.bestaetige(lage, Schmiedmenue.wegVorschau(lage,
                    true), Schmiedmenue.wegBefehl(true), z.preis(), Schmiedmenue.START)
                    : abgesagt(wer, z);
        }
        if (Wappenschild.istSeite(seite)) {
            return schmied.wappenSeite(wer, figur, lage, seite); // A18: Schildwappen
        }
        return Schmiedmenue.seite(lage, seite, sprache::betrag);
    }

    /**
     * Die Bestaetigungsseite eines Spezialwerkzeugs [J5a]: Das Angebot ist gemerkt, Ja tippt
     * {@code schmied werkzeug <tat> <art> bestaetigen}.
     */
    private Menuetafel werkzeugSeite(Player wer, Schmiedmenue.Lage lage, String seite) {
        de.freimarken.kern.Werkzeugbuch.Tat tat;
        String wort;
        String art;
        if (seite.startsWith(Schmiedmenue.JA_WKAUF)) {
            tat = de.freimarken.kern.Werkzeugbuch.Tat.KAUF;
            wort = "kaufen";
            art = seite.substring(Schmiedmenue.JA_WKAUF.length());
        } else if (seite.startsWith(Schmiedmenue.JA_WERSATZ)) {
            tat = de.freimarken.kern.Werkzeugbuch.Tat.ERSATZ;
            wort = "ersatz";
            art = seite.substring(Schmiedmenue.JA_WERSATZ.length());
        } else {
            tat = de.freimarken.kern.Werkzeugbuch.Tat.REPARATUR;
            wort = "reparieren";
            art = seite.substring(Schmiedmenue.JA_WREP.length());
        }
        Schmiedmenue.Werkzeug w = schmied.werkzeugStand(wer).stream()
                .filter(x -> x.art().equals(art)).findFirst().orElse(null);
        if (w == null) {
            return Schmiedmenue.werkzeuge(lage, schmied.werkzeugStand(wer));
        }
        SchmiedBefehle.Zusage z = schmied.zusageWerkzeug(wer, tat, art);
        return z.gut() ? Schmiedmenue.bestaetige(lage, Schmiedmenue.werkzeugVorschau(w),
                Schmiedmenue.werkzeugBefehl(wort, art), z.preis(), Schmiedmenue.WERKZEUGE)
                : abgesagt(wer, z);
    }

    /** Das Dialogfenster fuer den Gravurtext - Abbrechen fuehrt zur Farbseite zurueck. */
    private void frageGravur(Player wer, Figurenliste.Figur figur, String farbe) {
        if (eingabe == null || !wer.isOnline()) {
            return;
        }
        eingabe.frage(wer, schmied.gravurEingabe(farbe), List.of(),
                text -> zeigeGravur(wer, figur, farbe, text),
                p -> zeige(p, figur, Schmiedmenue.GRAVUR_FARBE));
    }

    /**
     * Die Bestaetigungsseite der Gravur: Der Text ist jetzt das gemerkte Angebot, Ja tippt
     * {@code schmied gravur <farbe> <text> bestaetigen} - derselbe Weg wie im Chat, und
     * {@code graviere} prueft Text, Farbe und Stueck dort noch einmal.
     */
    private void zeigeGravur(Player wer, Figurenliste.Figur figur, String farbe, String roh) {
        List<Component> sperre = schmied.sperre(wer);
        if (sperre != null) {
            absage(wer, sperre);
            return;
        }
        String text = de.freimarken.kern.Gravurbuch.genormt(roh);
        SchmiedBefehle.Zusage z = schmied.zusageGravur(wer, farbe, text);
        if (!z.gut()) {
            abgesagt(wer, z);
            return;
        }
        Schmiedmenue.Lage lage = schmied.lage(wer, figur, false);
        Menuetafel tafel = Schmiedmenue.bestaetige(lage, Schmiedmenue.gravurVorschau(lage,
                farbe, text, wer.getName()), Schmiedmenue.gravurBefehl(farbe, text), z.preis(),
                Schmiedmenue.GRAVUR_FARBE);
        if (hand.oeffne(wer, tafel, wer.getUniqueId(), figur.menue(), figur.id())) {
            klinge(wer, klaenge.get().bestaetigen());
        }
    }

    // --- Die anderen Orte [07.12.2026, O2] ------------------------------------------------

    /**
     * Die Marke einer Seite, die NACH einer Tat kommt [B23]: Die Tat hat schon geklungen
     * (erfolg oder absage), darum klingt das Zeigen nicht noch einmal - EIN Klang je Tat.
     * Die Ortsseite setzt sie vor den Seitennamen und liest den Namen mit ihr.
     */
    static final String NACH_TAT = "nach-tat:";

    /**
     * Zeigt eine Seite eines Ortes - mit dem Seitenklang aus {@link #seitenklang}
     * (blaettern, Bestaetigung, oder keiner nach einer Tat).
     */
    private void zeigeOrt(Player wer, Figurenliste.Figur figur, String seite) {
        Menuetafel tafel = ortsseite(wer, figur, seite);
        if (tafel != null && hand.oeffne(wer, tafel, wer.getUniqueId(), figur.menue(),
                figur.id())) {
            klinge(wer, seitenklang(klaenge.get(), seite));
        }
    }

    /** Der Klang beim Zeigen einer Ortsseite [B23] - {@code null} (still) nach einer Tat. */
    static String seitenklang(Figurenliste.Klaenge k, String seite) {
        if (seite.startsWith(NACH_TAT)) {
            return null;
        }
        return seite.startsWith("ja-") ? k.bestaetigen() : k.blaettern();
    }

    /**
     * Die Seite eines Ortes - oder {@code null}, wenn die Seite selbst gehandelt hat (Jagd
     * begonnen, Dialog offen, Absage im Chat). Datenbankfehler: Satz statt Ausnahme.
     */
    private Menuetafel ortsseite(Player wer, Figurenliste.Figur figur, String seite) {
        try {
            String m = figur.menue();
            if (m.startsWith(Figurenliste.RENNEN) && orte.rennen() != null) {
                return rennseite(wer, figur, seite);
            }
            Eintrag eintrag = register.get(m);
            if (eintrag != null) {
                return eintrag.seite().seite(wer, figur, seite);
            }
            bald(wer, figur);
            return null;
        } catch (RuntimeException fehler) {
            if (orte.protokoll() != null) {
                orte.protokoll().warning("Ortsmenue " + figur.menue() + " fuer "
                        + wer.getName() + " nicht lesbar: " + fehler.getClass().getSimpleName());
            }
            absage(wer, sprache.bau(MenueSatz.FG_GESTOERT, 1L, Einsatz.keine()));
            return null;
        }
    }

    private void bald(Player wer, Figurenliste.Figur figur) {
        wer.closeInventory();
        sende(wer, sprache.bau(MenueSatz.FIGUR_BALD, 1L, Einsatz.von("name", figur.name())));
    }

    /** "Kommt bald" als Seite eines gemeldeten Ortes, dessen Teil fehlt [R0]. */
    private Menuetafel kommtBald(Player wer, Figurenliste.Figur figur) {
        bald(wer, figur);
        return null;
    }

    /** Die Seite des Jagdmeisters [O2] - der Startknopf beginnt die Jagd und schliesst. */
    private Menuetafel jagdseite(Player wer, Figurenliste.Figur figur, String seite) {
        if (orte.jagd() == null) {
            return kommtBald(wer, figur);
        }
        if (Figurmenue.JAGD_START.equals(seite)) {
            wer.closeInventory();
            klinge(wer, klaenge.get().erfolg());
            sende(wer, orte.jagd().starte(wer));
            return null;
        }
        return Figurmenue.jagd(orte.jagd().lage(wer, figur.name()));
    }

    private Menuetafel spendenseite(Player wer, Figurenliste.Figur figur, String seite) {
        SpendenBefehle sp = orte.spenden();
        // Die Gedenktafeln [D12]: eigene Seiten, die Startseite mit ihren Knoepfen.
        Gedenkseiten gd = gedenken;
        if (gd != null && seite.startsWith(Gedenkseiten.VORSILBE)) {
            return gd.seite(wer, figur, seite, () -> mitGedenken(wer,
                    Figurmenue.spenden(sp.lage(wer, figur.name()))));
        }
        if (seite.startsWith(Figurmenue.SP_EIGEN)) {
            String p = seite.substring(Figurmenue.SP_EIGEN.length());
            Figurmenue.Projekt projekt = sp.projekt(wer, p).orElse(null);
            if (projekt == null || eingabe == null) {
                return Figurmenue.spenden(sp.lage(wer, figur.name()));
            }
            // Die Texteingabe ist ein Fenster und kein Inventar: erst zu, dann fragen. Die
            // Zahl geht als Seitenname weiter - derselbe Weg wie ein Betragsknopf.
            wer.closeInventory();
            spaeter.in(1L, () -> {
                if (wer.isOnline()) {
                    eingabe.frage(wer, sp.betragEingabe(projekt.name()), List.of(),
                            text -> zeige(wer, figur, Figurmenue.SP_JA + p + ":"
                                    + SpendenBefehle.zahl(Texteingabe.genormt(text))),
                            pl -> zeige(pl, figur, Figurmenue.SP_PROJEKT + p));
                }
            });
            return null;
        }
        Figurmenue.Spendenlage lage = sp.lage(wer, figur.name());
        if (seite.startsWith(Figurmenue.SP_PROJEKT)) {
            String p = seite.substring(Figurmenue.SP_PROJEKT.length());
            Figurmenue.Projekt projekt = sp.projekt(wer, p).orElse(null);
            return projekt == null ? Figurmenue.spenden(lage) : Figurmenue.projekt(lage,
                    projekt, sp.betraege(orte.knoepfe().get()), sp.spender(p));
        }
        if (seite.startsWith(Figurmenue.SP_JA)) {
            String[] t = seite.substring(Figurmenue.SP_JA.length()).split(":", -1);
            long betrag = t.length == 2 ? SpendenBefehle.zahl(t[1]) : -1L;
            Figurmenue.Projekt projekt = t.length == 2 ? sp.projekt(wer, t[0]).orElse(null)
                    : null;
            if (projekt == null || betrag <= 0L) {
                return Figurmenue.spenden(lage);
            }
            // Die Bestaetigungsseite IST das gebundene Angebot: gemerkt beim Zeichnen.
            List<Component> nein = sp.merke(wer, betrag, projekt.schluessel());
            if (!nein.isEmpty()) {
                absage(wer, nein);
                return null;
            }
            return Figurmenue.spendeJa(lage, projekt, betrag, sprache.betrag(betrag),
                    sp.brauchtBestaetigung(betrag));
        }
        return mitGedenken(wer, Figurmenue.spenden(lage));
    }

    /** Die Startseite des Spendenverwalters mit den Gedenk-Knoepfen [D12], wenn es sie gibt. */
    private Menuetafel mitGedenken(Player wer, Menuetafel start) {
        Gedenkseiten gd = gedenken;
        if (gd == null) {
            return start;
        }
        List<Menuetafel.Eintrag> e = new java.util.ArrayList<>(start.eintraege());
        e.addAll(gd.knoepfe(wer.hasPermission(Gedenkseiten.RECHT)));
        return new Menuetafel(start.titel(), start.zeilen(), e, start.titelwerte());
    }

    /**
     * Der Kaemmerer [07.12.2026, C3]. Eine Bestaetigungsseite fragt das Buch VOR dem Zeichnen
     * - eine Absage steht im Chat, das Menue ist zu. Das Mieten merkt dabei den Preis.
     */
    private Menuetafel bankfachseite(Player wer, Figurenliste.Figur figur, String seite) {
        BankfachBefehle bf = orte.bankfach();
        Figurmenue.Kammerlage lage = bf.lage(wer, figur.name());
        // Die Hausschuld [B6]: dieselbe Naht wie das Tuerschild (Hausseiten.zahleSchuld).
        Hausseiten hs = hausschuld;
        Menuetafel.Eintrag hausknopf = hs == null ? null
                : hs.kaemmererKnopf(wer, Figurmenue.KF_HAUSSCHULD);
        if (hs != null && (Hausseiten.KF_JA_ZAHLEN.equals(seite)
                || seite.startsWith(Hausseiten.KF_TU_ZAHLEN))) {
            return hs.kaemmererSeite(wer, figur, seite,
                    () -> Figurmenue.kaemmerer(lage, null));
        }
        if (seite.startsWith(Figurmenue.KF_JA_MIETEN)) {
            String groesse = seite.substring(Figurmenue.KF_JA_MIETEN.length());
            List<Component> nein = bf.frageMieten(wer, groesse);
            if (!nein.isEmpty()) {
                absage(wer, nein);
                return null;
            }
            return Figurmenue.mietenJa(lage, groesse);
        }
        if (Figurmenue.KF_ABHOLEN.equals(seite)) {
            // Bankfach-Ware gibt NUR der Kaemmerer heraus [08.12.2026, E1] - dieselbe
            // Reichweite wie das Fachfenster, sonst waere es ein /laden abholfach.
            org.bukkit.World welt = weltVon.apply(figur.welt());
            org.bukkit.Location ort = welt == null ? null : new org.bukkit.Location(welt,
                    figur.x() + 0.5, figur.y(), figur.z() + 0.5);
            if (ort == null || !Bankfachfenster.nahGenug(wer.getLocation(), ort)) {
                absage(wer, sprache.bau(MarkSatz.BANKFACH_FENSTER_FERN, 1L, Einsatz.keine()));
                return null;
            }
            absage(wer, bf.holeAb(wer));
            return Figurmenue.kaemmerer(lage, hausknopf);
        }
        if (seite.startsWith(Figurmenue.KF_JA_KUENDIGEN)) {
            int nr = nummer(seite.substring(Figurmenue.KF_JA_KUENDIGEN.length()));
            List<Component> nein = nr < 1 ? List.of() : bf.frageKuendigen(wer, nr);
            if (!nein.isEmpty()) {
                absage(wer, nein);
                return null;
            }
            return Figurmenue.kuendigenJa(lage, nr);
        }
        if (seite.startsWith(Figurmenue.KF_OEFFNEN)) {
            // Das Fenster [J5]: nur bei der Figur, nur das eigene Fach, nicht gesperrt.
            int nr = nummer(seite.substring(Figurmenue.KF_OEFFNEN.length()));
            if (orte.fenster() == null || nr < 1) {
                return Figurmenue.kaemmerer(lage, hausknopf);
            }
            org.bukkit.World welt = weltVon.apply(figur.welt());
            org.bukkit.Location ort = welt == null ? null : new org.bukkit.Location(welt,
                    figur.x() + 0.5, figur.y(), figur.z() + 0.5);
            wer.closeInventory();
            List<Component> nein = orte.fenster().oeffne(wer, nr, ort);
            if (!nein.isEmpty()) {
                absage(wer, nein);
            }
            return null;
        }
        if (seite.startsWith(Figurmenue.KF_FACH)) {
            return Figurmenue.fach(lage, nummer(seite.substring(Figurmenue.KF_FACH.length())));
        }
        return Figurmenue.kaemmerer(lage, hausknopf);
    }

    /**
     * Der Marktvogt [07.12.2026, C4]. Eine Bestaetigungsseite fragt das Buch VOR dem Zeichnen
     * und merkt das Angebot - eine Absage steht im Chat, das Menue ist zu. Der Aushangtext
     * kommt aus dem Dialog und geht nie durch einen Seitennamen.
     */
    private Menuetafel werbungseite(Player wer, Figurenliste.Figur figur, String seite) {
        WerbungBefehle wb = orte.werbung();
        Werbemenue.Lage lage = wb.lage(wer, figur.name());
        de.freimarken.kern.Werbewerte w = wb.buch().werte();
        if (Werbemenue.SHOPS.equals(seite)) {
            return Werbemenue.shops(lage);
        }
        if (seite.startsWith(Werbemenue.TAGE)) {
            return Werbemenue.tage(lage, nummer(seite.substring(Werbemenue.TAGE.length())),
                    w.marktJeTag(), wb::betrag);
        }
        if (Werbemenue.WOCHEN.equals(seite)) {
            return Werbemenue.wochen(lage, w.aushangJeWoche(), wb::betrag, Werbemenue.TEXT);
        }
        if (seite.startsWith(Werbemenue.VERL)) {
            String rest = seite.substring(Werbemenue.VERL.length());
            if (rest.contains(":")) {
                long[] z = Werbemenue.zahlen(rest);
                if (z == null) {
                    return Werbemenue.start(lage);
                }
                List<Component> nein = wb.frageVerlaengern(wer, z[0], (int) z[1]);
                if (!nein.isEmpty()) {
                    absage(wer, nein);
                    return null;
                }
                return Werbemenue.verlJa(lage, z[0], (int) z[1],
                        wb.betrag(wb.gemerkt(wer.getUniqueId()).preis()));
            }
            return Werbemenue.wochen(lage, w.aushangJeWoche(), wb::betrag,
                    Werbemenue.VERL + nummer(rest) + ":");
        }
        if (seite.startsWith(Werbemenue.TEXT)) {
            int wochen = nummer(seite.substring(Werbemenue.TEXT.length()));
            if (wochen < 1 || eingabe == null) {
                return Werbemenue.start(lage);
            }
            // Die Texteingabe ist ein Fenster und kein Inventar: erst zu, dann fragen.
            wer.closeInventory();
            spaeter.in(1L, () -> {
                if (wer.isOnline()) {
                    eingabe.frage(wer, wb.aushangEingabe(), List.of(),
                            text -> zeigeAushangJa(wer, figur, wochen, text),
                            pl -> zeige(pl, figur, Werbemenue.WOCHEN));
                }
            });
            return null;
        }
        if (seite.startsWith(Werbemenue.JA_MARKT)) {
            long[] z = Werbemenue.zahlen(seite.substring(Werbemenue.JA_MARKT.length()));
            if (z == null) {
                return Werbemenue.start(lage);
            }
            List<Component> nein = wb.frageMarkt(wer, (int) z[0], (int) z[1]);
            if (!nein.isEmpty()) {
                absage(wer, nein);
                return null;
            }
            return Werbemenue.marktJa(lage, (int) z[0], (int) z[1],
                    wb.betrag(wb.gemerkt(wer.getUniqueId()).preis()));
        }
        if (Werbemenue.TEAM.equals(seite) && lage.verwalter()) {
            return Werbemenue.team(lage);
        }
        if (seite.startsWith(Werbemenue.JA_ENTFERNEN)) {
            return Werbemenue.entfernenJa(lage, nummer(seite.substring(
                    Werbemenue.JA_ENTFERNEN.length())));
        }
        return Werbemenue.start(lage);
    }

    /** Die Bestaetigungsseite einer Aushangzeile - gezeichnet nach dem Dialog. */
    private void zeigeAushangJa(Player wer, Figurenliste.Figur figur, int wochen, String roh) {
        WerbungBefehle wb = orte.werbung();
        try {
            String text = de.freimarken.kern.Werbebuch.genormt(roh);
            List<Component> nein = wb.frageAushang(wer, wochen, text);
            if (!nein.isEmpty()) {
                absage(wer, nein);
                return;
            }
            Menuetafel tafel = Werbemenue.aushangJa(wb.lage(wer, figur.name()), wochen, text,
                    wb.betrag(wb.gemerkt(wer.getUniqueId()).preis()));
            if (hand.oeffne(wer, tafel, wer.getUniqueId(), figur.menue(), figur.id())) {
                klinge(wer, klaenge.get().bestaetigen());
            }
        } catch (RuntimeException fehler) {
            if (orte.protokoll() != null) {
                orte.protokoll().warning("Ortsmenue werbung fuer " + wer.getName()
                        + " nicht lesbar: " + fehler.getClass().getSimpleName());
            }
            absage(wer, sprache.bau(MenueSatz.FG_GESTOERT, 1L, Einsatz.keine()));
        }
    }

    /**
     * Der Zunftmeister [08.12.2026, J1-Rest]. Die Bestaetigungsseite fragt das Buch VOR dem
     * Zeichnen und MERKT das Angebot - eine Absage steht im Chat, das Menue ist zu. Ja tippt
     * {@code beruf stufe kaufen <beruf> bestaetigen}: genau eine Buchung, derselbe Weg wie
     * im Chat.
     */
    private Menuetafel meisterbuchseite(Player wer, Figurenliste.Figur figur, String seite) {
        BerufeBefehle bb = orte.meisterbuch();
        Figurmenue.Meisterlage lage = bb.meisterlage(wer.getUniqueId(), figur.name());
        if (lage == null) {
            bald(wer, figur);
            return null;
        }
        if (seite.startsWith(Figurmenue.MB_JA)) {
            String beruf = seite.substring(Figurmenue.MB_JA.length());
            List<Component> nein = bb.frageStufe(wer.getUniqueId(), beruf);
            if (!nein.isEmpty()) {
                absage(wer, nein);
                return null;
            }
            return Figurmenue.stufeJa(lage, beruf);
        }
        if (seite.startsWith(Figurmenue.MB_BERUF)) {
            return Figurmenue.berufseite(lage, seite.substring(Figurmenue.MB_BERUF.length()));
        }
        return Figurmenue.meisterbuch(lage);
    }

    /** Eine Fachnummer aus dem Seitennamen - -1, wenn keine. */
    static int nummer(String text) {
        if (!text.matches("[1-9][0-9]{0,5}")) {
            return -1;
        }
        return Integer.parseInt(text);
    }

    private Menuetafel rennseite(Player wer, Figurenliste.Figur figur, String seite) {
        String strecke = figur.menue().substring(Figurenliste.RENNEN.length());
        Figurmenue.Rennlage lage = orte.rennen().lage(wer, figur.name(), strecke);
        if (lage == null) {
            bald(wer, figur);
            return null;
        }
        boolean training = Figurmenue.RN_JA_TRAINING.equals(seite);
        if (training || Figurmenue.RN_JA_WERTUNG.equals(seite)) {
            // Die Figur steht ausserhalb der Startbox: erst an den Start, dann fragen.
            List<Component> nein = orte.rennen().anDenStart(wer, strecke);
            if (!nein.isEmpty()) {
                absage(wer, nein);
                return null;
            }
            return training ? Figurmenue.trainingJa(lage) : Figurmenue.wertungJa(lage);
        }
        return Figurmenue.rennen(lage);
    }

    private Menuetafel abgesagt(Player wer, SchmiedBefehle.Zusage z) {
        absage(wer, z.absage());
        return null;
    }

    private void absage(Player wer, List<Component> zeilen) {
        wer.closeInventory();
        klinge(wer, klaenge.get().absage());
        sende(wer, zeilen);
    }

    @Override
    public void schlageVor(Player wer, String befehl) {
        wer.sendMessage(sprache.eineZeile(MenueSatz.ORT_VORSCHLAG,
                Einsatz.von("befehl", befehl))
                .clickEvent(ClickEvent.suggestCommand("/" + befehl + " ")));
    }

    // RUNDE 49 [13.12.2026, N49]: die Seiten-Methoden, je Bahn UEBER ihrem Anker.
    // BAHN-F-R49: Drachenwaerter-Seite - Methoden direkt UEBER dieser Zeile
    //
    // Bahn G: die Ueberfall-Seite (Ueberfallseite baut die Tafel).
    //
    // BAHN-G-R49: Ueberfall-Seite - Methoden direkt UEBER dieser Zeile

    /** Spielt einen Klang nur fuer diesen Spieler - leer oder unbekannt: still. */
    static void klinge(Player wer, String schluessel) {
        if (schluessel == null || schluessel.isBlank()) {
            return;
        }
        try {
            wer.playSound(Sound.sound(Key.key(schluessel), Sound.Source.MASTER, 1.0F, 1.0F));
        } catch (RuntimeException ungueltig) {
            // Key.key wirft fuer eine falsche Form - der Leser hat sie schon abgewiesen.
        }
    }

    /** Die EINE Sendestelle fuer Saetze dieser Klasse. */
    private static void sende(Player an, List<Component> zeilen) {
        zeilen.forEach(an::sendMessage);
    }
}
