package de.freimarken.paper;

import de.freimarken.kern.Wappen;
import de.freimarken.kern.Wappenbuch;
import de.freimarken.kern.Wappenwerte;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.LongFunction;
import java.util.function.ObjLongConsumer;
import java.util.function.Supplier;

/**
 * Das Schildwappen beim Ruestungsschmied [09.12.2026, A18, E6]: das eingetragene Wappen
 * auf den Schild in der Haupthand, in Goldmark (Grund WAPPEN, Preis
 * {@code wappen.schildwappen}). Die Regel und das Geld stehen im {@link Wappenbuch}
 * ({@code bieteSchild}/{@code schild}); hier stehen der Knopf, die Ja-Seite und die
 * Reihenfolge am Klick - rein, ohne Server.
 *
 * <p><b>Der Knopf</b> steht nur beim Ruestungsschmied. Er ist grau mit Grund, wenn kein
 * Schild in der Haupthand liegt, der Schild eine Leihgabe ist, schon ein Bild oder eine
 * Gravur traegt, kein Wappen eingetragen ist oder die Wappenrolle aus ist.
 *
 * <p><b>Die Ja-Seite</b> ({@link #JA}) merkt das Angebot im Buch und den Abdruck des
 * Schildes (Fach, Menge, ganzes Stueck). Der Ja-Knopf fuehrt auf
 * {@code wappen-auftragen:<preis>}: Weicht der Preis ab, gibt es eine neue Ja-Seite.
 *
 * <p><b>Am Klick</b>: erst den Schild FRISCH lesen (dasselbe Stueck in derselben Hand),
 * dann der Zug, dann die Meta. Ist die Zahlung ungewiss, bleibt der Schild, wie er ist, und
 * der Satz sagt "vielleicht gebucht"; der Schmied nimmt dann eine Weile nichts an [A19].
 */
final class Wappenschild {

    /** Die Ja-Seite - beginnt mit "ja-", das Menue klingt dann wie eine Bestaetigung. */
    static final String JA = "ja-wappen";
    /** Der Klick auf Ja: {@code wappen-auftragen:<preis>}. */
    static final String AUFTRAGEN = "wappen-auftragen:";
    /** Das Fach des Knopfs auf der Startseite des Ruestungsschmieds. */
    static final int FACH = 26;
    /** Die Gruppe des Ruestungsschmieds ({@link Schmiedarten}). */
    static final String GRUPPE = "ruestung";
    private static final String ZAHL = "[0-9]{1,18}";

    /**
     * Der Gegenstand in der Haupthand, wie das Schildwappen ihn sieht.
     *
     * @param art      Material ohne Namensraum, {@code null} = leere Hand
     * @param verziert ob der Schild schon eine Grundfarbe oder Muster traegt
     * @param graviert ob er die Gravurmarke traegt
     * @param abdruck  Fach, Menge und das ganze Stueck als Text - gleich heisst DERSELBE
     */
    record Schild(String art, boolean leihgabe, boolean verziert, boolean graviert,
                  String abdruck) {

        static final Schild LEER = new Schild(null, false, false, false, "");
    }

    /** Warum der Knopf grau ist - oder GUT. */
    enum Stand {
        GUT, AUS, OHNE_SCHILD, LEIHGABE, VERZIERT, OHNE_WAPPEN
    }

    /** Die Naht zu Bukkit - Lesen und Schreiben des Schildes. */
    interface Naht {

        /** Der Gegenstand in der Haupthand. */
        Schild lies(org.bukkit.entity.Player wer);

        /** Legt das Wappen auf den Schild in der Haupthand (Grundfarbe, Muster, Lore). */
        void trage(org.bukkit.entity.Player wer, Wappen wappen);
    }

    private final Wappenbuch buch;
    private final Supplier<Wappenwerte> werte;
    private final LongFunction<String> gold;
    private final Wappenmenue woerter;
    private final Consumer<String> klage;
    /** Der Abdruck des Schildes der Ja-Seite je Spieler. */
    private final Map<UUID, String> abdruecke = new ConcurrentHashMap<>();

    /**
     * @param gold    ein Betrag in Goldmark als Text ({@code sprache::goldmark})
     * @param woerter das Menue der Wappenrolle - fuer Farb- und Zeichenwoerter der Vorschau
     * @param klage   eine Zeile ins Protokoll (Stoerung; die ungewisse Zahlung geht an den Haken)
     */
    Wappenschild(Wappenbuch buch, Supplier<Wappenwerte> werte, LongFunction<String> gold,
                 Wappenmenue woerter, Consumer<String> klage) {
        this.buch = java.util.Objects.requireNonNull(buch, "buch");
        this.werte = java.util.Objects.requireNonNull(werte, "werte");
        this.gold = java.util.Objects.requireNonNull(gold, "gold");
        this.woerter = java.util.Objects.requireNonNull(woerter, "woerter");
        this.klage = java.util.Objects.requireNonNull(klage, "klage");
    }

    /** Ob diese Seite dem Schildwappen gehoert. */
    static boolean istSeite(String seite) {
        return seite != null && (seite.equals(JA) || seite.startsWith(AUFTRAGEN));
    }

    /** Der Stand fuer den Knopf - rein. */
    static Stand stand(Wappenwerte w, boolean eingetragen, Schild s) {
        if (!w.an()) {
            return Stand.AUS;
        }
        if (s == null || !"shield".equals(s.art())) {
            return Stand.OHNE_SCHILD;
        }
        if (s.leihgabe()) {
            return Stand.LEIHGABE;
        }
        if (s.verziert() || s.graviert()) {
            return Stand.VERZIERT;
        }
        return eingetragen ? Stand.GUT : Stand.OHNE_WAPPEN;
    }

    private Stand stand(UUID wer, Schild s) {
        return stand(werte.get(), buch.eingetragen(wer).isPresent(), s);
    }

    /** Der Grund eines grauen Knopfs. */
    static Satz grund(Stand st) {
        return switch (st) {
            case AUS -> WappenSatz.SCHILD_AUS;
            case OHNE_SCHILD -> WappenSatz.SCHILD_OHNE_SCHILD;
            case LEIHGABE -> WappenSatz.SCHILD_LEIHGABE;
            case VERZIERT -> WappenSatz.SCHILD_VERZIERT;
            case OHNE_WAPPEN -> WappenSatz.SCHILD_OHNE_WAPPEN;
            case GUT -> throw new IllegalArgumentException("GUT hat keinen Grund");
        };
    }

    /** Der Knopf auf der Startseite des Ruestungsschmieds - grau mit Grund oder zur Ja-Seite. */
    Menuetafel.Eintrag knopf(UUID wer, Schild s) {
        Stand st;
        try {
            st = stand(wer, s);
        } catch (RuntimeException fehler) {
            klage.accept("Schildwappen: Knopf fuer " + wer + " - "
                    + fehler.getClass().getSimpleName() + ": " + fehler.getMessage());
            st = Stand.AUS;
        }
        if (st == Stand.GUT) {
            return new Menuetafel.Eintrag(FACH, WappenSatz.SCHILD_NAME,
                    WappenSatz.SCHILD_ERKLAERUNG, "shield", new Menuetafel.Ziel.Seite(JA),
                    Einsatz.von("preis", gold.apply(werte.get().schildwappen())));
        }
        return new Menuetafel.Eintrag(FACH, WappenSatz.SCHILD_NICHT_NAME, grund(st),
                "gray_dye", new Menuetafel.Ziel.Nichts(), Einsatz.keine());
    }

    /**
     * Eine Seite des Schildwappens - oder {@code null}, wenn eine Absage oder die Antwort im
     * Chat steht (der Aufrufer schliesst dann das Menue).
     *
     * @param jetzt der Schild in der Haupthand, eben FRISCH gelesen
     * @param trage legt das Wappen auf den Schild - erst nach der Buchung gerufen
     * @param ungewiss nach einer ungewissen Zahlung gerufen (Stoerung, Preis): die EINE
     *                 Wartesperre des Schmieds samt Protokollzeile [A19]
     * @param start die Startseite des Ruestungsschmieds
     */
    Menuetafel seite(UUID wer, String figur, String seite, Schild jetzt, Consumer<Wappen> trage,
                     Wappenmenue.Sager sag, ObjLongConsumer<Throwable> ungewiss,
                     Supplier<Menuetafel> start) {
        if (JA.equals(seite)) {
            if (stand(wer, jetzt) != Stand.GUT) {
                return start.get();
            }
            Wappenbuch.Entscheid a = buch.bieteSchild(wer);
            if (a.bescheid() != Wappenbuch.Bescheid.ANGEBOT) {
                return absage(sag, wer, a);
            }
            if (!woerter.legbar(a.wappen().orElseThrow())) {
                sage(sag, Wappenbuch.Bescheid.UNBEKANNT, 0L);
                return null;
            }
            abdruecke.put(wer, jetzt.abdruck());
            return ja(figur, a);
        }
        if (seite == null || !seite.startsWith(AUFTRAGEN)) {
            return start.get();
        }
        String zahl = seite.substring(AUFTRAGEN.length());
        if (!zahl.matches(ZAHL)) {
            return start.get();
        }
        // ERST der Schild: dasselbe Stueck in derselben Hand wie auf der Ja-Seite.
        String gemerkt = abdruecke.get(wer);
        boolean gleich = gemerkt != null && stand(wer, jetzt) == Stand.GUT
                && gemerkt.equals(jetzt.abdruck());
        // DANN der Zug.
        Wappenbuch.Entscheid a = buch.schild(wer, Long.parseLong(zahl), gleich);
        switch (a.bescheid()) {
            case SCHILD_BEZAHLT -> {
                abdruecke.remove(wer);
                // DANN die Meta.
                trage.accept(a.wappen().orElseThrow());
                sage(sag, a.bescheid(), a.preis());
                return null;
            }
            case NEUES_ANGEBOT -> {
                sage(sag, a.bescheid(), a.preis());
                if (stand(wer, jetzt) != Stand.GUT
                        || !woerter.legbar(a.wappen().orElseThrow())) {
                    return start.get();
                }
                abdruecke.put(wer, jetzt.abdruck());
                return ja(figur, a);
            }
            case ZAHLUNG_UNGEWISS -> {
                // Vielleicht gebucht: der Schild bleibt, wie er ist; nichts wiederholen. Die
                // Wartesperre des Schmieds haelt einen sofortigen zweiten Kauf auf [A19].
                abdruecke.remove(wer);
                ungewiss.accept(a.stoerung().orElseThrow(), a.preis());
                sage(sag, a.bescheid(), a.preis());
                return null;
            }
            default -> {
                return absage(sag, wer, a);
            }
        }
    }

    /** Die Ja-Seite: der Schild mit dem Wappen als Vorschau, Ja mit dem gemerkten Preis. */
    private Menuetafel ja(String figur, Wappenbuch.Entscheid a) {
        Wappen w = a.wappen().orElseThrow();
        long betrag = a.preis();
        return new Menuetafel(SchmiedSatz.MENUE_TITEL, 3, List.of(
                new Menuetafel.Eintrag(Schmiedmenue.FACH_STUECK, WappenSatz.SCHILD_VORSCHAU_NAME,
                        WappenSatz.EINGETRAGEN_ERKLAERUNG, "shield", new Menuetafel.Ziel.Nichts(),
                        Einsatz.von("grund", woerter.grundwort(w)).mit("zeichen",
                                woerter.zeichen(w))),
                new Menuetafel.Eintrag(Schmiedmenue.FACH_JA, MenueSatz.ORT_JA_NAME,
                        WappenSatz.JA_ERKLAERUNG, "lime_concrete",
                        new Menuetafel.Ziel.Seite(AUFTRAGEN + betrag),
                        Einsatz.von("preis", gold.apply(betrag))),
                new Menuetafel.Eintrag(Schmiedmenue.FACH_NEIN, MenueSatz.ORT_NEIN_NAME,
                        MenueSatz.ORT_NEIN_ERKLAERUNG, "red_concrete",
                        new Menuetafel.Ziel.Seite(Schmiedmenue.START), Einsatz.keine())),
                Einsatz.von("name", figur));
    }

    private void sage(Wappenmenue.Sager sag, Wappenbuch.Bescheid b, long preis) {
        Satz satz = Wappenmenue.satz(b);
        sag.sag(satz, satz.platzhalter().contains("preis")
                ? Einsatz.von("preis", gold.apply(preis)) : Einsatz.keine());
    }

    private Menuetafel absage(Wappenmenue.Sager sag, UUID wer, Wappenbuch.Entscheid a) {
        a.stoerung().ifPresent(fehler -> klage.accept("Schildwappen: " + a.bescheid()
                + " fuer " + wer + " - " + fehler.getClass().getSimpleName() + ": "
                + fehler.getMessage()));
        sage(sag, a.bescheid(), a.preis());
        return null;
    }

    /**
     * Die Bukkit-Naht. {@code muster} ist dasselbe Wappenbanner wie beim Banner; die Muster
     * legt {@link Wappenbanner#legeMuster} - dieselbe Rechnung, keine zweite.
     */
    static Naht ueberBukkit(Wappenbanner<org.bukkit.block.banner.PatternType> muster,
                            Sprache sprache) {
        return new Naht() {
            @Override
            public Schild lies(org.bukkit.entity.Player wer) {
                org.bukkit.inventory.ItemStack stueck = wer.getInventory().getItemInMainHand();
                if (stueck.isEmpty()) {
                    return Schild.LEER;
                }
                org.bukkit.inventory.meta.ItemMeta bauplan = stueck.getItemMeta();
                boolean verziert = bauplan instanceof org.bukkit.inventory.meta.ShieldMeta s
                        && (s.getBaseColor() != null || s.numberOfPatterns() > 0);
                boolean graviert = bauplan != null && bauplan.getPersistentDataContainer()
                        .has(SchmiedBefehle.GRAVURMARKE);
                String abdruck = wer.getInventory().getHeldItemSlot() + ":" + stueck.getAmount()
                        + ":" + java.util.Base64.getEncoder().encodeToString(
                        stueck.serializeAsBytes());
                return new Schild(stueck.getType().getKey().getKey(),
                        Leihgaben.istLeihgabe(stueck), verziert, graviert, abdruck);
            }

            @Override
            public void trage(org.bukkit.entity.Player wer, Wappen wappen) {
                org.bukkit.inventory.ItemStack stueck = wer.getInventory().getItemInMainHand();
                if (!(stueck.getItemMeta() instanceof org.bukkit.inventory.meta.ShieldMeta meta)) {
                    throw new IllegalStateException("Kein Schild in der Haupthand");
                }
                meta.setBaseColor(org.bukkit.DyeColor.valueOf(
                        wappen.grund().toUpperCase(java.util.Locale.ROOT)));
                Wappenbanner.legeMuster(meta, muster, wappen);
                Wappenbanner.markiere(meta.getPersistentDataContainer(),
                        wer.getUniqueId().toString());
                meta.lore(sprache.bau(WappenSatz.BANNER_LORE, 1L,
                        Einsatz.von("name", wer.getName())));
                stueck.setItemMeta(meta);
            }
        };
    }
}
