package de.freimarken.paper;

import de.freimarken.kern.Abholablage;
import de.freimarken.kern.Abholgut;
import de.freimarken.kern.Auftrag;
import de.freimarken.kern.Auftragsbuch;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.LongFunction;
import java.util.function.Supplier;

/**
 * Das Auftragsbrett am Kontorschreiber [09.12.2026, E8, A9] - die Ortsseite des Menues
 * {@code auftragsbrett}. Die Liste der offenen Auftraege (eigene markiert), ein fremder
 * Auftrag zum Liefern, ein eigener zum Zurueckziehen, und das Einstellen ueber
 * Eingabefenster (Ware, Menge, Belohnung, wahlweise ein Text) mit Ja-Seite.
 *
 * <p><b>Liefern: WARE ZUERST</b> (teil56 1.f). Die Ware verlaesst den Rucksack, BEVOR das
 * Buch bucht; eine Absage gibt genau die genommenen Stapel zurueck (was nicht passt, ins
 * Abholfach des Lieferers). Nach einem ungewissen Zug liest das Menue den Auftrag FRISCH:
 * ist {@code geliefert} gestiegen, ging die Buchung durch und die Ware geht zum Geber,
 * sonst zurueck - der Satz sagt in beiden Faellen "vielleicht gebucht".
 *
 * <p><b>Die Ware</b> vergleicht die Naht mit {@code isSimilar} gegen das Muster des Auftrags
 * (nie Leihgaben, nie gebundene Spezialwerkzeuge); dem Buch geht das Muster des Auftrags
 * selbst zu, nie ein frisch gebauter Text (Shopware: der Datenfixer aendert die Bytes).
 *
 * <p><b>Einstellen</b> bucht auf der Ja-Seite (Muster Wappenmenue). Ihr Name traegt den
 * gezeigten Preis; weicht er vom neu gerechneten ab, kommt eine neue Ja-Seite und nichts
 * ist gebucht. Der Entwurf wird VOR dem Buchen entnommen - ein Doppelklick findet keinen
 * mehr; eine Absage ohne Buchung legt ihn zurueck.
 */
final class Auftragmenue {

    static final String START = Figurmenue.START;
    /** Eine Seite der Liste: {@code al:<seite>}. */
    static final String LISTE = "al:";
    /** Ein fremder Auftrag: {@code aa:<nr>}. */
    static final String AUFTRAG = "aa:";
    /** Liefern: {@code ad:<nr>}. */
    static final String LIEFERN = "ad:";
    /** Die Ja-Seite des Zurueckziehens: {@code az:<nr>}. */
    static final String ZURUECKZIEHEN = "az:";
    /** Ja zum Zurueckziehen: {@code ay:<nr>}. */
    static final String ZURUECKZIEHEN_JA = "ay:";
    /** Einstellen beginnen - die Naht fragt Ware, Menge und Belohnung. */
    static final String EINSTELLEN = "ae";
    /** Die Ja-Seite des Einstellens (der Entwurf steht im Merker). */
    static final String BESTAETIGEN = "ab";
    /** Den Text des Entwurfs eingeben - die Naht fragt. */
    static final String TEXT = "at";
    /** Ja zum Einstellen: {@code aj:<preis>}. */
    static final String EINSTELLEN_JA = "aj:";
    /** Die Herkunft der Ware im Abholfach - nie "Bankfach ...", sonst saehe /laden sie nicht. */
    static final String HERKUNFT = "auftrag:";
    /** Auftraege je Seite der Liste. */
    static final int JE_SEITE = 27;
    private static final String ZAHL = "[0-9]{1,18}";

    /** Ein Satz in den Chat des Spielers. */
    @FunctionalInterface
    interface Sager {
        void sag(Satz satz, Einsatz werte);
    }

    /**
     * Ein Satz an einen anderen Spieler - nur, wenn er da ist. {@code true} heisst gesendet;
     * erst dann darf die Marke "ungelesen" weg [A10].
     */
    @FunctionalInterface
    interface Bote {
        boolean an(UUID wer, Satz satz, Einsatz werte);
    }

    /** Ab so vielen wartenden Auftraegen eine Sammelzeile statt je einer [A10]. */
    static final int SAMMEL_AB = 4;

    /** Was genommen wurde: die Stueckzahl und die Stapel, genau wie sie im Rucksack lagen. */
    record Ware(int stueck, List<Abholgut> stapel) {
    }

    /** Der Rucksack des Spielers - die Bukkit-Naht. */
    interface Rucksack {
        /** Nimmt bis zu {@code hoechstens} Stuecke, die dem Muster gleichen. */
        Ware nimm(String muster, int hoechstens);

        /** Legt Stapel zurueck; gibt zurueck, was nicht passte. */
        List<Abholgut> gib(List<Abholgut> stapel);
    }

    /** Wie eine Ware im Menue erscheint: Kurzname und Gegenstand. */
    record Bild(String name, String ding) {
    }

    /** Der Entwurf eines Auftrags - bis zur Ja-Seite; menge/belohnung 0 = noch nicht gefragt. */
    record Entwurf(String muster, int menge, long belohnung, String text) {
    }

    private final Auftragsbuch buch;
    private final Abholablage abholfach;
    private final Supplier<Instant> uhr;
    private final LongFunction<String> mark;
    private final Function<String, Bild> bild;
    private final Bote bote;
    private final Consumer<String> klage;
    private final Map<UUID, Entwurf> entwuerfe = new ConcurrentHashMap<>();

    /**
     * @param mark  ein Betrag in Mark als Text ({@code sprache::betrag})
     * @param bild  Kurzname und Gegenstand zu einem Muster
     * @param klage eine Zeile ins Protokoll (Stoerung, ungewisse Buchung, verlorene Ware)
     */
    Auftragmenue(Auftragsbuch buch, Abholablage abholfach, Supplier<Instant> uhr,
                 LongFunction<String> mark, Function<String, Bild> bild, Bote bote,
                 Consumer<String> klage) {
        this.buch = java.util.Objects.requireNonNull(buch, "buch");
        this.abholfach = java.util.Objects.requireNonNull(abholfach, "abholfach");
        this.uhr = java.util.Objects.requireNonNull(uhr, "uhr");
        this.mark = java.util.Objects.requireNonNull(mark, "mark");
        this.bild = java.util.Objects.requireNonNull(bild, "bild");
        this.bote = java.util.Objects.requireNonNull(bote, "bote");
        this.klage = java.util.Objects.requireNonNull(klage, "klage");
    }

    // --- Die Bukkit-Naht ------------------------------------------------------------------

    /**
     * Spieler, Figur und Welt zu Naehe, Rucksack und Chat. {@link #EINSTELLEN} und
     * {@link #TEXT} schliessen das Inventar und fragen im naechsten Tick per Fenster.
     */
    Ortsmenues.Ortsseite alsOrtsseite(Function<String, org.bukkit.World> weltVon,
                                      Sprache sprache, Dialogeingabe fenster,
                                      Spaeter spaeter, Stallmenue.Seitenoeffner oeffner) {
        return (wer, figur, seite) -> {
            UUID kennung = wer.getUniqueId();
            Sager sag = (satz, einsatz) -> sprache.bau(satz, 1L, einsatz)
                    .forEach(wer::sendMessage);
            if (EINSTELLEN.equals(seite) && einstellbar()) {
                org.bukkit.inventory.ItemStack hand = wer.getInventory().getItemInMainHand();
                boolean leer = hand == null || hand.getType().isAir();
                if (!leer && !nehmbar(hand)) {
                    sag.sag(AuftragSatz.WARE_GESPERRT, Einsatz.keine());
                    return null;
                }
                Optional<String> ausHand = leer ? Optional.empty()
                        : Optional.of(Ladenware.alsText(hand.asOne()));
                wer.closeInventory();
                spaeter.in(1L, () -> {
                    if (!wer.isOnline()) {
                        return;
                    }
                    Runnable belohnung = () -> fenster.frage(wer, belohnungseingabe(),
                            List.of(), text -> {
                                if (belohnungGesetzt(kennung, text, sag)) {
                                    oeffner.oeffne(wer, figur, BESTAETIGEN);
                                }
                            }, p -> oeffner.oeffne(p, figur, START));
                    Runnable menge = () -> fenster.frage(wer, mengeneingabe(kennung),
                            List.of(), text -> {
                                if (mengeGesetzt(kennung, text, sag)) {
                                    spaeter.in(1L, belohnung);
                                }
                            }, p -> oeffner.oeffne(p, figur, START));
                    if (ausHand.isPresent()) {
                        wareGewaehlt(kennung, ausHand, sag);
                        menge.run();
                        return;
                    }
                    fenster.frage(wer, wareneingabe(), List.of(), text -> {
                        if (wareGewaehlt(kennung, materialMuster(text), sag)) {
                            spaeter.in(1L, menge);
                        }
                    }, p -> oeffner.oeffne(p, figur, START));
                });
                return null;
            }
            if (TEXT.equals(seite) && entwuerfe.containsKey(kennung)) {
                wer.closeInventory();
                spaeter.in(1L, () -> {
                    if (wer.isOnline()) {
                        fenster.frage(wer, texteingabe(), List.of(), text -> {
                            textGesetzt(kennung, text);
                            oeffner.oeffne(wer, figur, BESTAETIGEN);
                        }, p -> oeffner.oeffne(p, figur, BESTAETIGEN));
                    }
                });
                return null;
            }
            return seite(kennung, figur.name(), seite,
                    () -> Bankfachfenster.nahGenug(wer.getLocation(), new org.bukkit.Location(
                            weltVon.apply(figur.welt()), figur.x() + 0.5, figur.y(),
                            figur.z() + 0.5)), rucksack(wer), sag);
        };
    }

    /**
     * Ob das Brett neue Auftraege annimmt ({@code auftraege.an}) - die EINE Frage fuer den
     * Knopf in der Liste und den Klick darauf [A10]. Liefern, Zurueckziehen und Ablauf fragen
     * sie nie; der Riegel beim Buchen steht im Auftragsbuch.
     */
    boolean einstellbar() {
        return buch.werte().an();
    }

    /**
     * Ob ein Stapel als Ware taugt - als Muster UND beim Liefern: nie eine Leihgabe, nie ein
     * gebundenes Spezialwerkzeug. Die eine Stelle dafuer.
     */
    static boolean nehmbar(org.bukkit.inventory.ItemStack stapel) {
        return stapel != null && !stapel.isEmpty() && !Leihgaben.istLeihgabe(stapel)
                && !Werkzeugschutz.ist(stapel);
    }

    /** Ein schlichtes Material als Muster (ohne Meta) - leer, wenn es kein Gegenstand ist. */
    static Optional<String> materialMuster(String name) {
        org.bukkit.Material m = name == null ? null : org.bukkit.Material.matchMaterial(name);
        if (m == null || m.isAir() || !m.isItem()) {
            return Optional.empty();
        }
        return Optional.of(Ladenware.alsText(new org.bukkit.inventory.ItemStack(m)));
    }

    /** Kurzname und Gegenstand eines Musters - fuer die Seiten. */
    static Bild bildVon(String muster) {
        org.bukkit.inventory.ItemStack s = Ladenware.ausText(muster);
        if (s == null) {
            return new Bild("?", "barrier");
        }
        return new Bild(Shopware.kurzname(s), s.getType().getKey().getKey());
    }

    /** Der Rucksack eines Spielers: nehmen nach isSimilar, zuruecklegen mit addItem. */
    static Rucksack rucksack(org.bukkit.entity.Player wer) {
        return new Rucksack() {
            @Override
            public Ware nimm(String muster, int hoechstens) {
                org.bukkit.inventory.ItemStack vorbild = Ladenware.ausText(muster);
                if (vorbild == null || hoechstens < 1) {
                    return new Ware(0, List.of());
                }
                org.bukkit.inventory.ItemStack[] inhalt =
                        wer.getInventory().getStorageContents();
                List<Abholgut> genommen = new ArrayList<>();
                int rest = hoechstens;
                for (int i = 0; i < inhalt.length && rest > 0; i++) {
                    org.bukkit.inventory.ItemStack s = inhalt[i];
                    if (!nehmbar(s) || !vorbild.isSimilar(s)) {
                        continue;
                    }
                    int n = Math.min(rest, s.getAmount());
                    // Die Gestalt VOR dem Nehmen merken (Lehre vorlage-vor-dem-nehmen).
                    org.bukkit.inventory.ItemStack teil = s.clone();
                    teil.setAmount(n);
                    genommen.add(new Abholgut(Ladenware.beschriftung(teil),
                            Ladenware.alsText(teil)));
                    if (n == s.getAmount()) {
                        inhalt[i] = null;
                    } else {
                        s.setAmount(s.getAmount() - n);
                    }
                    rest -= n;
                }
                wer.getInventory().setStorageContents(inhalt);
                return new Ware(hoechstens - rest, genommen);
            }

            @Override
            public List<Abholgut> gib(List<Abholgut> stapel) {
                List<Abholgut> uebrig = new ArrayList<>();
                for (Abholgut g : stapel) {
                    org.bukkit.inventory.ItemStack s = Ladenware.ausText(g.inhalt());
                    if (s == null) {
                        uebrig.add(g);
                        continue;
                    }
                    for (org.bukkit.inventory.ItemStack r : wer.getInventory().addItem(s)
                            .values()) {
                        uebrig.add(new Abholgut(Ladenware.beschriftung(r),
                                Ladenware.alsText(r)));
                    }
                }
                return uebrig;
            }
        };
    }

    // --- Die Eingabefenster ---------------------------------------------------------------

    static Texteingabe wareneingabe() {
        return new Texteingabe(AuftragSatz.EINGABE_TITEL, AuftragSatz.EINGABE_WARE,
                Einsatz.keine(), 64, text -> text.matches("[A-Za-z0-9_:]+"), "");
    }

    private Texteingabe mengeneingabe(UUID wer) {
        Entwurf e = entwuerfe.get(wer);
        String ware = e == null ? "?" : bild.apply(e.muster()).name();
        return new Texteingabe(AuftragSatz.EINGABE_TITEL, AuftragSatz.EINGABE_MENGE,
                Einsatz.von("ware", ware), 6, text -> text.matches("[0-9]{1,6}"), "");
    }

    private Texteingabe belohnungseingabe() {
        return new Texteingabe(AuftragSatz.EINGABE_TITEL, AuftragSatz.EINGABE_BELOHNUNG,
                Einsatz.von("mindestens", mark.apply(buch.werte().belohnungMindestens())), 12,
                text -> text.matches("[0-9]{1,12}"), "");
    }

    static Texteingabe texteingabe() {
        return new Texteingabe(AuftragSatz.EINGABE_TITEL, AuftragSatz.EINGABE_TEXT,
                Einsatz.von("laenge", Auftragsbuch.TEXT_HOECHSTENS),
                Auftragsbuch.TEXT_HOECHSTENS,
                text -> text.codePoints().noneMatch(c -> c < 32 || c == 0xA7), "");
    }

    // --- Der Entwurf (ohne Bukkit) --------------------------------------------------------

    /** Die Ware ist gewaehlt (Hand oder Fenster) - leer: Satz, kein Entwurf, nichts gebucht. */
    boolean wareGewaehlt(UUID wer, Optional<String> muster, Sager sag) {
        if (muster.isEmpty()) {
            sag.sag(AuftragSatz.MATERIAL_UNBEKANNT, Einsatz.keine());
            return false;
        }
        entwuerfe.put(wer, new Entwurf(muster.get(), 0, 0L, ""));
        return true;
    }

    /** Die Menge aus dem Fenster: nur Ziffern (parseInt naehme ein Vorzeichen), ab 1. */
    boolean mengeGesetzt(UUID wer, String text, Sager sag) {
        Entwurf e = entwuerfe.get(wer);
        if (e == null) {
            sag.sag(AuftragSatz.KEIN_ENTWURF, Einsatz.keine());
            return false;
        }
        if (text == null || !text.matches("[0-9]{1,6}") || Integer.parseInt(text) < 1) {
            sag.sag(AuftragSatz.UNGUELTIG, Einsatz.keine());
            return false;
        }
        entwuerfe.put(wer, new Entwurf(e.muster(), Integer.parseInt(text), 0L, e.text()));
        return true;
    }

    /** Die Belohnung aus dem Fenster: nur Ziffern, nie unter belohnung-mindestens. */
    boolean belohnungGesetzt(UUID wer, String text, Sager sag) {
        Entwurf e = entwuerfe.get(wer);
        if (e == null || e.menge() < 1) {
            sag.sag(AuftragSatz.KEIN_ENTWURF, Einsatz.keine());
            return false;
        }
        if (text == null || !text.matches("[0-9]{1,12}")) {
            sag.sag(AuftragSatz.UNGUELTIG, Einsatz.keine());
            return false;
        }
        long belohnung = Long.parseLong(text);
        long mindestens = buch.werte().belohnungMindestens();
        if (belohnung < mindestens) {
            sag.sag(AuftragSatz.ZU_KLEIN, Einsatz.von("mindestens", mark.apply(mindestens)));
            return false;
        }
        entwuerfe.put(wer, new Entwurf(e.muster(), e.menge(), belohnung, e.text()));
        return true;
    }

    /** Der Text des Entwurfs (wahlweise). */
    void textGesetzt(UUID wer, String text) {
        entwuerfe.computeIfPresent(wer, (k, e) -> new Entwurf(e.muster(), e.menge(),
                e.belohnung(), text == null ? "" : text));
    }

    /** Der Entwurf - fuer die Proben. */
    Optional<Entwurf> entwurf(UUID wer) {
        return Optional.ofNullable(entwuerfe.get(wer));
    }

    /** Beim Verlassen [A11, last-4]: der halbe Entwurf faellt weg, die Liste waechst nicht. */
    void vergiss(UUID wer) {
        entwuerfe.remove(wer);
    }

    // --- Die Seiten -----------------------------------------------------------------------

    /**
     * Eine Seite fuer diesen Spieler - oder {@code null}, wenn eine Absage im Chat steht.
     * Ein unbekannter oder kaputter Seitenname zeichnet die Liste.
     */
    Menuetafel seite(UUID wer, String figur, String seite, BooleanSupplier nah,
                     Rucksack rucksack, Sager sag) {
        String s = seite == null ? START : seite;
        if (EINSTELLEN.equals(s) && !einstellbar()) {
            // Ein Klick aus einem Fenster von vor dem Neuladen: geschlossen, die Liste neu.
            sag.sag(AuftragSatz.AUS, Einsatz.keine());
            return liste(wer, figur, 0);
        }
        if (s.startsWith(LISTE) && s.substring(LISTE.length()).matches("[0-9]{1,4}")) {
            return liste(wer, figur, Integer.parseInt(s.substring(LISTE.length())));
        }
        if (s.startsWith(AUFTRAG)) {
            Optional<Auftrag> a = auftrag(s, AUFTRAG);
            return a.isEmpty() ? liste(wer, figur, 0) : fremd(figur, a.get());
        }
        if (s.startsWith(LIEFERN)) {
            Optional<Auftrag> a = auftrag(s, LIEFERN);
            if (a.isEmpty()) {
                return liste(wer, figur, 0);
            }
            if (!nah.getAsBoolean()) {
                sag.sag(AuftragSatz.FERN, Einsatz.keine());
                return null;
            }
            liefern(wer, a.get(), rucksack, sag);
            return liste(wer, figur, 0);
        }
        if (s.startsWith(ZURUECKZIEHEN)) {
            Optional<Auftrag> a = auftrag(s, ZURUECKZIEHEN);
            return a.isEmpty() || !a.get().geber().equals(wer) ? liste(wer, figur, 0)
                    : zurueckJa(figur, a.get());
        }
        if (s.startsWith(ZURUECKZIEHEN_JA)) {
            Optional<Auftrag> a = auftrag(s, ZURUECKZIEHEN_JA);
            if (a.isEmpty()) {
                return liste(wer, figur, 0);
            }
            if (!nah.getAsBoolean()) {
                sag.sag(AuftragSatz.FERN, Einsatz.keine());
                return null;
            }
            Auftragsbuch.Ergebnis e = buch.zurueckziehen(wer, a.get().id());
            if (e.bescheid() == Auftragsbuch.Bescheid.GUT) {
                sag.sag(AuftragSatz.ZURUECKGEZOGEN, Einsatz.von("betrag",
                        mark.apply(e.betrag())));
                return liste(wer, figur, 0);
            }
            return absage(sag, wer, e);
        }
        if (s.equals(BESTAETIGEN)) {
            Entwurf e = entwuerfe.get(wer);
            return e == null || e.menge() < 1 || e.belohnung() < 1L ? liste(wer, figur, 0)
                    : einstellenJa(figur, e);
        }
        if (s.startsWith(EINSTELLEN_JA)) {
            String zahl = s.substring(EINSTELLEN_JA.length());
            if (!zahl.matches(ZAHL)) {
                return liste(wer, figur, 0);
            }
            if (!nah.getAsBoolean()) {
                sag.sag(AuftragSatz.FERN, Einsatz.keine());
                return null;
            }
            return einstellen(wer, figur, Long.parseLong(zahl), sag);
        }
        return liste(wer, figur, 0);
    }

    private Optional<Auftrag> auftrag(String seite, String vorsilbe) {
        String zahl = seite.substring(vorsilbe.length());
        return zahl.matches(ZAHL) ? buch.hole(Long.parseLong(zahl)) : Optional.empty();
    }

    /**
     * Bucht den Entwurf ein. Der Entwurf wird VOR dem Buchen entnommen (ein Doppelklick
     * findet keinen mehr); eine Absage ohne Buchung legt ihn zurueck, GUT und UNGEWISS nie.
     */
    private Menuetafel einstellen(UUID wer, String figur, long gezeigt, Sager sag) {
        Entwurf e = entwuerfe.remove(wer);
        if (e == null || e.menge() < 1 || e.belohnung() < 1L) {
            sag.sag(AuftragSatz.KEIN_ENTWURF, Einsatz.keine());
            return null;
        }
        long preis = Math.addExact(e.belohnung(), buch.gebuehr(e.belohnung()));
        if (preis != gezeigt) {
            entwuerfe.putIfAbsent(wer, e);
            sag.sag(AuftragSatz.NEUER_PREIS, Einsatz.von("preis", mark.apply(preis)));
            return einstellenJa(figur, e);
        }
        Auftragsbuch.Ergebnis r = buch.einstellen(wer, e.muster(), e.menge(), e.belohnung(),
                e.text());
        if (r.bescheid() == Auftragsbuch.Bescheid.GUT) {
            sag.sag(AuftragSatz.EINGESTELLT, Einsatz.von("nr", r.auftrag().id())
                    .mit("preis", mark.apply(r.betrag())));
            return liste(wer, figur, 0);
        }
        if (r.bescheid() != Auftragsbuch.Bescheid.UNGEWISS) {
            entwuerfe.putIfAbsent(wer, e);
        }
        return absage(sag, wer, r);
    }

    /**
     * Liefern - WARE ZUERST: nehmen, dann buchen. Erfolg: Ware ins Abholfach des Gebers.
     * Absage: genau die genommenen Stapel zurueck. Ungewiss: frisch lesen und danach
     * ausliefern (Lehre ungewiss-heisst-vielleicht-gebucht).
     */
    void liefern(UUID wer, Auftrag a, Rucksack rucksack, Sager sag) {
        // Billige Vorpruefung, bevor Ware den Rucksack verlaesst - das Buch prueft erneut.
        if (a.zustand() != Auftrag.Zustand.OFFEN) {
            sag.sag(AuftragSatz.NICHT_OFFEN, Einsatz.keine());
            return;
        }
        if (a.geber().equals(wer)) {
            sag.sag(AuftragSatz.EIGENER, Einsatz.keine());
            return;
        }
        Ware ware = rucksack.nimm(a.muster(), a.offen());
        if (ware.stueck() < 1) {
            sag.sag(AuftragSatz.KEINE_WARE, Einsatz.keine());
            return;
        }
        Auftragsbuch.Ergebnis e;
        try {
            e = buch.liefern(wer, a.id(), a.muster(), ware.stueck());
        } catch (RuntimeException fehler) {
            klage.accept("Auftragsbrett: Liefern an Auftrag " + a.id() + " fuer " + wer
                    + " gestoert - " + fehler.getClass().getSimpleName() + ": "
                    + fehler.getMessage() + "; die Ware geht zurueck.");
            zurueck(wer, a.id(), ware.stapel(), rucksack, sag);
            sag.sag(AuftragSatz.UNGEWISS, Einsatz.keine());
            return;
        }
        if (e.bescheid() == Auftragsbuch.Bescheid.GUT) {
            if (e.menge() != ware.stueck()) {
                klage.accept("Auftragsbrett: Auftrag " + a.id() + " nahm " + e.menge()
                        + " von " + ware.stueck() + " Stueck - alles geht an den Geber: "
                        + ware.stapel());
            }
            zumGeber(a, ware.stapel(), e.menge());
            sag.sag(AuftragSatz.GELIEFERT, Einsatz.von("menge", e.menge())
                    .mit("belohnung", mark.apply(e.betrag())));
            return;
        }
        if (e.bescheid() == Auftragsbuch.Bescheid.UNGEWISS) {
            boolean gebucht;
            try {
                gebucht = buch.hole(a.id()).map(frisch -> frisch.geliefert() > a.geliefert())
                        .orElse(false);
            } catch (RuntimeException fehler) {
                // Nicht lesbar: die Ware bleibt beim Lieferer (kein zweiter Datenbankweg),
                // das Team gleicht nach der Zeile ab.
                klage.accept("Auftragsbrett: Liefern an Auftrag " + a.id() + " fuer " + wer
                        + " ungewiss und nicht nachlesbar (" + fehler.getClass()
                        .getSimpleName() + ") - Ware zurueck an den Lieferer: "
                        + ware.stapel());
                gebucht = false;
            }
            klage.accept("Auftragsbrett: Liefern an Auftrag " + a.id() + " fuer " + wer
                    + " ungewiss - frisch gelesen: " + (gebucht ? "gebucht, Ware zum Geber"
                    : "nicht gebucht, Ware zurueck") + ".");
            if (gebucht) {
                zumGeber(a, ware.stapel(), e.menge());
            } else {
                zurueck(wer, a.id(), ware.stapel(), rucksack, sag);
            }
            sag.sag(AuftragSatz.UNGEWISS, Einsatz.keine());
            return;
        }
        zurueck(wer, a.id(), ware.stapel(), rucksack, sag);
        absage(sag, wer, e);
    }

    /** Die gelieferte Ware ins Abholfach des Gebers; ist er da, eine Zeile. */
    private void zumGeber(Auftrag a, List<Abholgut> stapel, int menge) {
        try {
            abholfach.lege(a.geber(), HERKUNFT + a.id(), uhr.get(), stapel);
        } catch (RuntimeException fehler) {
            klage.accept("Auftragsbrett: Ware fuer Auftrag " + a.id() + " (Geber " + a.geber()
                    + ") nicht ins Abholfach - " + fehler.getClass().getSimpleName()
                    + ". Bitte von Hand nachlegen: " + stapel);
            return;
        }
        // Die Marke setzte das Buch im Zug; ist der Geber da, gleich die Zeile und danach
        // "gelesen" - sonst bleibt sie fuer den Beitritt [A10].
        if (bote.an(a.geber(), AuftragSatz.AN_GEBER_GELIEFERT, Einsatz.von("menge", menge)
                .mit("nr", a.id()))) {
            buch.gelesen(a.id(), a.geber());
        }
    }

    /**
     * Der Beitrittshinweis [A10, Lehre antwort-als-zustand]: lesen, senden, vermerken - in
     * dieser Folge und je Auftrag. Scheitert das Senden (nicht da, Wurf), bleibt die Marke,
     * und die Zeile kommt beim naechsten Beitritt wieder. Ab {@link #SAMMEL_AB} eine
     * Sammelzeile. Ein Wurf wird gefangen und geklagt: Der Beitritt haengt nie daran.
     */
    void liefereHinweise(UUID geber) {
        try {
            List<Auftrag> warten = buch.ungeleseneFuer(geber);
            if (warten.size() >= SAMMEL_AB) {
                if (bote.an(geber, AuftragSatz.BEITRITT_SAMMEL,
                        Einsatz.von("anzahl", warten.size()))) {
                    warten.forEach(a -> buch.gelesen(a.id(), geber));
                }
                return;
            }
            for (Auftrag a : warten) {
                if (bote.an(geber, hinweisSatz(a), Einsatz.von("nr", a.id())
                        .mit("geliefert", a.geliefert()).mit("menge", a.menge()))) {
                    buch.gelesen(a.id(), geber);
                }
            }
        } catch (RuntimeException fehler) {
            klage.accept("Auftragsbrett: Beitrittshinweis fuer " + geber + " nicht zugestellt ("
                    + fehler.getClass().getSimpleName() + ") - er kommt beim naechsten"
                    + " Beitritt wieder.");
        }
    }

    /** Der Satz zu einem wartenden Auftrag: abgelaufen oder beliefert. */
    static Satz hinweisSatz(Auftrag a) {
        return a.zustand() == Auftrag.Zustand.ABGELAUFEN ? AuftragSatz.BEITRITT_ABGELAUFEN
                : AuftragSatz.BEITRITT_GELIEFERT;
    }

    /** Genau die genommenen Stapel zurueck; was nicht passt, ins Abholfach des Lieferers. */
    private void zurueck(UUID wer, long nr, List<Abholgut> stapel, Rucksack rucksack,
                         Sager sag) {
        List<Abholgut> uebrig = rucksack.gib(stapel);
        if (uebrig.isEmpty()) {
            return;
        }
        try {
            abholfach.lege(wer, HERKUNFT + nr, uhr.get(), uebrig);
            sag.sag(AuftragSatz.WARE_IM_FACH, Einsatz.keine());
        } catch (RuntimeException fehler) {
            klage.accept("Auftragsbrett: Rueckgabe an " + wer + " (Auftrag " + nr
                    + ") passte nicht und kam nicht ins Abholfach - "
                    + fehler.getClass().getSimpleName() + ". Bitte von Hand nachlegen: "
                    + uebrig);
        }
    }

    /**
     * Der Satz zu einem Bescheid des Auftragsbuchs - fuer JEDEN Bescheid ausser GUT (der hat
     * je Tat seinen eigenen Satz). Die Steuerschuld sagt der vorhandene Steuersatz.
     */
    static Satz satz(Auftragsbuch.Bescheid b) {
        return switch (b) {
            case AUS -> AuftragSatz.AUS;
            case STEUERSCHULD -> MarkSatz.STEUERSCHULD_KAUF;
            case UNGUELTIG, FALSCHE_WARE -> AuftragSatz.UNGUELTIG;
            case ZU_KLEIN -> AuftragSatz.ZU_KLEIN;
            case HOECHSTZAHL -> AuftragSatz.HOECHSTZAHL;
            case ZU_WENIG_GELD -> AuftragSatz.ZU_WENIG_GELD;
            case UNBEKANNT -> AuftragSatz.UNBEKANNT;
            case NICHT_OFFEN, VERALTET -> AuftragSatz.NICHT_OFFEN;
            case EIGENER -> AuftragSatz.EIGENER;
            case NICHT_DEINER -> AuftragSatz.NICHT_DEINER;
            case ABGELAUFEN -> AuftragSatz.ABGELAUFEN;
            case UNGEWISS -> AuftragSatz.UNGEWISS;
            case GUT -> throw new IllegalArgumentException("GUT hat je Tat einen eigenen Satz");
        };
    }

    /** Eine Absage des Buchs in den Chat (ungewiss auch ins Protokoll); nichts gezeichnet. */
    private Menuetafel absage(Sager sag, UUID wer, Auftragsbuch.Ergebnis e) {
        if (e.bescheid() == Auftragsbuch.Bescheid.UNGEWISS) {
            klage.accept("Auftragsbrett: ungewiss fuer " + wer + " - "
                    + (e.auftrag() == null ? "Einstellen" : "Auftrag " + e.auftrag().id())
                    + ", Betrag " + e.betrag() + ".");
        }
        Satz satz = satz(e.bescheid());
        Einsatz werte = Einsatz.keine();
        if (satz.platzhalter().contains("mindestens")) {
            werte = Einsatz.von("mindestens", mark.apply(e.zahl()));
        } else if (satz.platzhalter().contains("zahl")) {
            werte = Einsatz.von("zahl", e.zahl());
        } else if (satz.platzhalter().contains("preis")) {
            werte = Einsatz.von("preis", mark.apply(e.betrag()));
        }
        sag.sag(satz, werte);
        return null;
    }

    private static Menuetafel.Eintrag e(int fach, Satz name, Satz erklaerung, String ding,
                                        Menuetafel.Ziel ziel, Einsatz werte) {
        return new Menuetafel.Eintrag(fach, name, erklaerung, ding, ziel, werte);
    }

    private static Menuetafel.Ziel zu(String seite) {
        return new Menuetafel.Ziel.Seite(seite);
    }

    private static Menuetafel tafel(String figur, int zeilen, List<Menuetafel.Eintrag> e) {
        return new Menuetafel(MenueSatz.FG_TITEL, zeilen, e, Einsatz.von("name", figur));
    }

    private static Menuetafel.Eintrag schliessen(int fach) {
        return e(fach, MenueSatz.ORT_SCHLIESSEN_NAME, MenueSatz.ORT_SCHLIESSEN_ERKLAERUNG,
                "barrier", new Menuetafel.Ziel.Schliessen(), Einsatz.keine());
    }

    private static Menuetafel.Eintrag zurueckKnopf(int fach, String seite) {
        return e(fach, MenueSatz.FG_ZURUECK_NAME, MenueSatz.FG_ZURUECK_ERKLAERUNG, "arrow",
                zu(seite), Einsatz.keine());
    }

    /** Tage bis zur Frist, aufgerundet - 0 heisst "laeuft heute ab". */
    private long tage(Instant frist) {
        long sekunden = Duration.between(uhr.get(), frist).getSeconds();
        return Math.max(0L, (sekunden + 86_399L) / 86_400L);
    }

    /** Die Liste: offene Auftraege, aelteste zuerst, eigene markiert; unten Blaettern. */
    Menuetafel liste(UUID wer, String figur, int seite) {
        List<Auftrag> offen = buch.offene();
        int seiten = Math.max(1, (offen.size() + JE_SEITE - 1) / JE_SEITE);
        int s = Math.min(Math.max(0, seite), seiten - 1);
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        if (offen.isEmpty()) {
            e.add(e(13, AuftragSatz.LEER_NAME, AuftragSatz.LEER_ERKLAERUNG, "paper",
                    new Menuetafel.Ziel.Nichts(), Einsatz.keine()));
        }
        for (int i = 0; i < JE_SEITE && s * JE_SEITE + i < offen.size(); i++) {
            Auftrag a = offen.get(s * JE_SEITE + i);
            Bild b = bild.apply(a.muster());
            Einsatz name = Einsatz.von("menge", a.menge()).mit("ware", b.name());
            if (a.geber().equals(wer)) {
                e.add(e(i, AuftragSatz.EIGENER_NAME, AuftragSatz.EIGENER_ERKLAERUNG, b.ding(),
                        zu(ZURUECKZIEHEN + a.id()), name.mit("geliefert", a.geliefert())
                                .mit("rest", mark.apply(a.rest()))
                                .mit("tage", tage(a.frist()))));
            } else {
                e.add(e(i, AuftragSatz.AUFTRAG_NAME, AuftragSatz.AUFTRAG_ERKLAERUNG, b.ding(),
                        zu(AUFTRAG + a.id()), name.mit("geliefert", a.geliefert())
                                .mit("belohnung", mark.apply(a.belohnung()))
                                .mit("tage", tage(a.frist()))));
            }
        }
        if (s > 0) {
            e.add(zurueckKnopf(27, LISTE + (s - 1)));
        }
        if (einstellbar()) {
            e.add(e(29, AuftragSatz.EINSTELLEN_NAME, AuftragSatz.EINSTELLEN_ERKLAERUNG,
                    "writable_book", zu(EINSTELLEN), Einsatz.keine()));
        } else {
            e.add(e(29, AuftragSatz.GESCHLOSSEN_NAME, AuftragSatz.AUS, "barrier",
                    new Menuetafel.Ziel.Nichts(), Einsatz.keine()));
        }
        e.add(schliessen(31));
        if (s + 1 < seiten) {
            e.add(e(35, AuftragSatz.WEITER_NAME, AuftragSatz.WEITER_ERKLAERUNG,
                    "spectral_arrow", zu(LISTE + (s + 1)), Einsatz.keine()));
        }
        return tafel(figur, 4, e);
    }

    /** Ein fremder Auftrag: Ware, Text, Liefern. */
    Menuetafel fremd(String figur, Auftrag a) {
        Bild b = bild.apply(a.muster());
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        e.add(e(4, AuftragSatz.AUFTRAG_NAME, a.text().isBlank()
                        ? AuftragSatz.AUFTRAG_ERKLAERUNG : AuftragSatz.TEXT_ERKLAERUNG, b.ding(),
                new Menuetafel.Ziel.Nichts(), Einsatz.von("menge", a.menge())
                        .mit("ware", b.name()).mit("geliefert", a.geliefert())
                        .mit("belohnung", mark.apply(a.belohnung()))
                        .mit("tage", tage(a.frist())).mit("text", a.text())));
        e.add(e(Schmiedmenue.FACH_JA, AuftragSatz.LIEFERN_NAME, AuftragSatz.LIEFERN_ERKLAERUNG,
                "lime_concrete", zu(LIEFERN + a.id()), Einsatz.von("offen", a.offen())
                        .mit("belohnung", mark.apply(a.rest()))));
        e.add(e(Schmiedmenue.FACH_NEIN, MenueSatz.ORT_NEIN_NAME,
                MenueSatz.ORT_NEIN_ERKLAERUNG, "red_concrete", zu(START), Einsatz.keine()));
        return tafel(figur, 3, e);
    }

    /** Die Ja-Seite des Zurueckziehens: der Rest kommt zurueck, die Gebuehr nicht. */
    Menuetafel zurueckJa(String figur, Auftrag a) {
        Bild b = bild.apply(a.muster());
        return tafel(figur, 3, List.of(
                e(4, AuftragSatz.ZURUECKZIEHEN_NAME, AuftragSatz.ZURUECKZIEHEN_ERKLAERUNG,
                        b.ding(), new Menuetafel.Ziel.Nichts(), Einsatz.von("menge",
                                a.menge()).mit("ware", b.name())
                                .mit("rest", mark.apply(a.rest()))),
                e(Schmiedmenue.FACH_JA, MenueSatz.ORT_JA_NAME, AuftragSatz.JA_ERKLAERUNG,
                        "lime_concrete", zu(ZURUECKZIEHEN_JA + a.id()),
                        Einsatz.von("preis", mark.apply(a.rest()))),
                e(Schmiedmenue.FACH_NEIN, MenueSatz.ORT_NEIN_NAME,
                        MenueSatz.ORT_NEIN_ERKLAERUNG, "red_concrete", zu(START),
                        Einsatz.keine())));
    }

    /** Die Ja-Seite des Einstellens: Belohnung + Gebuehr, Ja mit dem Preis, Text-Knopf. */
    Menuetafel einstellenJa(String figur, Entwurf entwurf) {
        Bild b = bild.apply(entwurf.muster());
        long gebuehr = buch.gebuehr(entwurf.belohnung());
        long preis = Math.addExact(entwurf.belohnung(), gebuehr);
        return tafel(figur, 3, List.of(
                e(4, AuftragSatz.BESTAETIGUNG_NAME, AuftragSatz.BESTAETIGUNG_ERKLAERUNG,
                        b.ding(), new Menuetafel.Ziel.Nichts(), Einsatz.von("menge",
                                entwurf.menge()).mit("ware", b.name())
                                .mit("belohnung", mark.apply(entwurf.belohnung()))
                                .mit("gebuehr", mark.apply(gebuehr))
                                .mit("tage", buch.werte().laufzeitTage())),
                e(Schmiedmenue.FACH_JA, MenueSatz.ORT_JA_NAME, AuftragSatz.JA_ERKLAERUNG,
                        "lime_concrete", zu(EINSTELLEN_JA + preis),
                        Einsatz.von("preis", mark.apply(preis))),
                e(13, AuftragSatz.TEXT_NAME, AuftragSatz.TEXT_ERKLAERUNG, "oak_sign",
                        zu(TEXT), Einsatz.von("text", entwurf.text().isBlank() ? "-"
                                : entwurf.text())),
                e(Schmiedmenue.FACH_NEIN, MenueSatz.ORT_NEIN_NAME,
                        MenueSatz.ORT_NEIN_ERKLAERUNG, "red_concrete", zu(START),
                        Einsatz.keine())));
    }
}
