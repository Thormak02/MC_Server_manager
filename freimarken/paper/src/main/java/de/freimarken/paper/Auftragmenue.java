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
    /** Die Wahlseite des Einstellens: Ware oder Dienst [A24]. */
    static final String WAHL = "aw";
    /** Einen Dienst einstellen beginnen - die Naht fragt Belohnung, dann Text [A24]. */
    static final String DIENST_NEU = "ak";
    /** Die Ja-Seite des Annehmens eines Dienstes: {@code an:<nr>} [A24]. */
    static final String ANNEHMEN = "an:";
    /** Ja zum Annehmen: {@code ao:<nr>} [A24]. */
    static final String ANNEHMEN_JA = "ao:";
    /** Meine Auftraege, eine Seite: {@code am:<seite>} [A25]. */
    static final String MEINE = "am:";
    /** Einer meiner Dienste: {@code ar:<nr>} [A25]. */
    static final String MEIN = "ar:";
    /** Die Ja-Seite des Fertigmeldens: {@code af:<nr>} [A25]. */
    static final String FERTIG = "af:";
    /** Ja zum Fertigmelden: {@code ag:<nr>} [A25]. */
    static final String FERTIG_JA = "ag:";
    /** Die Ja-Seite des Abnehmens: {@code ah:<nr>} [A25]. */
    static final String ABNEHMEN = "ah:";
    /** Ja zum Abnehmen: {@code ai:<nr>} [A25]. */
    static final String ABNEHMEN_JA = "ai:";
    /** Ablehnen - die Naht fragt den Grund: {@code ax:<nr>} [A25]. */
    static final String ABLEHNEN = "ax:";
    /** Das Fach des Knopfs [Meine Auftraege] in der Liste [A25]. */
    static final int MEINE_FACH = 33;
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

    /**
     * Der Entwurf eines Auftrags - bis zur Ja-Seite; menge/belohnung 0 = noch nicht gefragt.
     * Die Art traegt der Entwurf selbst [A24]: ein Dienst hat kein Muster und menge 0.
     */
    record Entwurf(String art, String muster, int menge, long belohnung, String text) {

        /** Ein Lieferentwurf - die Gestalt vor A24. */
        Entwurf(String muster, int menge, long belohnung, String text) {
            this(Auftrag.WARE, muster, menge, belohnung, text);
        }

        boolean dienst() {
            return Auftrag.DIENST.equals(art);
        }

        /**
         * Der Riegel je Art [A24] - die EINE Stelle fuer Belohnungsfenster, Ja-Seite und
         * Buchen: eine Lieferung braucht ihre Menge, ein Dienst hat keine.
         */
        boolean artBereit() {
            return dienst() || menge >= 1;
        }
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
            if (DIENST_NEU.equals(seite) && einstellbar()) {
                // Ein Dienst [A24]: Belohnung, dann der Text (Pflicht), dann die Ja-Seite.
                wer.closeInventory();
                spaeter.in(1L, () -> {
                    if (!wer.isOnline()) {
                        return;
                    }
                    dienstBegonnen(kennung);
                    Runnable text = () -> fenster.frage(wer, dienstTexteingabe(), List.of(),
                            t -> {
                                if (dienstTextGesetzt(kennung, t, sag)) {
                                    oeffner.oeffne(wer, figur, BESTAETIGEN);
                                }
                            }, p -> oeffner.oeffne(p, figur, START));
                    fenster.frage(wer, belohnungseingabe(), List.of(), t -> {
                        if (belohnungGesetzt(kennung, t, sag)) {
                            spaeter.in(1L, text);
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
            if (seite != null && seite.startsWith(ABLEHNEN)) {
                Optional<Auftrag> a = auftrag(seite, ABLEHNEN);
                if (a.isPresent() && ablehnbar(kennung, a.get(), buch, uhr.get())) {
                    // Der Grund ist Pflicht [A25]: per Fenster, leer kommt das Fenster wieder.
                    long nr = a.get().id();
                    wer.closeInventory();
                    spaeter.in(1L, () -> frageGrund(wer, figur, nr, fenster, spaeter, oeffner,
                            sag));
                    return null;
                }
            }
            return seite(kennung, figur.name(), seite,
                    () -> Bankfachfenster.nahGenug(wer.getLocation(), new org.bukkit.Location(
                            weltVon.apply(figur.welt()), figur.x() + 0.5, figur.y(),
                            figur.z() + 0.5)), rucksack(wer), sag);
        };
    }

    /** Das Fenster fuer den Grund - wieder, solange keiner kommt; Abbruch: zurueck [A25]. */
    private void frageGrund(org.bukkit.entity.Player wer, Figurenliste.Figur figur, long nr,
                            Dialogeingabe fenster, Spaeter spaeter,
                            Stallmenue.Seitenoeffner oeffner, Sager sag) {
        if (!wer.isOnline()) {
            return;
        }
        fenster.frage(wer, grundeingabe(), List.of(), text -> {
            if (ablehnen(wer.getUniqueId(), nr, text, sag)) {
                spaeter.in(1L, () -> frageGrund(wer, figur, nr, fenster, spaeter, oeffner,
                        sag));
            }
        }, p -> oeffner.oeffne(p, figur, MEIN + nr));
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
                Auftragsbuch.TEXT_HOECHSTENS, Auftragsbuch::warenTextBrauchbar, "");
    }

    /** Der Text eines Dienstes [A24] - die Regel des Buchs [A26], eine eigene Frage. */
    static Texteingabe dienstTexteingabe() {
        return new Texteingabe(AuftragSatz.EINGABE_TITEL, AuftragSatz.EINGABE_DIENST_TEXT,
                Einsatz.von("laenge", Auftragsbuch.TEXT_HOECHSTENS),
                Auftragsbuch.TEXT_HOECHSTENS, Auftragsbuch::dienstTextBrauchbar, "");
    }

    /** Der Grund des Ablehnens [A25] - dieselbe Pruefung wie der Text, eigene Frage. */
    static Texteingabe grundeingabe() {
        return new Texteingabe(AuftragSatz.EINGABE_ABLEHNEN_TITEL, AuftragSatz.EINGABE_GRUND,
                Einsatz.von("laenge", Auftragsbuch.GRUND_HOECHSTENS),
                Auftragsbuch.GRUND_HOECHSTENS,
                text -> Auftragsbuch.grundBrauchbar(text, 1), "");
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

    /** Ein Dienst beginnt [A24]: ein leerer Dienst-Entwurf, die Belohnung fragt das Fenster. */
    void dienstBegonnen(UUID wer) {
        entwuerfe.put(wer, new Entwurf(Auftrag.DIENST, null, 0, 0L, ""));
    }

    /**
     * Der Text eines Dienstes [A24] - Pflicht: unbrauchbar (leer, nur Leerraum, Unsichtbares;
     * Auftragsbuch.dienstTextBrauchbar [A26]) ist ein Satz und keine Ja-Seite. Das Buch
     * fragt dieselbe Regel ein zweites Mal (der Kern hat mehr als einen Weg).
     */
    boolean dienstTextGesetzt(UUID wer, String text, Sager sag) {
        Entwurf e = entwuerfe.get(wer);
        if (e == null || !e.dienst()) {
            sag.sag(AuftragSatz.KEIN_ENTWURF, Einsatz.keine());
            return false;
        }
        if (!Auftragsbuch.dienstTextBrauchbar(text)) {
            sag.sag(AuftragSatz.DIENST_OHNE_TEXT, Einsatz.keine());
            return false;
        }
        entwuerfe.put(wer, new Entwurf(e.art(), null, 0, e.belohnung(), text.strip()));
        return true;
    }

    /** Die Belohnung aus dem Fenster: nur Ziffern, nie unter belohnung-mindestens. */
    boolean belohnungGesetzt(UUID wer, String text, Sager sag) {
        Entwurf e = entwuerfe.get(wer);
        if (e == null || !e.artBereit()) {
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
        entwuerfe.put(wer, new Entwurf(e.art(), e.muster(), e.menge(), belohnung, e.text()));
        return true;
    }

    /**
     * Der Text des Entwurfs (wahlweise). Ein Text, der nicht sichtbar brauchbar ist
     * (Auftragsbuch.warenTextBrauchbar [Pruefer 28]), aendert den Entwurf nicht - das Buch
     * wiese ihn beim Einstellen ohnehin ab.
     *
     * @return ob der Text uebernommen ist
     */
    boolean textGesetzt(UUID wer, String text) {
        String neu = text == null ? "" : text;
        if (!Auftragsbuch.warenTextBrauchbar(neu)) {
            return false;
        }
        return entwuerfe.computeIfPresent(wer, (k, e) -> new Entwurf(e.art(), e.muster(),
                e.menge(), e.belohnung(), neu)) != null;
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
        if ((EINSTELLEN.equals(s) || WAHL.equals(s) || DIENST_NEU.equals(s)) && !einstellbar()) {
            // Ein Klick aus einem Fenster von vor dem Neuladen: geschlossen, die Liste neu.
            sag.sag(AuftragSatz.AUS, Einsatz.keine());
            return liste(wer, figur, 0);
        }
        if (WAHL.equals(s)) {
            return wahl(figur);
        }
        if (s.startsWith(LISTE) && s.substring(LISTE.length()).matches("[0-9]{1,4}")) {
            return liste(wer, figur, Integer.parseInt(s.substring(LISTE.length())));
        }
        if (s.startsWith(AUFTRAG)) {
            Optional<Auftrag> a = auftrag(s, AUFTRAG);
            if (a.isEmpty()) {
                return liste(wer, figur, 0);
            }
            return istDienst(a.get()) ? dienst(wer, figur, a.get()) : fremd(figur, a.get());
        }
        if (s.startsWith(ANNEHMEN)) {
            Optional<Auftrag> a = auftrag(s, ANNEHMEN);
            return a.isEmpty() || !istDienst(a.get()) ? liste(wer, figur, 0)
                    : annehmenJa(figur, a.get());
        }
        if (s.startsWith(ANNEHMEN_JA)) {
            Optional<Auftrag> a = auftrag(s, ANNEHMEN_JA);
            if (a.isEmpty()) {
                return liste(wer, figur, 0);
            }
            if (!nah.getAsBoolean()) {
                sag.sag(AuftragSatz.FERN, Einsatz.keine());
                return null;
            }
            return annehmen(wer, figur, a.get(), sag);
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
            return e == null || !e.artBereit() || e.belohnung() < 1L ? liste(wer, figur, 0)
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
        Menuetafel dienstweg = dienstweg(wer, figur, s, nah, sag);
        return dienstweg != null || istDienstwegTat(s) ? dienstweg : liste(wer, figur, 0);
    }

    /** Ob die Seite eine Tat des Dienstwegs ist, die mit einer Absage {@code null} gibt. */
    private static boolean istDienstwegTat(String s) {
        return s.startsWith(FERTIG_JA) || s.startsWith(ABNEHMEN_JA);
    }

    /**
     * Der Dienstweg [A25]: Meine Auftraege, die Detailseite je Rolle, Fertigmelden (Nehmer) und
     * Abnehmen (Geber) mit Ja-Seite. {@code null}: keine Seite dieses Wegs - oder eine Absage im
     * Chat (dann {@link #istDienstwegTat}). Wer darf, entscheidet das Buch, nie die Seite.
     */
    private Menuetafel dienstweg(UUID wer, String figur, String s, BooleanSupplier nah,
                                 Sager sag) {
        if (s.startsWith(MEINE) && s.substring(MEINE.length()).matches("[0-9]{1,4}")) {
            return meine(wer, figur, Integer.parseInt(s.substring(MEINE.length())));
        }
        for (String vorsilbe : List.of(MEIN, FERTIG, ABNEHMEN, ABLEHNEN)) {
            if (s.startsWith(vorsilbe)) {
                Optional<Auftrag> a = auftrag(s, vorsilbe);
                if (a.isEmpty() || !istDienst(a.get()) || !beteiligt(wer, a.get())) {
                    return meine(wer, figur, 0);
                }
                return switch (vorsilbe) {
                    case MEIN, ABLEHNEN -> mein(wer, figur, a.get());
                    case FERTIG -> fertigJa(wer, figur, a.get());
                    default -> abnehmenJa(wer, figur, a.get());
                };
            }
        }
        if (istDienstwegTat(s)) {
            boolean fertig = s.startsWith(FERTIG_JA);
            Optional<Auftrag> a = auftrag(s, fertig ? FERTIG_JA : ABNEHMEN_JA);
            if (a.isEmpty()) {
                return meine(wer, figur, 0);
            }
            if (!nah.getAsBoolean()) {
                sag.sag(AuftragSatz.FERN, Einsatz.keine());
                return null;
            }
            return fertig ? fertigMelden(wer, figur, a.get(), sag)
                    : abnehmen(wer, figur, a.get(), sag);
        }
        return null;
    }

    /** Ob der Spieler Geber oder Nehmer ist - nur fuer die Seiten; die Tat prueft das Buch. */
    private static boolean beteiligt(UUID wer, Auftrag a) {
        return wer.equals(a.geber()) || wer.equals(a.nehmer());
    }

    /**
     * Der Nehmer meldet fertig [A25]. GUT: Satz an ihn, EINE Zeile an den anwesenden Geber und
     * danach "gelesen" (die Marke setzte das Buch im Zug) - sonst bleibt sie fuer den Beitritt.
     */
    private Menuetafel fertigMelden(UUID wer, String figur, Auftrag a, Sager sag) {
        Auftragsbuch.Ergebnis r;
        try {
            r = buch.fertigMelden(wer, a.id());
        } catch (RuntimeException fehler) {
            return dienstUngewiss(sag, wer, a.id(), "Fertigmelden", fehler);
        }
        if (r.bescheid() != Auftragsbuch.Bescheid.GUT) {
            return dienstAbsage(sag, wer, a.id(), "Fertigmelden", r);
        }
        sag.sag(AuftragSatz.FERTIG_GEMELDET, Einsatz.von("nr", a.id()));
        Auftrag n = r.auftrag();
        gegenseite(n, () -> {
            if (bote.an(n.geber(), AuftragSatz.AN_GEBER_FERTIG, Einsatz.von("nr", n.id())
                    .mit("tage", tage(buch.abnahmeBis(n))))) {
                buch.gelesen(n.id(), n.geber(), n.zustand());
            }
        });
        return meine(wer, figur, 0);
    }

    /**
     * Der Geber nimmt ab [A25] - das Buch zahlt genau einmal (der Zustand ist der Riegel). GUT:
     * Satz an ihn, EINE Zeile an den anwesenden Nehmer (derselbe Satz wie beim Beitritt) und
     * danach "gelesen".
     */
    private Menuetafel abnehmen(UUID wer, String figur, Auftrag a, Sager sag) {
        Auftragsbuch.Ergebnis r;
        try {
            r = buch.abnehmen(wer, a.id());
        } catch (RuntimeException fehler) {
            return dienstUngewiss(sag, wer, a.id(), "Abnehmen", fehler);
        }
        if (r.bescheid() != Auftragsbuch.Bescheid.GUT) {
            return dienstAbsage(sag, wer, a.id(), "Abnehmen", r);
        }
        sag.sag(AuftragSatz.ABGENOMMEN, Einsatz.von("nr", a.id())
                .mit("betrag", mark.apply(r.betrag())));
        Auftrag n = r.auftrag();
        gegenseite(n, () -> {
            Hinweis h = hinweisFuerNehmer(n);
            if (bote.an(n.nehmer(), h.satz(), h.werte())) {
                buch.nehmerGelesen(n.id(), n.nehmer(), n.zustand());
            }
        });
        return meine(wer, figur, 0);
    }

    /**
     * Ein angenommener Dienst lief ab, ohne dass er fertig gemeldet wurde [A26] - EINE Zeile an
     * den anwesenden Nehmer (derselbe Satz wie beim Beitritt) und danach "gelesen"; abwesend
     * bleibt die Marke fuer den Beitritt. Der Geber hoert AN_GEBER_ABGELAUFEN im Takt.
     */
    static void nehmerNachAblauf(Auftragsbuch buch, Bote bote, Auftrag a) {
        if (a == null || !istDienst(a) || a.nehmer() == null
                || a.zustand() != Auftrag.Zustand.ABGELAUFEN) {
            return;
        }
        if (bote.an(a.nehmer(), AuftragSatz.NEHMER_ABGELAUFEN, Einsatz.von("nr", a.id()))) {
            buch.nehmerGelesen(a.id(), a.nehmer(), a.zustand());
        }
    }

    /**
     * Der Satz zu einem abgenommenen Dienst - je Seite einer, beim Beitritt wie live nach dem
     * Takt [A15, A27]. {@code betrag} ist die ganze Belohnung (rest ist dann 0).
     */
    static Hinweis abgenommen(Auftrag a, LongFunction<String> mark, boolean geber) {
        Einsatz w = Einsatz.von("nr", a.id()).mit("betrag", mark.apply(a.belohnung()));
        return new Hinweis(geber ? AuftragSatz.BEITRITT_ABGENOMMEN
                : AuftragSatz.NEHMER_ABGENOMMEN, w);
    }

    /**
     * Ein Dienst wurde nach der Abnahmefrist vom Takt abgenommen [A27, Pruefer 25] - EINE
     * Zeile an jede anwesende Seite und danach "gelesen"; abwesend bleibt die Marke (beide
     * setzt das Buch im Zug) fuer den Beitritt. Der Plugin-Takt ruft es je GUT einmal.
     */
    static void nachAbnahmefrist(Auftragsbuch buch, Bote bote, LongFunction<String> mark,
                                 Auftrag a) {
        if (a == null || !istDienst(a) || a.zustand() != Auftrag.Zustand.ABGENOMMEN) {
            return;
        }
        Hinweis g = abgenommen(a, mark, true);
        if (bote.an(a.geber(), g.satz(), g.werte())) {
            buch.gelesen(a.id(), a.geber(), a.zustand());
        }
        Hinweis n = abgenommen(a, mark, false);
        if (a.nehmer() != null && bote.an(a.nehmer(), n.satz(), n.werte())) {
            buch.nehmerGelesen(a.id(), a.nehmer(), a.zustand());
        }
    }

    /**
     * Ob der Geber diesen fertigen Dienst abnehmen koennte - [Abnehmen] steht auch nach der
     * Abnahmefrist (der Takt nimmt ihn ohnehin gleich ab) [A25, A27].
     */
    static boolean abnehmbar(UUID wer, Auftrag a) {
        return istDienst(a) && a.zustand() == Auftrag.Zustand.FERTIG && wer.equals(a.geber());
    }

    /**
     * Ob der Spieler diesen Dienst ablehnen koennte - nur fuer Knopf und Naht [A25]; nur vor
     * dem Ende der Abnahmefrist [A27, Pruefer 25] (dieselbe Frage wie im Buch, das Riegel
     * bleibt).
     *
     * @param buch fuer {@link Auftragsbuch#abnahmeBis} - erst gefragt, wenn er fertig ist
     */
    static boolean ablehnbar(UUID wer, Auftrag a, Auftragsbuch buch, Instant jetzt) {
        return abnehmbar(wer, a) && buch.abnahmeBis(a).isAfter(jetzt);
    }

    /**
     * Der Geber lehnt ab [A25] - mit Grund aus dem Fenster. Das Buch prueft Rolle, Zustand und
     * Frist und meldet den Streit ans Team. {@code true}: kein brauchbarer Grund, das Fenster
     * kommt wieder (nichts gebucht).
     */
    boolean ablehnen(UUID wer, long nr, String grund, Sager sag) {
        if (grund == null || grund.isBlank()) {
            sag.sag(AuftragSatz.OHNE_GRUND, Einsatz.keine());
            return true;
        }
        Auftragsbuch.Ergebnis r;
        try {
            r = buch.ablehnen(wer, nr, grund);
        } catch (RuntimeException fehler) {
            dienstUngewiss(sag, wer, nr, "Ablehnen", fehler);
            return false;
        }
        if (r.bescheid() == Auftragsbuch.Bescheid.UNGUELTIG) {
            sag.sag(AuftragSatz.OHNE_GRUND, Einsatz.keine());
            return true;
        }
        // Die Abnahmefrist ist um [A26]: der Dienst gilt als abgenommen, nicht "abgelaufen".
        if (r.bescheid() == Auftragsbuch.Bescheid.ABGELAUFEN) {
            sag.sag(AuftragSatz.ABNAHMEFRIST_UM, Einsatz.keine());
            return false;
        }
        if (r.bescheid() != Auftragsbuch.Bescheid.GUT) {
            dienstAbsage(sag, wer, nr, "Ablehnen", r);
            return false;
        }
        sag.sag(AuftragSatz.ABGELEHNT, Einsatz.von("nr", nr));
        Auftrag n = r.auftrag();
        gegenseite(n, () -> {
            Hinweis h = hinweisFuerNehmer(n);
            if (bote.an(n.nehmer(), h.satz(), h.werte())) {
                buch.nehmerGelesen(n.id(), n.nehmer(), n.zustand());
            }
        });
        return false;
    }

    /** Die Zeile an die Gegenseite - ein Wurf bucht nichts zurueck, er wird geklagt [A25]. */
    private void gegenseite(Auftrag a, Runnable zeile) {
        try {
            zeile.run();
        } catch (RuntimeException fehler) {
            klage.accept("Auftragsbrett: Zeile an die Gegenseite von Dienst " + a.id()
                    + " nicht zugestellt (" + fehler.getClass().getSimpleName() + ") - die"
                    + " Marke bleibt fuer den Beitritt.");
        }
    }

    /**
     * Die Absage auf einem Dienstweg [A25] - die EINE Weiche fuer annehmen, fertig melden und
     * abnehmen: ABGELAUFEN ohne Ware-Wortlaut, UNGEWISS mit "sieh unter Meine Auftraege nach"
     * und genau einer Klage; alles andere wie am Brett.
     */
    private Menuetafel dienstAbsage(Sager sag, UUID wer, long nr, String tat,
                                    Auftragsbuch.Ergebnis r) {
        if (r.bescheid() == Auftragsbuch.Bescheid.UNGEWISS) {
            klage.accept("Auftragsbrett: " + tat + " von Dienst " + nr + " durch " + wer
                    + " ungewiss - vielleicht gebucht.");
            sag.sag(AuftragSatz.DIENST_UNGEWISS, Einsatz.von("nr", nr));
            return null;
        }
        if (r.bescheid() == Auftragsbuch.Bescheid.ABGELAUFEN) {
            sag.sag(AuftragSatz.DIENST_ABGELAUFEN, Einsatz.keine());
            return null;
        }
        // Die Grenze je Nehmer [A26]: nicht der Ware-Satz "offene Auftraege".
        if (r.bescheid() == Auftragsbuch.Bescheid.HOECHSTZAHL) {
            sag.sag(hoechstzahlSatz(r.zahl()), Einsatz.von("zahl", r.zahl()));
            return null;
        }
        return absage(sag, wer, r);
    }

    /**
     * Der Satz zur Annahmegrenze [A28] - DIE eine Wahl: bei Grenze 1 der eigene Satz ohne
     * Zahl ({@code {zahl}} bleibt im Einsatz, der Satz braucht ihn nicht), sonst der mit
     * {@code {zahl}}.
     */
    static AuftragSatz hoechstzahlSatz(long zahl) {
        return zahl == 1 ? AuftragSatz.DIENST_HOECHSTZAHL_EINS : AuftragSatz.DIENST_HOECHSTZAHL;
    }

    /** Der Speicher warf [A25]: offen, ob die Zeile schrieb - eigener Satz, eine Klage. */
    private Menuetafel dienstUngewiss(Sager sag, UUID wer, long nr, String tat,
                                      RuntimeException fehler) {
        klage.accept("Auftragsbrett: " + tat + " von Dienst " + nr + " durch " + wer
                + " gestoert - " + fehler.getClass().getSimpleName() + ": "
                + fehler.getMessage() + "; vielleicht gebucht.");
        sag.sag(AuftragSatz.DIENST_UNGEWISS, Einsatz.von("nr", nr));
        return null;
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
        if (e == null || !e.artBereit() || e.belohnung() < 1L) {
            sag.sag(AuftragSatz.KEIN_ENTWURF, Einsatz.keine());
            return null;
        }
        long preis = Math.addExact(e.belohnung(), buch.gebuehr(e.belohnung()));
        if (preis != gezeigt) {
            entwuerfe.putIfAbsent(wer, e);
            sag.sag(AuftragSatz.NEUER_PREIS, Einsatz.von("preis", mark.apply(preis)));
            return einstellenJa(figur, e);
        }
        Auftragsbuch.Ergebnis r = e.dienst()
                ? buch.einstellenDienst(wer, e.belohnung(), e.text())
                : buch.einstellen(wer, e.muster(), e.menge(), e.belohnung(), e.text());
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

    /** Ob ein Auftrag ein Dienst ist - die Weiche der Seiten [A24]. */
    static boolean istDienst(Auftrag a) {
        return Auftrag.DIENST.equals(a.art());
    }

    /**
     * Einen Dienst annehmen [A24]: das Buch entscheidet (nie der Geber, genau einer, vor der
     * Frist); es bucht nichts. Wirft der Speicher, ist offen, ob die Zeile schrieb - eigener
     * Satz "vielleicht angenommen", eine Zeile ins Protokoll.
     */
    private Menuetafel annehmen(UUID wer, String figur, Auftrag a, Sager sag) {
        Auftragsbuch.Ergebnis r;
        try {
            r = buch.annehmen(wer, a.id());
        } catch (RuntimeException fehler) {
            klage.accept("Auftragsbrett: Annehmen von Dienst " + a.id() + " durch " + wer
                    + " gestoert - " + fehler.getClass().getSimpleName() + ": "
                    + fehler.getMessage() + "; vielleicht angenommen.");
            sag.sag(AuftragSatz.ANNEHMEN_UNGEWISS, Einsatz.von("nr", a.id()));
            return null;
        }
        if (r.bescheid() == Auftragsbuch.Bescheid.GUT) {
            sag.sag(AuftragSatz.ANGENOMMEN, Einsatz.von("nr", a.id())
                    .mit("belohnung", mark.apply(a.belohnung())));
            // EINE Zeile an den anwesenden Geber [A26]; abwesend steht es unter Meine
            // Auftraege (MEIN_ANGENOMMEN_GEBER) - keine Marke, kein Beitrittsweg.
            gegenseite(a, () -> bote.an(a.geber(), AuftragSatz.AN_GEBER_ANGENOMMEN,
                    Einsatz.von("nr", a.id())));
            return liste(wer, figur, 0);
        }
        return dienstAbsage(sag, wer, a.id(), "Annehmen", r);
    }

    /**
     * Liefern - WARE ZUERST: nehmen, dann buchen. Erfolg: Ware ins Abholfach des Gebers.
     * Absage: genau die genommenen Stapel zurueck. Ungewiss: frisch lesen und danach
     * ausliefern (Lehre ungewiss-heisst-vielleicht-gebucht).
     */
    void liefern(UUID wer, Auftrag a, Rucksack rucksack, Sager sag) {
        // Ein Dienst hat keine Ware [A24]: vor jedem Griff in den Rucksack (muster null).
        if (istDienst(a)) {
            sag.sag(AuftragSatz.UNGUELTIG, Einsatz.keine());
            return;
        }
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
            zumGeber(a, e.auftrag().zustand(), ware.stapel(), e.menge());
            sag.sag(AuftragSatz.GELIEFERT, Einsatz.von("menge", e.menge())
                    .mit("belohnung", mark.apply(e.betrag())));
            return;
        }
        if (e.bescheid() == Auftragsbuch.Bescheid.UNGEWISS) {
            boolean gebucht;
            Auftrag.Zustand gelesen = null;
            try {
                Auftrag frisch = buch.hole(a.id()).orElse(null);
                gebucht = frisch != null && frisch.geliefert() > a.geliefert();
                gelesen = frisch == null ? null : frisch.zustand();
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
                zumGeber(a, gelesen, ware.stapel(), e.menge());
            } else {
                zurueck(wer, a.id(), ware.stapel(), rucksack, sag);
            }
            sag.sag(AuftragSatz.UNGEWISS, Einsatz.keine());
            return;
        }
        zurueck(wer, a.id(), ware.stapel(), rucksack, sag);
        absage(sag, wer, e);
    }

    /**
     * Die gelieferte Ware ins Abholfach des Gebers; ist er da, eine Zeile.
     *
     * @param gelesen der Zustand NACH der Lieferung, den die Zeile meldet (null: unbekannt,
     *     dann bleibt die Marke fuer den Beitritt) [A16]
     */
    private void zumGeber(Auftrag a, Auftrag.Zustand gelesen, List<Abholgut> stapel,
                          int menge) {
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
            buch.gelesen(a.id(), a.geber(), gelesen);
        }
    }

    /**
     * Der Beitrittshinweis [A10, Lehre antwort-als-zustand]: lesen, senden, vermerken - in
     * dieser Folge und je Auftrag. Scheitert das Senden (nicht da, Wurf), bleibt die Marke,
     * und die Zeile kommt beim naechsten Beitritt wieder. Ab {@link #SAMMEL_AB} eine
     * Sammelzeile. Ein Wurf wird gefangen und geklagt: Der Beitritt haengt nie daran.
     * Derselbe Beitritt liefert danach die Hinweise als Nehmer eines Dienstes [A15] - mit
     * eigenem Faenger, damit ein Wurf auf der einen Seite die andere nicht verschluckt.
     */
    void liefereHinweise(UUID wer) {
        try {
            List<Auftrag> warten = buch.ungeleseneFuer(wer);
            if (warten.size() >= SAMMEL_AB) {
                if (bote.an(wer, AuftragSatz.BEITRITT_SAMMEL,
                        Einsatz.von("anzahl", warten.size()))) {
                    warten.forEach(a -> buch.gelesen(a.id(), wer, a.zustand()));
                }
            } else {
                for (Auftrag a : warten) {
                    Hinweis h = hinweisFuerGeber(a);
                    if (bote.an(wer, h.satz(), h.werte())) {
                        buch.gelesen(a.id(), wer, a.zustand());
                    }
                }
            }
        } catch (RuntimeException fehler) {
            klage.accept("Auftragsbrett: Beitrittshinweis fuer " + wer + " nicht zugestellt ("
                    + fehler.getClass().getSimpleName() + ") - er kommt beim naechsten"
                    + " Beitritt wieder.");
        }
        liefereNehmerHinweise(wer);
    }

    /**
     * Die Hinweise fuer den Nehmer eines Dienstes [A15]: lesen, senden, DANN vermerken - und
     * vermerkt wird nur im GELESENEN Zustand, so bleibt eine neuere Entscheidung ungelesen.
     */
    private void liefereNehmerHinweise(UUID nehmer) {
        try {
            List<Auftrag> warten = buch.ungeleseneFuerNehmer(nehmer);
            if (warten.size() >= SAMMEL_AB) {
                if (bote.an(nehmer, AuftragSatz.NEHMER_SAMMEL,
                        Einsatz.von("anzahl", warten.size()))) {
                    warten.forEach(a -> buch.nehmerGelesen(a.id(), nehmer, a.zustand()));
                }
                return;
            }
            for (Auftrag a : warten) {
                Hinweis h = hinweisFuerNehmer(a);
                if (bote.an(nehmer, h.satz(), h.werte())) {
                    buch.nehmerGelesen(a.id(), nehmer, a.zustand());
                }
            }
        } catch (RuntimeException fehler) {
            klage.accept("Auftragsbrett: Beitrittshinweis fuer den Nehmer " + nehmer
                    + " nicht zugestellt (" + fehler.getClass().getSimpleName() + ") - er kommt"
                    + " beim naechsten Beitritt wieder.");
        }
    }

    /** Ein Satz mit seinen eigenen Werten - jeder Hinweis hat andere Platzhalter [A15]. */
    record Hinweis(Satz satz, Einsatz werte) {
    }

    /**
     * Der Satz zu einem wartenden Auftrag des Gebers: abgelaufen - eine Lieferung mit
     * "geliefert von menge", ein Dienst mit eigenem Satz ohne Mengen [A17]; ein Dienst
     * fertig gemeldet (mit der Frist aus {@link Auftragsbuch#abnahmeBis}), abgenommen oder
     * entschieden (mit dem Betrag zurueck); sonst beliefert [A15].
     */
    Hinweis hinweisFuerGeber(Auftrag a) {
        Einsatz nr = Einsatz.von("nr", a.id());
        // Vom Team entfernt [A21]: ZURUECK MIT Vermerk (ein Zurueckziehen des Gebers schreibt
        // keinen und setzt keine Marke) - fuer Liefer- und Dienstauftrag, vor jeder Artweiche.
        if (a.zustand() == Auftrag.Zustand.ZURUECK) {
            String grund = buch.vermerk(a.id());
            if (grund != null && !grund.isBlank()) {
                // Kam schon Ware, nennt ein eigener Satz die Zahl; bei 0 kein Zusatz [A23].
                return a.geliefert() > 0
                        ? new Hinweis(AuftragSatz.BEITRITT_ENTFERNT_WARE,
                                nr.mit("grund", grund).mit("stueck", a.geliefert()))
                        : new Hinweis(AuftragSatz.BEITRITT_ENTFERNT, nr.mit("grund", grund));
            }
        }
        if (a.zustand() == Auftrag.Zustand.ABGELAUFEN) {
            // Die Weiche nach Auftragsart fuer den Ablauf steht NUR hier [A17].
            return Auftrag.DIENST.equals(a.art())
                    ? new Hinweis(AuftragSatz.BEITRITT_DIENST_ABGELAUFEN, nr)
                    : new Hinweis(AuftragSatz.BEITRITT_ABGELAUFEN,
                            nr.mit("geliefert", a.geliefert()).mit("menge", a.menge()));
        }
        if (!Auftrag.DIENST.equals(a.art())) {
            return new Hinweis(AuftragSatz.BEITRITT_GELIEFERT,
                    nr.mit("geliefert", a.geliefert()).mit("menge", a.menge()));
        }
        switch (a.zustand()) {
            case FERTIG -> {
                long tage = tage(buch.abnahmeBis(a));
                return tage == 0L ? new Hinweis(AuftragSatz.BEITRITT_FERTIG_HEUTE, nr)
                        : new Hinweis(AuftragSatz.BEITRITT_FERTIG, nr.mit("tage", tage));
            }
            case ABGENOMMEN -> {
                return abgenommen(a, mark, true);
            }
            case ENTSCHIEDEN -> {
                Auftragsbuch.Teilung t = buch.teilungNachEntscheid(a).orElse(null);
                if (t == null) {
                    return new Hinweis(AuftragSatz.BEITRITT_DIENST, nr);
                }
                return t.geber() == 0L ? new Hinweis(AuftragSatz.BEITRITT_ENTSCHIEDEN_NICHTS, nr)
                        : new Hinweis(AuftragSatz.BEITRITT_ENTSCHIEDEN,
                                nr.mit("betrag", mark.apply(t.geber())));
            }
            default -> {
                return new Hinweis(AuftragSatz.BEITRITT_DIENST, nr);
            }
        }
    }

    /** Der Satz zu einem wartenden Dienst des Nehmers - je Ausgang ein eigener [A15]. */
    Hinweis hinweisFuerNehmer(Auftrag a) {
        Einsatz nr = Einsatz.von("nr", a.id());
        // Vom Team entfernt [A22]: ZURUECK mit Vermerk - der Nehmer verliert den Dienst.
        if (a.zustand() == Auftrag.Zustand.ZURUECK) {
            String grund = buch.vermerk(a.id());
            if (grund != null && !grund.isBlank()) {
                return new Hinweis(AuftragSatz.NEHMER_BEITRITT_ENTFERNT, nr.mit("grund", grund));
            }
        }
        switch (a.zustand()) {
            case ABGENOMMEN -> {
                return abgenommen(a, mark, false);
            }
            case STREIT -> {
                return new Hinweis(AuftragSatz.NEHMER_STREIT, nr);
            }
            case ABGELAUFEN -> {
                return new Hinweis(AuftragSatz.NEHMER_ABGELAUFEN, nr);
            }
            case ENTSCHIEDEN -> {
                Auftragsbuch.Teilung t = buch.teilungNachEntscheid(a).orElse(null);
                if (t == null) {
                    return new Hinweis(AuftragSatz.NEHMER_SONST, nr);
                }
                return t.nehmer() == 0L ? new Hinweis(AuftragSatz.NEHMER_ENTSCHIEDEN_NICHTS, nr)
                        : new Hinweis(AuftragSatz.NEHMER_ENTSCHIEDEN,
                                nr.mit("betrag", mark.apply(t.nehmer())));
            }
            default -> {
                return new Hinweis(AuftragSatz.NEHMER_SONST, nr);
            }
        }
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
            case SELBST -> AuftragSatz.SCHLICHTEN_SELBST;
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
        // Die Grenze 1 [Pruefer 28]: ein eigener Satz statt "1 offene Auftraege" - die EINE
        // Wahlstelle fuer den Ware-Deckel (der Dienst waehlt in hoechstzahlSatz).
        Satz satz = e.bescheid() == Auftragsbuch.Bescheid.HOECHSTZAHL && e.zahl() == 1
                ? AuftragSatz.HOECHSTZAHL_EINS : satz(e.bescheid());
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
            if (istDienst(a)) {
                // Ein Dienst [A24]: kein Muster, ein eigenes Bild; eigener zum Zurueckziehen.
                boolean eigener = a.geber().equals(wer);
                e.add(e(i, eigener ? AuftragSatz.EIGENER_DIENST_NAME : AuftragSatz.DIENST_NAME,
                        eigener ? eigeneDienstErklaerung(a) : dienstErklaerung(a), DIENST_DING,
                        zu((eigener ? ZURUECKZIEHEN : AUFTRAG) + a.id()),
                        Einsatz.von("text", a.text()).mit("rest", mark.apply(a.rest()))
                                .mit("belohnung", mark.apply(a.belohnung()))
                                .mit("tage", tage(a.frist()))));
                continue;
            }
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
            e.add(e(29, AuftragSatz.EINSTELLEN_NAME, AuftragSatz.NEU_ERKLAERUNG,
                    "writable_book", zu(WAHL), Einsatz.keine()));
        } else {
            e.add(e(29, AuftragSatz.GESCHLOSSEN_NAME, AuftragSatz.AUS, "barrier",
                    new Menuetafel.Ziel.Nichts(), Einsatz.keine()));
        }
        e.add(schliessen(31));
        // Nie an auftraege.an: fertig melden und abnehmen laufen auch bei geschlossenem Brett.
        e.add(e(MEINE_FACH, AuftragSatz.MEINE_NAME, AuftragSatz.MEINE_ERKLAERUNG, "book",
                zu(MEINE + 0), Einsatz.keine()));
        if (s + 1 < seiten) {
            e.add(e(35, AuftragSatz.WEITER_NAME, AuftragSatz.WEITER_ERKLAERUNG,
                    "spectral_arrow", zu(LISTE + (s + 1)), Einsatz.keine()));
        }
        return tafel(figur, 4, e);
    }

    /**
     * Meine Auftraege [A25]: die laufenden Dienste des Spielers als Geber oder Nehmer, je Rolle
     * und Zustand ein Satz; Klick: die Detailseite. Unten Blaettern und zurueck zur Liste.
     */
    Menuetafel meine(UUID wer, String figur, int seite) {
        List<Auftrag> meine = buch.laufendeVon(wer);
        int seiten = Math.max(1, (meine.size() + JE_SEITE - 1) / JE_SEITE);
        int s = Math.min(Math.max(0, seite), seiten - 1);
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        if (meine.isEmpty()) {
            e.add(e(13, AuftragSatz.MEINE_LEER_NAME, AuftragSatz.MEINE_LEER_ERKLAERUNG, "paper",
                    new Menuetafel.Ziel.Nichts(), Einsatz.keine()));
        }
        for (int i = 0; i < JE_SEITE && s * JE_SEITE + i < meine.size(); i++) {
            Auftrag a = meine.get(s * JE_SEITE + i);
            Hinweis h = stand(wer, a);
            e.add(e(i, AuftragSatz.DIENST_NAME, h.satz(), DIENST_DING, zu(MEIN + a.id()),
                    h.werte()));
        }
        if (s > 0) {
            e.add(zurueckKnopf(27, MEINE + (s - 1)));
        }
        e.add(zurueckKnopf(31, START));
        if (s + 1 < seiten) {
            e.add(e(35, AuftragSatz.WEITER_NAME, AuftragSatz.WEITER_ERKLAERUNG,
                    "spectral_arrow", zu(MEINE + (s + 1)), Einsatz.keine()));
        }
        return tafel(figur, 4, e);
    }

    /**
     * Der Stand eines meiner Dienste [A25] - die EINE Weiche nach Rolle und Zustand fuer
     * Meine Auftraege und die Detailseite. Die Werte tragen {text} fuer den Namen mit.
     */
    Hinweis stand(UUID wer, Auftrag a) {
        boolean geber = wer.equals(a.geber());
        Einsatz w = Einsatz.von("text", a.text()).mit("belohnung", mark.apply(a.belohnung()));
        return switch (a.zustand()) {
            case ANGENOMMEN -> {
                long tage = tage(a.frist());
                if (tage == 0L) {
                    // Die Frist ist um, der Takt schloss noch nicht [A26].
                    yield new Hinweis(geber ? AuftragSatz.MEIN_ANGENOMMEN_GEBER_UM
                            : AuftragSatz.MEIN_ANGENOMMEN_UM, w);
                }
                yield new Hinweis(geber ? AuftragSatz.MEIN_ANGENOMMEN_GEBER
                        : AuftragSatz.MEIN_ANGENOMMEN, w.mit("tage", tage));
            }
            case FERTIG -> {
                if (!geber) {
                    yield new Hinweis(AuftragSatz.MEIN_FERTIG_NEHMER, w);
                }
                // Dieselbe Frage wie der Knopf [A27]: Frist um = kein [Ablehnen], der Um-Satz.
                yield !ablehnbar(wer, a, buch, uhr.get())
                        ? new Hinweis(AuftragSatz.MEIN_FERTIG_HEUTE, w)
                        : new Hinweis(AuftragSatz.MEIN_FERTIG, w.mit("tage",
                                Math.max(1L, tage(buch.abnahmeBis(a)))));
            }
            default -> new Hinweis(AuftragSatz.MEIN_STREIT, w);
        };
    }

    /**
     * Einer meiner Dienste [A25]: der Stand; der Nehmer eines angenommenen bekommt
     * [Fertig melden], der Geber eines fertigen [Abnehmen] - je zur Ja-Seite.
     */
    Menuetafel mein(UUID wer, String figur, Auftrag a) {
        Hinweis h = stand(wer, a);
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        e.add(e(4, AuftragSatz.DIENST_NAME, h.satz(), DIENST_DING, new Menuetafel.Ziel.Nichts(),
                h.werte()));
        Einsatz belohnung = Einsatz.von("belohnung", mark.apply(a.belohnung()));
        if (a.zustand() == Auftrag.Zustand.ANGENOMMEN && wer.equals(a.nehmer())) {
            e.add(e(Schmiedmenue.FACH_JA, AuftragSatz.FERTIG_NAME, AuftragSatz.FERTIG_ERKLAERUNG,
                    "lime_concrete", zu(FERTIG + a.id()), belohnung));
        } else if (abnehmbar(wer, a)) {
            e.add(e(Schmiedmenue.FACH_JA, AuftragSatz.ABNEHMEN_NAME,
                    AuftragSatz.ABNEHMEN_ERKLAERUNG, "lime_concrete", zu(ABNEHMEN + a.id()),
                    belohnung));
            // Nach der Abnahmefrist kein [Ablehnen] - die Kachel sagt es [A27, Pruefer 25].
            if (ablehnbar(wer, a, buch, uhr.get())) {
                e.add(e(13, AuftragSatz.ABLEHNEN_NAME, AuftragSatz.ABLEHNEN_ERKLAERUNG,
                        "orange_concrete", zu(ABLEHNEN + a.id()), Einsatz.keine()));
            }
        }
        e.add(e(Schmiedmenue.FACH_NEIN, MenueSatz.ORT_NEIN_NAME,
                MenueSatz.ORT_NEIN_ERKLAERUNG, "red_concrete", zu(MEINE + 0), Einsatz.keine()));
        return tafel(figur, 3, e);
    }

    /** Die Ja-Seite des Fertigmeldens [A25]. */
    Menuetafel fertigJa(UUID wer, String figur, Auftrag a) {
        return jaSeite(wer, figur, a, AuftragSatz.FERTIG_NAME, AuftragSatz.FERTIG_ERKLAERUNG,
                FERTIG_JA);
    }

    /** Die Ja-Seite des Abnehmens [A25]. */
    Menuetafel abnehmenJa(UUID wer, String figur, Auftrag a) {
        return jaSeite(wer, figur, a, AuftragSatz.ABNEHMEN_NAME, AuftragSatz.ABNEHMEN_ERKLAERUNG,
                ABNEHMEN_JA);
    }

    private Menuetafel jaSeite(UUID wer, String figur, Auftrag a, Satz name,
                               Satz erklaerung, String ja) {
        Hinweis h = stand(wer, a);
        return tafel(figur, 3, List.of(e(4, AuftragSatz.DIENST_NAME, h.satz(), DIENST_DING,
                        new Menuetafel.Ziel.Nichts(), h.werte()),
                e(13, name, erklaerung, DIENST_DING, new Menuetafel.Ziel.Nichts(),
                        Einsatz.von("belohnung", mark.apply(a.belohnung()))),
                e(Schmiedmenue.FACH_JA, AuftragSatz.JA_NAME, AuftragSatz.JA_ERKLAERUNG,
                        "lime_concrete", zu(ja + a.id()), Einsatz.keine()),
                e(Schmiedmenue.FACH_NEIN, MenueSatz.ORT_NEIN_NAME,
                        MenueSatz.ORT_NEIN_ERKLAERUNG, "red_concrete", zu(MEIN + a.id()),
                        Einsatz.keine())));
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

    /** Das Bild eines Dienstes in allen Seiten [A24] - ein Dienst hat kein Muster. */
    static final String DIENST_DING = "writable_book";

    /** Die Wahlseite des Einstellens [A24]: Ware (der Weg von A9) oder Dienst. */
    Menuetafel wahl(String figur) {
        return tafel(figur, 3, List.of(
                e(11, AuftragSatz.WAHL_WARE_NAME, AuftragSatz.EINSTELLEN_ERKLAERUNG, "chest",
                        zu(EINSTELLEN), Einsatz.keine()),
                e(15, AuftragSatz.WAHL_DIENST_NAME, AuftragSatz.WAHL_DIENST_ERKLAERUNG,
                        DIENST_DING, zu(DIENST_NEU), Einsatz.keine()),
                zurueckKnopf(22, START)));
    }

    /** Die Erklaerung eines fremden Dienstes: noch N Tage - oder die Frist ist um [A26]. */
    private Satz dienstErklaerung(Auftrag a) {
        return tage(a.frist()) == 0L ? AuftragSatz.DIENST_UM_ERKLAERUNG
                : AuftragSatz.DIENST_ERKLAERUNG;
    }

    /** Die Erklaerung des eigenen Dienstes: noch N Tage - oder die Laufzeit ist um [A27]. */
    private Satz eigeneDienstErklaerung(Auftrag a) {
        return tage(a.frist()) == 0L ? AuftragSatz.EIGENER_DIENST_UM_ERKLAERUNG
                : AuftragSatz.EIGENER_DIENST_ERKLAERUNG;
    }

    /** Die Infokachel eines Dienstes: Text, Belohnung, Frist [A24]. */
    private Menuetafel.Eintrag dienstKachel(Auftrag a) {
        return e(4, AuftragSatz.DIENST_NAME, dienstErklaerung(a), DIENST_DING,
                new Menuetafel.Ziel.Nichts(), Einsatz.von("text", a.text())
                        .mit("belohnung", mark.apply(a.belohnung()))
                        .mit("tage", tage(a.frist())));
    }

    /**
     * Ein Dienst am Brett [A24]: Text, Belohnung, Frist; fuer jeden ausser dem Geber der
     * Knopf [Annehmen] zur Ja-Seite. Nie LIEFERN - ein Dienst hat keine Ware.
     */
    Menuetafel dienst(UUID wer, String figur, Auftrag a) {
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        e.add(dienstKachel(a));
        if (!a.geber().equals(wer)) {
            e.add(e(Schmiedmenue.FACH_JA, AuftragSatz.ANNEHMEN_NAME,
                    AuftragSatz.ANNEHMEN_ERKLAERUNG, "lime_concrete", zu(ANNEHMEN + a.id()),
                    Einsatz.von("belohnung", mark.apply(a.belohnung()))));
        }
        e.add(e(Schmiedmenue.FACH_NEIN, MenueSatz.ORT_NEIN_NAME,
                MenueSatz.ORT_NEIN_ERKLAERUNG, "red_concrete", zu(START), Einsatz.keine()));
        return tafel(figur, 3, e);
    }

    /** Die Ja-Seite des Annehmens [A24]: verbindlich; die Belohnung kommt nach der Abnahme. */
    Menuetafel annehmenJa(String figur, Auftrag a) {
        // Die Fertig-Frist [A26]: das Fruehere aus Annahme plus N Tage und der Laufzeit -
        // dieselbe Rechnung wie die Ablage (LEAST); ohne Frist der Satz von A24.
        Instant bis = buch.fertigBis();
        long tage = bis == null ? 0L : tage(bis.isBefore(a.frist()) ? bis : a.frist());
        Einsatz w = Einsatz.von("belohnung", mark.apply(a.belohnung()));
        return tafel(figur, 3, List.of(dienstKachel(a),
                e(13, AuftragSatz.ANNEHMEN_NAME, tage == 0L ? AuftragSatz.ANNEHMEN_ERKLAERUNG
                        : AuftragSatz.ANNEHMEN_FRIST_ERKLAERUNG, DIENST_DING,
                        new Menuetafel.Ziel.Nichts(), tage == 0L ? w : w.mit("tage", tage)),
                e(Schmiedmenue.FACH_JA, AuftragSatz.JA_NAME, AuftragSatz.JA_ERKLAERUNG,
                        "lime_concrete", zu(ANNEHMEN_JA + a.id()), Einsatz.keine()),
                e(Schmiedmenue.FACH_NEIN, MenueSatz.ORT_NEIN_NAME,
                        MenueSatz.ORT_NEIN_ERKLAERUNG, "red_concrete", zu(START),
                        Einsatz.keine())));
    }

    /** Die Ja-Seite des Zurueckziehens: der Rest kommt zurueck, die Gebuehr nicht. */
    Menuetafel zurueckJa(String figur, Auftrag a) {
        Menuetafel.Eintrag kachel;
        if (istDienst(a)) {
            kachel = e(4, AuftragSatz.DIENST_NAME, AuftragSatz.ZURUECKZIEHEN_ERKLAERUNG,
                    DIENST_DING, new Menuetafel.Ziel.Nichts(), Einsatz.von("text", a.text())
                            .mit("rest", mark.apply(a.rest())));
        } else {
            Bild b = bild.apply(a.muster());
            kachel = e(4, AuftragSatz.ZURUECKZIEHEN_NAME, AuftragSatz.ZURUECKZIEHEN_ERKLAERUNG,
                    b.ding(), new Menuetafel.Ziel.Nichts(), Einsatz.von("menge",
                            a.menge()).mit("ware", b.name())
                            .mit("rest", mark.apply(a.rest())));
        }
        return tafel(figur, 3, List.of(
                kachel,
                e(Schmiedmenue.FACH_JA, MenueSatz.ORT_JA_NAME, AuftragSatz.JA_ERKLAERUNG,
                        "lime_concrete", zu(ZURUECKZIEHEN_JA + a.id()),
                        Einsatz.von("preis", mark.apply(a.rest()))),
                e(Schmiedmenue.FACH_NEIN, MenueSatz.ORT_NEIN_NAME,
                        MenueSatz.ORT_NEIN_ERKLAERUNG, "red_concrete", zu(START),
                        Einsatz.keine())));
    }

    /** Die Ja-Seite des Einstellens: Belohnung + Gebuehr, Ja mit dem Preis, Text-Knopf. */
    Menuetafel einstellenJa(String figur, Entwurf entwurf) {
        long gebuehr = buch.gebuehr(entwurf.belohnung());
        long preis = Math.addExact(entwurf.belohnung(), gebuehr);
        if (entwurf.dienst()) {
            // Ein Dienst [A24]: sein Text statt Menge und Ware, kein Text-Knopf (der Text kam
            // schon als Pflicht).
            return tafel(figur, 3, List.of(
                    e(4, AuftragSatz.DIENST_NAME, AuftragSatz.BESTAETIGUNG_ERKLAERUNG,
                            DIENST_DING, new Menuetafel.Ziel.Nichts(), Einsatz.von("text",
                                    entwurf.text())
                                    .mit("belohnung", mark.apply(entwurf.belohnung()))
                                    .mit("gebuehr", mark.apply(gebuehr))
                                    .mit("tage", buch.werte().laufzeitTage())),
                    e(Schmiedmenue.FACH_JA, MenueSatz.ORT_JA_NAME, AuftragSatz.JA_ERKLAERUNG,
                            "lime_concrete", zu(EINSTELLEN_JA + preis),
                            Einsatz.von("preis", mark.apply(preis))),
                    e(Schmiedmenue.FACH_NEIN, MenueSatz.ORT_NEIN_NAME,
                            MenueSatz.ORT_NEIN_ERKLAERUNG, "red_concrete", zu(START),
                            Einsatz.keine())));
        }
        Bild b = bild.apply(entwurf.muster());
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
