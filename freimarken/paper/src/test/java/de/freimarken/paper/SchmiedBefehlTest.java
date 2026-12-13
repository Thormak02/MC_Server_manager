package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Goldkasse;
import de.freimarken.kern.Gravurbuch;
import de.freimarken.kern.Gravurwerte;
import de.freimarken.kern.Kasse;
import de.freimarken.kern.Schmiedebuch;
import de.freimarken.kern.Schmiedewerte;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.SpeicherVerzierungen;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Verzierungsbuch;
import de.freimarken.kern.Verzierungswerte;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der Schmied ueber die Naht [07.12.2026, C2]: Preis, Absagen, gebundener Preis,
 * Theke-Reichweite und der Klick, der den Amboss nicht oeffnet. Jede Absage wird am
 * ABBUCHEN beobachtet - die Mitschrift schreibt VOR dem Aufruf.
 */
@DisplayName("Schmied: /schmied und die Theke")
class SchmiedBefehlTest {

    private static <T> T attrappe(Class<T> art, java.lang.reflect.InvocationHandler wer) {
        return art.cast(Proxy.newProxyInstance(SchmiedBefehlTest.class.getClassLoader(),
                new Class<?>[] {art}, wer));
    }

    private static Object standard(Object selbst, java.lang.reflect.Method m, Object[] a) {
        return switch (m.getName()) {
            case "equals" -> selbst == a[0];
            case "hashCode" -> System.identityHashCode(selbst);
            case "toString" -> m.getDeclaringClass().getSimpleName();
            default -> {
                Class<?> r = m.getReturnType();
                if (r == boolean.class) {
                    yield false;
                }
                if (r == int.class) {
                    yield 0;
                }
                if (r == long.class) {
                    yield 0L;
                }
                yield null;
            }
        };
    }

    private static final World ALTFURT = attrappe(World.class, SchmiedBefehlTest::standard);
    private static final World ANDERE = attrappe(World.class, SchmiedBefehlTest::standard);
    private static final Jagdliste.Knopf THEKE = new Jagdliste.Knopf(93, -54, 23);
    /** Eigene Zahlen, nicht die Vorgabe. */
    private static final Schmiedewerte WERTE = new Schmiedewerte(true, 6, 2L, 10L,
            List.of(new Schmiedewerte.Aufschlag("netherite_*", 150)), 5_000L);

    /** Die Kasse mit Mitschrift - geschrieben VOR dem Aufruf. */
    private static final class Mitschrift implements Kasse {
        final SpeicherKasse innen;
        final List<String> abbuchungen = new ArrayList<>();

        Mitschrift(long start) {
            innen = new SpeicherKasse(start);
        }

        @Override
        public long guthaben(UUID spieler) {
            return innen.guthaben(spieler);
        }

        @Override
        public boolean eroeffne(UUID spieler) {
            return innen.eroeffne(spieler);
        }

        @Override
        public boolean abbuchen(UUID spieler, long betrag, Buchungsgrund grund) {
            abbuchungen.add(betrag + " " + grund);
            return innen.abbuchen(spieler, betrag, grund);
        }

        @Override
        public void gutschreiben(UUID spieler, long betrag, Buchungsgrund grund) {
            innen.gutschreiben(spieler, betrag, grund);
        }

        @Override
        public List<de.freimarken.kern.Buchung> verlauf(UUID spieler, int hoechstens) {
            return innen.verlauf(spieler, hoechstens);
        }

        @Override
        public long summeSeit(UUID spieler, java.time.Instant ab, Buchungsgrund grund) {
            return innen.summeSeit(spieler, ab, grund);
        }
    }

    /** Die Naht: was in der Hand liegt und wo der Spieler steht. */
    private static final class Probenaht implements SchmiedBefehle.Naht {
        Schmiedebuch.Stueck stueck = Schmiedebuch.Stueck.leer(0);
        SchmiedBefehle.Ort ort = new SchmiedBefehle.Ort(ALTFURT, 93.5, -53.0, 25.5);
        int repariert;
        int zurueck;

        @Override
        public Schmiedebuch.Stueck lies(Player wer) {
            return stueck;
        }

        @Override
        public SchmiedBefehle.Ort ort(Player wer) {
            return ort;
        }

        @Override
        public void repariere(Player wer) {
            repariert++;
            stueck = new Schmiedebuch.Stueck(stueck.art(), stueck.hoechst(), 0,
                    stueck.unzerbrechlich(), stueck.leihgabe(), stueck.werkzeug(),
                    stueck.zaehler(), stueck.platz());
        }

        @Override
        public void setzeZaehlerZurueck(Player wer) {
            zurueck++;
        }

        Verzierungsbuch.Stueck zier = Verzierungsbuch.Stueck.leer(0);
        int vorrat;
        boolean kennt = true;
        boolean mitglied;
        /** Je Anbringen "muster material gegenstand" - genau ein Stueck je Zeile. */
        final List<String> verziert = new ArrayList<>();
        int entziert;

        @Override
        public Verzierungsbuch.Stueck liesZier(Player wer) {
            return zier;
        }

        @Override
        public boolean kennt(String muster, String material) {
            return kennt;
        }

        @Override
        public int vorrat(Player wer, String gegenstand) {
            return vorrat;
        }

        @Override
        public void verziere(Player wer, String muster, String material, String gegenstand) {
            verziert.add(muster + " " + material + " " + gegenstand);
            vorrat--;
            zier = new Verzierungsbuch.Stueck(zier.art(), zier.ruestung(), zier.leihgabe(),
                    muster, material, zier.platz());
        }

        @Override
        public void entziere(Player wer) {
            entziert++;
            zier = new Verzierungsbuch.Stueck(zier.art(), zier.ruestung(), zier.leihgabe(),
                    null, null, zier.platz());
        }

        @Override
        public boolean mitglied(Player wer) {
            return mitglied;
        }

        /** Die Hand, wie die Gravur sie sieht - eigenes Feld, ab Werk leer. */
        Gravurbuch.Stueck gravur = Gravurbuch.Stueck.leer(0);
        /** Je Gravur der Name, wie er gesetzt wurde, und die Zeile darunter. */
        final List<Component> namen = new ArrayList<>();
        final List<Component> zeilen = new ArrayList<>();
        int entgraviert;

        @Override
        public Gravurbuch.Stueck liesGravur(Player wer) {
            return gravur;
        }

        @Override
        public void graviere(Player wer, Component name, Component zeile, UUID von) {
            namen.add(name);
            zeilen.add(zeile);
            gravur = new Gravurbuch.Stueck(gravur.art(), gravur.hoechst(), gravur.leihgabe(),
                    gravur.werkzeug(), true, true, gravur.platz());
        }

        /** Spezialwerkzeuge [J5a]: Platz, gelieferte Marken, Marke in der Hand. */
        boolean platz = true;
        final List<String> gegeben = new ArrayList<>();
        String marke;
        int entfernt;

        @Override
        public boolean platz(Player wer) {
            return platz;
        }

        @Override
        public void gib(Player wer, String m, String aussehen, String name, String text) {
            gegeben.add(m + " " + aussehen);
        }

        @Override
        public String marke(Player wer) {
            return marke;
        }

        @Override
        public void entferneHand(Player wer, String m) {
            if (m.equals(marke)) {
                entfernt++;
                marke = null;
            }
        }

        @Override
        public void entgraviere(Player wer) {
            entgraviert++;
            gravur = new Gravurbuch.Stueck(gravur.art(), gravur.hoechst(), gravur.leihgabe(),
                    gravur.werkzeug(), false, false, gravur.platz());
        }
    }

    private static Player spieler(boolean recht, List<Component> post) {
        UUID kennung = UUID.randomUUID();
        return attrappe(Player.class, (selbst, m, a) -> switch (m.getName()) {
            case "hasPermission" -> recht;
            case "getUniqueId" -> kennung;
            case "getName" -> "Anna";
            case "sendMessage" -> {
                if (a != null && a.length == 1 && a[0] instanceof Component c) {
                    post.add(c);
                }
                yield null;
            }
            default -> standard(selbst, m, a);
        });
    }

    private static String text(List<Component> zeilen) {
        return Sprachprobe.nurText(Component.join(JoinConfiguration.newlines(), zeilen));
    }

    private final Sprache sprache = Sprachprobe.spracheAusDemJar();
    private final Probenaht naht = new Probenaht();

    private static final org.bukkit.permissions.Permissible TRAEGER =
            attrappe(org.bukkit.permissions.Permissible.class, SchmiedBefehlTest::standard);
    /** Eigene Zahlen fuer die Verzierung, nicht die Vorgabe. */
    private static final Verzierungswerte ZIER = new Verzierungswerte(200L, 80L,
            java.util.Map.of("iron", 0L, "diamond", 300L), java.util.Map.of(
                    "dune", new Verzierungswerte.Muster("dune", Verzierungswerte.Waehrung.MARK,
                            4_000L, false),
                    "vex", new Verzierungswerte.Muster("vex", Verzierungswerte.Waehrung.GOLDMARK,
                            9L, false),
                    "sentry", new Verzierungswerte.Muster("sentry",
                            Verzierungswerte.Waehrung.MARK, 0L, false),
                    "eye", new Verzierungswerte.Muster("eye", Verzierungswerte.Waehrung.MARK,
                            0L, true)));
    /** Die Goldmark mit Mitschrift - ohne Startguthaben. */
    private final Mitschrift gold = new Mitschrift(0L);
    private final SpeicherVerzierungen ablage = new SpeicherVerzierungen();

    private Verzierungsbuch zier(Kasse kasse) {
        return new Verzierungsbuch(ablage, kasse, new Goldkasse(gold), new Speicherzug(),
                () -> ZIER, java.time.Instant::now);
    }

    /** Eigene Zahlen fuer die Gravur, nicht die Vorgabe. */
    private static final Gravurwerte GRAVUR = new Gravurwerte(1_000L, 200L, 12,
            java.util.Map.of("white", 0L, "gold", 300L));
    /** Die Uhr der Ungewiss-Sperre, in Millisekunden. */
    private long jetzt = 5_000_000L;

    private SchmiedBefehle schmied(Kasse kasse) {
        return new SchmiedBefehle(new Schmiedebuch(kasse, () -> WERTE), zier(kasse),
                new Gravurbuch(kasse, () -> GRAVUR), ALTFURT, THEKE, naht, sprache,
                Logger.getAnonymousLogger(), () -> jetzt);
    }

    /** Eine Kasse, die beim Abbuchen ungewiss wirft - die Mitschrift zaehlt den Aufruf. */
    private static final class Ungewisse extends Mitschrift2 {
        Ungewisse() {
            super(100_000L);
        }

        @Override
        public boolean abbuchen(UUID spieler, long betrag, Buchungsgrund grund) {
            abbuchungen.add(betrag + " " + grund);
            throw new de.freimarken.kern.Zug.Ungewiss(new RuntimeException("Netz"));
        }
    }

    /** Die Mitschrift zum Ableiten - die erste ist final. */
    private static class Mitschrift2 implements Kasse {
        final SpeicherKasse innen;
        final List<String> abbuchungen = new ArrayList<>();

        Mitschrift2(long start) {
            innen = new SpeicherKasse(start);
        }

        @Override
        public long guthaben(UUID spieler) {
            return innen.guthaben(spieler);
        }

        @Override
        public boolean eroeffne(UUID spieler) {
            return innen.eroeffne(spieler);
        }

        @Override
        public boolean abbuchen(UUID spieler, long betrag, Buchungsgrund grund) {
            abbuchungen.add(betrag + " " + grund);
            return innen.abbuchen(spieler, betrag, grund);
        }

        @Override
        public void gutschreiben(UUID spieler, long betrag, Buchungsgrund grund) {
            innen.gutschreiben(spieler, betrag, grund);
        }

        @Override
        public List<de.freimarken.kern.Buchung> verlauf(UUID spieler, int hoechstens) {
            return innen.verlauf(spieler, hoechstens);
        }

        @Override
        public long summeSeit(UUID spieler, java.time.Instant ab, Buchungsgrund grund) {
            return innen.summeSeit(spieler, ab, grund);
        }
    }

    @Test
    @DisplayName("Ungewiss: 60 s nimmt der Schmied nichts an, die Kasse wird nicht gefragt;"
            + " die Protokollzeile nennt Gegenstand und Preis")
    void ungewissSperrt() {
        Ungewisse kasse = new Ungewisse();
        List<String> zeilen = new ArrayList<>();
        Logger mit = Logger.getAnonymousLogger();
        mit.setUseParentHandlers(false);
        mit.addHandler(new java.util.logging.Handler() {
            @Override
            public void publish(java.util.logging.LogRecord satz) {
                zeilen.add(satz.getMessage());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        SchmiedBefehle s = new SchmiedBefehle(new Schmiedebuch(kasse, () -> WERTE),
                zier(kasse), new Gravurbuch(kasse, () -> GRAVUR), ALTFURT, THEKE, naht,
                sprache, mit, () -> jetzt);
        Player anna = spieler(true, new ArrayList<>());
        naht.stueck = stueck("diamond_pickaxe", 1_561, 1_561);
        s.biete(anna, Schmiedebuch.Tat.REPARATUR);
        assertTrue(text(s.bezahle(anna, Schmiedebuch.Tat.REPARATUR)).contains("liess sich"));
        assertEquals(List.of("3122 SCHMIED_REPARATUR"), kasse.abbuchungen);
        assertEquals(1, zeilen.size(), zeilen.toString());
        assertTrue(zeilen.get(0).contains("REPARATUR diamond_pickaxe zu 3122 Mark fuer Anna"),
                zeilen.get(0));
        jetzt += SchmiedBefehle.UNGEWISS_SPERRE_MS - 1L;
        String warte = text(s.biete(anna, Schmiedebuch.Tat.REPARATUR));
        assertTrue(warte.contains("in 1 Sek."), warte);
        assertTrue(text(s.bezahle(anna, Schmiedebuch.Tat.REPARATUR)).contains("prueft noch"));
        assertEquals(1, kasse.abbuchungen.size(), "die Kasse wird nicht gefragt");
        assertEquals(0, naht.repariert);
        jetzt += 1L;
        assertTrue(text(s.biete(anna, Schmiedebuch.Tat.REPARATUR)).contains("bestaetigen"));
    }

    private static Gravurbuch.Stueck schwert(boolean graviert) {
        return new Gravurbuch.Stueck("iron_sword", 250, false, false, graviert, graviert, 0);
    }

    @Test
    @DisplayName("Gravur: Angebot, bestaetigen am Ende, Name in der Farbe ohne Kursiv, Zeile"
            + " Geschmiedet von, SCHMIED_GRAVUR")
    void gravieren() {
        Mitschrift kasse = new Mitschrift(100_000L);
        SchmiedBefehle s = schmied(kasse);
        Player anna = spieler(true, new ArrayList<>());
        naht.gravur = schwert(false);
        String angebot = text(s.gravurBefehl(anna, "gold", "  Die   Klinge "));
        assertTrue(angebot.contains("\"Die Klinge\" in gold fuer"), angebot);
        assertTrue(kasse.abbuchungen.isEmpty());
        // Anderer Text beim Bestaetigen: nichts gebucht, ein neues Angebot.
        s.gravurBefehl(anna, "gold", "Andere bestaetigen");
        assertTrue(kasse.abbuchungen.isEmpty());
        s.gravurBefehl(anna, "gold", "Die Klinge");
        String fertig = text(s.gravurBefehl(anna, "gold", "Die Klinge bestaetigen"));
        assertTrue(fertig.contains("ist graviert"), fertig);
        assertEquals(List.of("1300 SCHMIED_GRAVUR"), kasse.abbuchungen);
        assertEquals(List.of(Component.text("Die Klinge",
                        net.kyori.adventure.text.format.NamedTextColor.GOLD)
                .decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false)),
                naht.namen);
        assertEquals("Geschmiedet von Anna", Sprachprobe.nurText(naht.zeilen.get(0)));
        assertEquals(net.kyori.adventure.text.format.TextDecoration.State.FALSE,
                naht.zeilen.get(0).decoration(
                        net.kyori.adventure.text.format.TextDecoration.ITALIC));
        // Doppelt bestaetigt bucht nicht.
        s.gravurBefehl(anna, "gold", "Die Klinge bestaetigen");
        assertEquals(1, kasse.abbuchungen.size());
    }

    @Test
    @DisplayName("Gravur: spitze Klammer, zu lang, unbekannte Farbe - Absage ohne Buchung, der"
            + " Text kommt nicht zurueck")
    void gravurAbsagen() {
        Mitschrift kasse = new Mitschrift(100_000L);
        SchmiedBefehle s = schmied(kasse);
        Player anna = spieler(true, new ArrayList<>());
        naht.gravur = schwert(false);
        List<Component> klammer = s.gravurBefehl(anna, "gold", "<red>Blut");
        String absage = text(klammer);
        assertTrue(absage.contains("nicht graviert") && !absage.contains("Blut"), absage);
        assertFalse(Sprachprobe.bild(klammer).contains("&c"), "kein Rot im Bild");
        s.gravurBefehl(anna, "gold", "<red>Blut bestaetigen");
        assertTrue(text(s.gravurBefehl(anna, "gold", "abcdefghijklm")).contains("zu lang"));
        assertTrue(text(s.gravurBefehl(anna, "purple", "Klinge")).contains("purple hat der"));
        naht.gravur = new Gravurbuch.Stueck("stone", 0, false, false, false, false, 0);
        assertTrue(text(s.gravurBefehl(anna, "gold", "Stein")).contains("graviert der Schmied"
                + " nicht"));
        assertTrue(kasse.abbuchungen.isEmpty(), kasse.abbuchungen.toString());
        assertTrue(naht.namen.isEmpty());
    }

    @Test
    @DisplayName("Gravur entfernen: ueber den Kartenknopf, SCHMIED_GRAVUR; nur an der Theke")
    void gravurEntfernen() {
        Mitschrift kasse = new Mitschrift(100_000L);
        SchmiedBefehle s = schmied(kasse);
        List<Component> post = new ArrayList<>();
        Player anna = spieler(true, post);
        naht.stueck = stueck("iron_sword", 250, 0);
        naht.gravur = schwert(false);
        assertTrue(text(s.bieteGravurEntfernen(anna)).contains("keine Gravur"));
        s.beimKlicken(klick(anna, block(ALTFURT, 93, -54, 23), EquipmentSlot.HAND));
        String karte = text(post);
        assertTrue(karte.contains("[Gravieren]") && !karte.contains("[Gravur entfernen"), karte);
        post.clear();
        naht.gravur = schwert(true);
        s.beimKlicken(klick(anna, block(ALTFURT, 93, -54, 23), EquipmentSlot.HAND));
        karte = text(post);
        assertTrue(karte.contains("[Gravur entfernen"), karte);
        naht.ort = new SchmiedBefehle.Ort(ALTFURT, 93.5, -53.5, 23.5 + 6.1);
        assertTrue(text(s.entferneGravur(anna)).contains("hoert dich"));
        assertTrue(text(s.gravurBefehl(anna, "gold", "Klinge")).contains("hoert dich"));
        assertTrue(kasse.abbuchungen.isEmpty());
        naht.ort = new SchmiedBefehle.Ort(ALTFURT, 93.5, -53.5, 23.5);
        s.bieteGravurEntfernen(anna);
        assertTrue(text(s.entferneGravur(anna)).contains("ist ab"));
        assertEquals(List.of("200 SCHMIED_GRAVUR"), kasse.abbuchungen);
        assertEquals(1, naht.entgraviert);
    }

    private static Schmiedebuch.Stueck stueck(String art, int hoechst, int schaden) {
        return new Schmiedebuch.Stueck(art, hoechst, schaden, false, false, false, 0, 0);
    }

    @Test
    @DisplayName("Preis genau: Diamant 1561 -> 3.122, Netherit 2031 -> 6.093; gebucht wird"
            + " genau das, mit SCHMIED_REPARATUR, und das Stueck ist heil")
    void preisGenau() {
        Mitschrift kasse = new Mitschrift(100_000L);
        SchmiedBefehle s = schmied(kasse);
        Player anna = spieler(true, new ArrayList<>());
        naht.stueck = stueck("diamond_pickaxe", 1_561, 1_561);
        assertTrue(text(s.biete(anna, Schmiedebuch.Tat.REPARATUR))
                .contains(Sprachprobe.nurText(Component.text(sprache.betrag(3_122L)))));
        String bezahlt = text(s.bezahle(anna, Schmiedebuch.Tat.REPARATUR));
        assertTrue(bezahlt.contains("wieder heil"), bezahlt);
        assertEquals(List.of("3122 SCHMIED_REPARATUR"), kasse.abbuchungen);
        assertEquals(1, naht.repariert);

        naht.stueck = stueck("netherite_pickaxe", 2_031, 2_031);
        assertTrue(text(s.biete(anna, Schmiedebuch.Tat.REPARATUR))
                .contains(Sprachprobe.nurText(Component.text(sprache.betrag(6_093L)))));
        s.bezahle(anna, Schmiedebuch.Tat.REPARATUR);
        assertEquals(List.of("3122 SCHMIED_REPARATUR", "6093 SCHMIED_REPARATUR"),
                kasse.abbuchungen);
    }

    @Test
    @DisplayName("Unbeschaedigt, unzerbrechlich, Leihgabe, Spezialwerkzeug: Absage, kein"
            + " Abbuchen - auch bei bestaetigen")
    void absagenOhneBuchung() {
        Mitschrift kasse = new Mitschrift(100_000L);
        SchmiedBefehle s = schmied(kasse);
        Player anna = spieler(true, new ArrayList<>());
        naht.stueck = stueck("iron_sword", 250, 0);
        assertTrue(text(s.bezahle(anna, Schmiedebuch.Tat.REPARATUR)).contains("unbeschaedigt"));
        naht.stueck = new Schmiedebuch.Stueck("iron_sword", 250, 40, true, false, false, 0, 0);
        s.biete(anna, Schmiedebuch.Tat.REPARATUR);
        assertTrue(text(s.bezahle(anna, Schmiedebuch.Tat.REPARATUR))
                .contains("unzerbrechlich"));
        naht.stueck = new Schmiedebuch.Stueck("bow", 384, 40, false, true, false, 0, 0);
        assertTrue(text(s.bezahle(anna, Schmiedebuch.Tat.REPARATUR)).contains("Leihgaben"));
        naht.stueck = new Schmiedebuch.Stueck("iron_pickaxe", 250, 40, false, false, true, 0,
                0);
        assertTrue(text(s.bezahle(anna, Schmiedebuch.Tat.REPARATUR))
                .contains("Spezialwerkzeuge"));
        assertTrue(kasse.abbuchungen.isEmpty(), kasse.abbuchungen.toString());
        assertEquals(0, naht.repariert);
    }

    @Test
    @DisplayName("Zu wenig Geld: abgebucht wird nichts, das Stueck bleibt beschaedigt")
    void zuWenigGeld() {
        Mitschrift kasse = new Mitschrift(100L);
        SchmiedBefehle s = schmied(kasse);
        Player anna = spieler(true, new ArrayList<>());
        naht.stueck = stueck("diamond_pickaxe", 1_561, 1_561);
        s.biete(anna, Schmiedebuch.Tat.REPARATUR);
        assertTrue(text(s.bezahle(anna, Schmiedebuch.Tat.REPARATUR)).contains("reicht"));
        assertEquals(List.of("3122 SCHMIED_REPARATUR"), kasse.abbuchungen);
        assertEquals(100L, kasse.guthaben(anna.getUniqueId()));
        assertEquals(0, naht.repariert);
    }

    @Test
    @DisplayName("Doppelt bestaetigt: einmal bezahlt, das zweite nennt nur ein Angebot")
    void doppelBestaetigen() {
        Mitschrift kasse = new Mitschrift(100_000L);
        SchmiedBefehle s = schmied(kasse);
        Player anna = spieler(true, new ArrayList<>());
        naht.stueck = stueck("iron_sword", 250, 100);
        // Ohne vorheriges Angebot kommt erst eines - kein Abbuchen.
        assertTrue(text(s.bezahle(anna, Schmiedebuch.Tat.REPARATUR))
                .contains("reparieren bestaetigen"));
        assertTrue(kasse.abbuchungen.isEmpty());
        s.bezahle(anna, Schmiedebuch.Tat.REPARATUR);
        assertEquals(1, kasse.abbuchungen.size());
        naht.stueck = stueck("iron_sword", 250, 100);
        String zweites = text(s.bezahle(anna, Schmiedebuch.Tat.REPARATUR));
        assertTrue(zweites.contains("reparieren bestaetigen"), zweites);
        assertEquals(1, kasse.abbuchungen.size(), "das zweite Bestaetigen bucht nicht");
        assertEquals(1, naht.repariert);
    }

    @Test
    @DisplayName("Gegenstand nach dem Angebot gewechselt: nichts gebucht, neues Angebot")
    void gewechselt() {
        Mitschrift kasse = new Mitschrift(100_000L);
        SchmiedBefehle s = schmied(kasse);
        Player anna = spieler(true, new ArrayList<>());
        naht.stueck = stueck("diamond_pickaxe", 1_561, 1_561);
        s.biete(anna, Schmiedebuch.Tat.REPARATUR);
        naht.stueck = new Schmiedebuch.Stueck("diamond_pickaxe", 1_561, 1_561, false, false,
                false, 0, 4);
        String antwort = text(s.bezahle(anna, Schmiedebuch.Tat.REPARATUR));
        assertTrue(antwort.contains("nichts gebucht"), antwort);
        assertTrue(kasse.abbuchungen.isEmpty());
        assertEquals(0, naht.repariert);
        // Das neue Angebot gilt.
        s.bezahle(anna, Schmiedebuch.Tat.REPARATUR);
        assertEquals(List.of("3122 SCHMIED_REPARATUR"), kasse.abbuchungen);
    }

    @Test
    @DisplayName("Zaehler: SCHMIED_ZAEHLER, ohne Zaehler eine Absage")
    void zaehler() {
        Mitschrift kasse = new Mitschrift(100_000L);
        SchmiedBefehle s = schmied(kasse);
        Player anna = spieler(true, new ArrayList<>());
        naht.stueck = stueck("iron_sword", 250, 0);
        assertTrue(text(s.biete(anna, Schmiedebuch.Tat.ZAEHLER)).contains("keinen Zaehler"));
        naht.stueck = new Schmiedebuch.Stueck("iron_sword", 250, 0, false, false, false, 39, 0);
        s.biete(anna, Schmiedebuch.Tat.ZAEHLER);
        s.bezahle(anna, Schmiedebuch.Tat.ZAEHLER);
        assertEquals(List.of("5000 SCHMIED_ZAEHLER"), kasse.abbuchungen);
        assertEquals(1, naht.zurueck);
    }

    @Test
    @DisplayName("Theke-Reichweite: am Rand ja, einen Schritt weiter und in anderer Welt nein"
            + " - auch beim Bestaetigen")
    void reichweite() {
        Mitschrift kasse = new Mitschrift(100_000L);
        SchmiedBefehle s = schmied(kasse);
        Player anna = spieler(true, new ArrayList<>());
        naht.stueck = stueck("iron_sword", 250, 100);
        naht.ort = new SchmiedBefehle.Ort(ALTFURT, 93.5, -53.5, 23.5 + 6.0);
        assertTrue(text(s.biete(anna, Schmiedebuch.Tat.REPARATUR)).contains("bestaetigen"));
        naht.ort = new SchmiedBefehle.Ort(ALTFURT, 93.5, -53.5, 23.5 + 6.1);
        assertTrue(text(s.bezahle(anna, Schmiedebuch.Tat.REPARATUR)).contains("hoert dich"));
        naht.ort = new SchmiedBefehle.Ort(ANDERE, 93.5, -53.5, 23.5);
        assertTrue(text(s.biete(anna, Schmiedebuch.Tat.REPARATUR)).contains("hoert dich"));
        assertTrue(kasse.abbuchungen.isEmpty());
        SchmiedBefehle ohne = new SchmiedBefehle(new Schmiedebuch(kasse, () -> WERTE),
                zier(kasse), new Gravurbuch(kasse, () -> GRAVUR), null,
                null, naht, sprache, Logger.getAnonymousLogger(), () -> jetzt);
        assertFalse(ohne.hatTheke());
        assertTrue(text(ohne.biete(anna, Schmiedebuch.Tat.REPARATUR)).contains("keine Theke"));
    }

    private static Block block(World welt, int x, int y, int z) {
        return attrappe(Block.class, (selbst, m, a) -> switch (m.getName()) {
            case "getWorld" -> welt;
            case "getX" -> x;
            case "getY" -> y;
            case "getZ" -> z;
            default -> standard(selbst, m, a);
        });
    }

    private static PlayerInteractEvent klick(Player wer, Block block, EquipmentSlot hand) {
        return new PlayerInteractEvent(wer, Action.RIGHT_CLICK_BLOCK, null, block,
                BlockFace.NORTH, hand);
    }

    @Test
    @DisplayName("Klick: der Amboss oeffnet sich nie (beide Haende, ohne Recht), die Karte"
            + " nennt den Preis und merkt das Angebot; anderer Block bleibt frei")
    void klickOeffnetNicht() {
        Mitschrift kasse = new Mitschrift(100_000L);
        SchmiedBefehle s = schmied(kasse);
        List<Component> post = new ArrayList<>();
        Player anna = spieler(true, post);
        naht.stueck = stueck("diamond_pickaxe", 1_561, 1_561);
        Block amboss = block(ALTFURT, 93, -54, 23);

        PlayerInteractEvent haupt = klick(anna, amboss, EquipmentSlot.HAND);
        s.beimKlicken(haupt);
        // Abgebrochen heisst beim Klick: der Block bleibt zu (das veraltete isCancelled
        // fragt genau useInteractedBlock gegen DENY).
        assertEquals(Event.Result.DENY, haupt.useInteractedBlock(), "der Amboss bleibt zu");
        String karte = text(post);
        assertTrue(karte.contains(Sprachprobe.nurText(Component.text(
                sprache.betrag(3_122L)))), karte);
        int zeilen = post.size();

        PlayerInteractEvent neben = klick(anna, amboss, EquipmentSlot.OFF_HAND);
        s.beimKlicken(neben);
        assertEquals(Event.Result.DENY, neben.useInteractedBlock(), "auch die Nebenhand");
        assertEquals(zeilen, post.size(), "die Nebenhand antwortet nicht");

        List<Component> fremdPost = new ArrayList<>();
        PlayerInteractEvent ohne = klick(spieler(false, fremdPost), amboss,
                EquipmentSlot.HAND);
        s.beimKlicken(ohne);
        assertEquals(Event.Result.DENY, ohne.useInteractedBlock(), "auch ohne Recht zu");
        assertTrue(fremdPost.isEmpty());

        PlayerInteractEvent daneben = klick(anna, block(ALTFURT, 93, -54, 24),
                EquipmentSlot.HAND);
        s.beimKlicken(daneben);
        assertNotEquals(Event.Result.DENY, daneben.useInteractedBlock(),
                "ein anderer Block bleibt frei");
        PlayerInteractEvent fremd = klick(anna, block(ANDERE, 93, -54, 23),
                EquipmentSlot.HAND);
        s.beimKlicken(fremd);
        assertNotEquals(Event.Result.DENY, fremd.useInteractedBlock(),
                "dieselbe Stelle in einer anderen Welt bleibt frei");

        // Die Karte IST das Angebot: bestaetigen bucht ohne weiteres reparieren.
        s.bezahle(anna, Schmiedebuch.Tat.REPARATUR);
        assertEquals(List.of("3122 SCHMIED_REPARATUR"), kasse.abbuchungen);
        assertTrue(kasse.abbuchungen.size() == 1 && naht.repariert == 1);
    }

    @Test
    @DisplayName("Preistafel: Kopf, Preis je Punkt, Aufschlag, Zaehler, Fuss")
    void tafel() {
        String tafel = text(Schmiedaushang.zeilen(sprache, WERTE));
        assertTrue(tafel.contains("netherite_*: 150 %"), tafel);
        assertTrue(tafel.contains(Sprachprobe.nurText(Component.text(
                sprache.betrag(5_000L)))), tafel);
        assertEquals(5, Schmiedaushang.zeilen(sprache, WERTE).size());
    }

    // --- Verzierungen [07.12.2026, E4] ---------------------------------------------------

    /** Die Ruestung aus der Naht. */
    private static Verzierungsbuch.Stueck helm(String muster, String material, int platz) {
        return new Verzierungsbuch.Stueck("iron_helmet", true, false, muster, material, platz);
    }

    private SchmiedBefehle mitZier(Kasse kasse) {
        naht.stueck = stueck("iron_helmet", 165, 0);
        naht.zier = helm(null, null, 0);
        return schmied(kasse);
    }

    @Test
    @DisplayName("Freischalten in Mark: genau einmal, SCHMIED_MUSTER; Doppel-Bestaetigen und"
            + " ein zweites Freischalten buchen nicht")
    void freischaltenMark() {
        Mitschrift kasse = new Mitschrift(100_000L);
        SchmiedBefehle s = mitZier(kasse);
        Player anna = spieler(true, new ArrayList<>());
        assertTrue(text(s.bieteFrei(anna, "dune")).contains("freischalten fuer"));
        assertTrue(text(s.schalteFrei(anna, "dune")).contains("freigeschaltet"));
        String doppelt = text(s.schalteFrei(anna, "dune"));
        assertTrue(doppelt.contains("schon frei"), doppelt);
        assertEquals(List.of("4000 SCHMIED_MUSTER"), kasse.abbuchungen);
        assertTrue(gold.abbuchungen.isEmpty());
        assertTrue(text(s.musterliste(anna)).contains("dune - frei"));
    }

    @Test
    @DisplayName("Freischalten in Goldmark: MUENZHAUS_KAUF genau einmal; zu wenig Goldmark bucht"
            + " nichts und schaltet nichts frei; ein Angebot fuer eye kauft nicht vex")
    void freischaltenGold() {
        Mitschrift kasse = new Mitschrift(100_000L);
        SchmiedBefehle s = mitZier(kasse);
        Player anna = spieler(true, new ArrayList<>());
        UUID kennung = anna.getUniqueId();
        gold.innen.gutschreiben(kennung, 8L, Buchungsgrund.GOLDKAUF);
        s.bieteFrei(anna, "vex");
        String knapp = text(s.schalteFrei(anna, "vex"));
        assertTrue(knapp.contains("reicht deine Goldmark nicht"), knapp);
        assertTrue(gold.abbuchungen.isEmpty(), "die Vorpruefung haelt vor dem Abbuchen");
        assertEquals(java.util.Set.of(), ablage.freie(kennung));

        gold.innen.gutschreiben(kennung, 10L, Buchungsgrund.GOLDKAUF);
        s.bieteFrei(anna, "dune");
        // bestaetigen fuer ein ANDERES Muster nennt erst dessen Angebot.
        assertTrue(text(s.schalteFrei(anna, "vex")).contains("freischalten fuer"));
        assertTrue(gold.abbuchungen.isEmpty() && kasse.abbuchungen.isEmpty());
        assertTrue(text(s.schalteFrei(anna, "vex")).contains("freigeschaltet"));
        s.schalteFrei(anna, "vex");
        assertEquals(List.of("9 MUENZHAUS_KAUF"), gold.abbuchungen);
        assertTrue(kasse.abbuchungen.isEmpty());
        assertEquals(java.util.Set.of("vex"), ablage.freie(kennung));
    }

    @Test
    @DisplayName("Mitgliedsmuster: ohne Knoten abgewiesen (auch beim Bestaetigen), mit Knoten"
            + " angebracht; Freischalten weist es ab")
    void mitgliedsmuster() {
        Mitschrift kasse = new Mitschrift(100_000L);
        SchmiedBefehle s = mitZier(kasse);
        Player anna = spieler(true, new ArrayList<>());
        naht.vorrat = 3;
        assertTrue(text(s.bieteFrei(anna, "eye")).contains("gehoert zur Mitgliedschaft"));
        naht.mitglied = false;
        assertTrue(text(s.bieteZier(anna, "eye", "iron")).contains("nur fuer Mitglieder"));
        naht.mitglied = true;
        assertTrue(text(s.bieteZier(anna, "eye", "iron")).contains("verzieren fuer"));
        naht.mitglied = false;
        assertTrue(text(s.verziere(anna, "eye", "iron")).contains("nur fuer Mitglieder"),
                "abgelaufen zwischen Angebot und Bestaetigen");
        assertTrue(kasse.abbuchungen.isEmpty());
        assertEquals(0, naht.verziert.size());
        naht.mitglied = true;
        s.bieteZier(anna, "eye", "iron");
        assertTrue(text(s.verziere(anna, "eye", "iron")).contains("traegt jetzt eye"));
        assertEquals(List.of("200 SCHMIED_ZIER"), kasse.abbuchungen);
        assertEquals(List.of("eye iron iron_ingot"), naht.verziert);
    }

    @Test
    @DisplayName("Anbringen: nicht freigeschaltet und ohne Material abgewiesen; mit Material"
            + " genau EIN Stueck, Gebuehr plus Aufpreis; Doppel-Bestaetigen bucht nicht")
    void anbringen() {
        Mitschrift kasse = new Mitschrift(100_000L);
        SchmiedBefehle s = mitZier(kasse);
        Player anna = spieler(true, new ArrayList<>());
        naht.vorrat = 0;
        assertTrue(text(s.bieteZier(anna, "dune", "diamond")).contains("noch nicht"));
        s.bieteFrei(anna, "dune");
        s.schalteFrei(anna, "dune");
        kasse.abbuchungen.clear();
        String ohne = text(s.bieteZier(anna, "dune", "diamond"));
        assertTrue(ohne.contains("ein Stueck diamond"), ohne);
        assertTrue(text(s.verziere(anna, "dune", "diamond")).contains("ein Stueck diamond"));
        assertTrue(kasse.abbuchungen.isEmpty());
        naht.vorrat = 1;
        assertTrue(text(s.bieteZier(anna, "dune", "diamond")).contains(Sprachprobe.nurText(
                Component.text(sprache.betrag(500L)))));
        assertTrue(text(s.verziere(anna, "dune", "diamond")).contains("traegt jetzt dune"));
        String doppelt = text(s.verziere(anna, "dune", "diamond"));
        assertTrue(doppelt.contains("genau diese Verzierung schon"), doppelt);
        assertEquals(List.of("500 SCHMIED_ZIER"), kasse.abbuchungen);
        assertEquals(List.of("dune diamond diamond"), naht.verziert);
        assertTrue(text(s.bieteZier(anna, "dune", "kohle")).contains("verziert der Schmied"
                + " nicht"));
    }

    @Test
    @DisplayName("Gegenstand gewechselt zwischen Angebot und Bestaetigen: nichts gebucht, neues"
            + " Angebot; keine Ruestung abgewiesen; das Spiel kennt das Muster nicht: Absage")
    void zierGewechselt() {
        Mitschrift kasse = new Mitschrift(100_000L);
        SchmiedBefehle s = mitZier(kasse);
        Player anna = spieler(true, new ArrayList<>());
        naht.vorrat = 2;
        s.bieteZier(anna, "sentry", "iron");
        naht.zier = helm(null, null, 4);
        String neu = text(s.verziere(anna, "sentry", "iron"));
        assertTrue(neu.contains("nichts gebucht"), neu);
        assertTrue(kasse.abbuchungen.isEmpty());
        assertEquals(0, naht.verziert.size());
        naht.zier = new Verzierungsbuch.Stueck("stick", false, false, null, null, 0);
        assertTrue(text(s.bieteZier(anna, "sentry", "iron")).contains("nur Ruestung"));
        naht.zier = helm(null, null, 0);
        naht.kennt = false;
        assertTrue(text(s.bieteZier(anna, "sentry", "iron")).contains("kennt der Schmied"
                + " nicht"));
        assertTrue(kasse.abbuchungen.isEmpty());
    }

    @Test
    @DisplayName("Entfernen: Gebuehr SCHMIED_ZIER, die Verzierung ist ab; ohne Verzierung eine"
            + " Absage; die Karte bietet es als Knopf an")
    void entfernen() {
        Mitschrift kasse = new Mitschrift(100_000L);
        SchmiedBefehle s = mitZier(kasse);
        List<Component> post = new ArrayList<>();
        Player anna = spieler(true, post);
        assertTrue(text(s.bieteEntfernen(anna)).contains("keine Verzierung"));
        naht.zier = helm("dune", "iron", 0);
        s.beimKlicken(klick(anna, block(ALTFURT, 93, -54, 23), EquipmentSlot.HAND));
        String karte = text(post);
        assertTrue(karte.contains("[Verzieren]") && karte.contains("[Verzierung entfernen"),
                karte);
        // Die Karte IST das Angebot.
        assertTrue(text(s.entferne(anna)).contains("ist ab"));
        assertEquals(List.of("80 SCHMIED_ZIER"), kasse.abbuchungen);
        assertEquals(1, naht.entziert);
        assertTrue(text(s.entferne(anna)).contains("keine Verzierung"),
                "Doppel-Bestaetigen bucht nicht");
        assertEquals(List.of("80 SCHMIED_ZIER"), kasse.abbuchungen);
    }

    @Test
    @DisplayName("Zu weit weg: auch Freischalten und Verzieren nur an der Theke")
    void zierNurAnDerTheke() {
        Mitschrift kasse = new Mitschrift(100_000L);
        SchmiedBefehle s = mitZier(kasse);
        Player anna = spieler(true, new ArrayList<>());
        naht.vorrat = 1;
        naht.ort = new SchmiedBefehle.Ort(ALTFURT, 93.5, -53.5, 23.5 + 6.1);
        assertTrue(text(s.bieteFrei(anna, "dune")).contains("hoert dich"));
        assertTrue(text(s.bieteZier(anna, "sentry", "iron")).contains("hoert dich"));
        assertTrue(text(s.verziere(anna, "sentry", "iron")).contains("hoert dich"));
        assertTrue(kasse.abbuchungen.isEmpty() && naht.verziert.isEmpty());
    }

    @Test
    @DisplayName("Mitgliedsfrage: nur ein wirksamer Stufenknoten zaehlt - nicht hasPermission,"
            + " nicht ein verneinter Knoten")
    void mitgliedsfrage() {
        assertFalse(Mitgliedsfrage.istMitglied(mitRechten(java.util.Set.of())),
                "hasPermission sagt immer ja - und trotzdem kein Mitglied");
        assertTrue(Mitgliedsfrage.istMitglied(mitRechten(java.util.Set.of(
                new org.bukkit.permissions.PermissionAttachmentInfo(TRAEGER,
                        "freimarken.mitgliedsstufe.gold", null, true)))));
        assertEquals(java.util.Optional.of("gold"), Mitgliedsfrage.stufe(mitRechten(
                java.util.Set.of(new org.bukkit.permissions.PermissionAttachmentInfo(TRAEGER,
                        "freimarken.mitgliedsstufe.gold", null, true)))));
        assertFalse(Mitgliedsfrage.istMitglied(mitRechten(java.util.Set.of(
                new org.bukkit.permissions.PermissionAttachmentInfo(TRAEGER,
                        "freimarken.mitgliedsstufe.gold", null, false)))));
    }

    private static Player mitRechten(
            java.util.Set<org.bukkit.permissions.PermissionAttachmentInfo> rechte) {
        return attrappe(Player.class, (selbst, m, a) -> switch (m.getName()) {
            case "hasPermission", "isOp" -> true;
            case "getEffectivePermissions" -> rechte;
            default -> standard(selbst, m, a);
        });
    }

    @Test
    @DisplayName("Leser Gravur: vom YAML-Text bis zur Buchung - unbekannte Farbe und falscher"
            + " Aufpreis beklagt, Sprungschutz auf dem Preis")
    void leserGravur() throws Exception {
        org.bukkit.configuration.file.YamlConfiguration datei =
                new org.bukkit.configuration.file.YamlConfiguration();
        datei.loadFromString("""
                schmied:
                  gravur:
                    preis: 2000
                    entfernen-gebuehr: 9000
                    hoechstlaenge: 20
                    farben: { gold: 100, purple: 5, red: rot, white: 0 }
                """);
        List<String> klagen = new ArrayList<>();
        Gravurwerte g = Schmiedeliste.gravur(datei, klagen, new ArrayList<>());
        assertEquals(List.of("gold", "white"), List.copyOf(g.farben().keySet()));
        assertEquals(2_100L, g.gravierPreis("gold"));
        assertEquals(20, g.hoechstlaenge());
        // 300 -> 9000 ist ein Sprung ohne Bestaetigung: es gilt die Vorgabe.
        assertEquals(300L, g.entfernenPreis());
        assertEquals(3, klagen.size(), klagen.toString());
        assertTrue(klagen.get(1).startsWith("schmied.gravur.farben.purple ist keine Farbe"),
                klagen.toString());

        Mitschrift kasse = new Mitschrift(100_000L);
        naht.gravur = schwert(false);
        SchmiedBefehle s = new SchmiedBefehle(new Schmiedebuch(kasse, () -> WERTE), zier(kasse),
                new Gravurbuch(kasse, () -> g), ALTFURT, THEKE, naht, sprache,
                Logger.getAnonymousLogger(), () -> jetzt);
        Player anna = spieler(true, new ArrayList<>());
        s.gravurBefehl(anna, "gold", "Klinge");
        s.gravurBefehl(anna, "gold", "Klinge bestaetigen");
        assertEquals(List.of("2100 SCHMIED_GRAVUR"), kasse.abbuchungen);
    }

    @Test
    @DisplayName("Leser: vom YAML-Text bis zur Buchung - Waehrung, nur-mitglied, verbotener Name"
            + " und unbekanntes Material beklagt")
    void leserBisZurBuchung() throws Exception {
        org.bukkit.configuration.file.YamlConfiguration datei =
                new org.bukkit.configuration.file.YamlConfiguration();
        datei.loadFromString("""
                schmied:
                  verzierung:
                    anwenden-gebuehr: 300
                    entfernen-gebuehr: 100
                    materialien: { iron: 0, gold: 50, kohle: 1 }
                    muster:
                      dune: { waehrung: mark, preis: 4000 }
                      vex: { waehrung: goldmark, preis: 9 }
                      eye: { nur-mitglied: true }
                      entfernen: { waehrung: mark, preis: 1 }
                      rib: { waehrung: taler, preis: 1 }
                """);
        List<String> klagen = new ArrayList<>();
        Verzierungswerte w = Schmiedeliste.verzierung(datei, klagen, new ArrayList<>());
        assertEquals(List.of("dune", "vex", "eye"), List.copyOf(w.muster().keySet()));
        assertEquals(Verzierungswerte.Waehrung.GOLDMARK, w.muster().get("vex").waehrung());
        assertTrue(w.muster().get("eye").nurMitglied());
        assertEquals(350L, w.anwendenPreis("gold"));
        assertEquals(-1L, w.anwendenPreis("kohle"));
        assertEquals(3, klagen.size(), klagen.toString());

        Mitschrift kasse = new Mitschrift(100_000L);
        naht.stueck = stueck("iron_helmet", 165, 0);
        naht.zier = helm(null, null, 0);
        naht.vorrat = 1;
        SchmiedBefehle s = new SchmiedBefehle(new Schmiedebuch(kasse, () -> WERTE),
                new Verzierungsbuch(ablage, kasse, new Goldkasse(gold), new Speicherzug(),
                        () -> w, java.time.Instant::now),
                new Gravurbuch(kasse, () -> GRAVUR),
                ALTFURT, THEKE, naht, sprache, Logger.getAnonymousLogger(), () -> jetzt);
        Player anna = spieler(true, new ArrayList<>());
        s.bieteFrei(anna, "dune");
        s.schalteFrei(anna, "dune");
        s.bieteZier(anna, "dune", "gold");
        s.verziere(anna, "dune", "gold");
        assertEquals(List.of("4000 SCHMIED_MUSTER", "350 SCHMIED_ZIER"), kasse.abbuchungen);
    }

    @Test
    @DisplayName("Menue O1b: die Zusage ist das gebundene Angebot - Ja bucht genau einmal,"
            + " Gravur, Verzierung und Freischalten; eine Absage hat keinen Preis")
    void menueZusageBuchtEinmal() {
        Mitschrift kasse = new Mitschrift(100_000L);
        SchmiedBefehle s = mitZier(kasse);
        Player anna = spieler(true, new ArrayList<>());
        naht.gravur = schwert(false);
        // Gravur: Der Text kommt aus dem Fenster schon genormt; Ja tippt den Chatbefehl.
        SchmiedBefehle.Zusage z = s.zusageGravur(anna, "gold", "Die Klinge");
        assertTrue(z.gut(), String.valueOf(z.absage()));
        assertEquals(sprache.betrag(1_300L), z.preis());
        assertTrue(kasse.abbuchungen.isEmpty(), "die Zusage bucht nicht");
        String befehl = Schmiedmenue.gravurBefehl("gold", "Die Klinge");
        String rest = befehl.substring("schmied gravur gold ".length());
        s.gravurBefehl(anna, "gold", rest);
        s.gravurBefehl(anna, "gold", rest);
        assertEquals(List.of("1300 SCHMIED_GRAVUR"), kasse.abbuchungen);
        assertFalse(s.zusageGravur(anna, "purple", "Klinge").gut(), "unbekannte Farbe");
        assertFalse(s.zusageGravur(anna, "gold", "<red>Blut").gut(), "spitze Klammer");

        // Freischalten in Mark: einmal.
        kasse.abbuchungen.clear();
        SchmiedBefehle.Zusage frei = s.zusageFrei(anna, "dune");
        assertTrue(frei.gut());
        assertEquals(sprache.betrag(4_000L), frei.preis());
        s.schalteFrei(anna, "dune");
        s.schalteFrei(anna, "dune");
        assertEquals(List.of("4000 SCHMIED_MUSTER"), kasse.abbuchungen);

        // Verzieren: einmal; ohne Material keine Zusage.
        kasse.abbuchungen.clear();
        naht.zier = helm(null, null, 0);
        naht.vorrat = 0;
        assertFalse(s.zusageZier(anna, "dune", "iron").gut(), "kein Material dabei");
        naht.vorrat = 2;
        SchmiedBefehle.Zusage zier = s.zusageZier(anna, "dune", "iron");
        assertTrue(zier.gut(), String.valueOf(zier.absage()));
        assertEquals(sprache.betrag(200L), zier.preis());
        s.verziere(anna, "dune", "iron");
        s.verziere(anna, "dune", "iron");
        assertEquals(List.of("200 SCHMIED_ZIER"), kasse.abbuchungen);
        assertEquals(1, naht.verziert.size());
    }

    // --- Spezialwerkzeuge [08.12.2026, E3, J5a] ------------------------------------------

    /** Eigene Zahlen, nicht die Vorgabe. */
    private static final de.freimarken.kern.Werkzeugwerte WZ = new de.freimarken.kern
            .Werkzeugwerte(true, 50, java.util.Map.of(de.freimarken.kern.Werkzeugart.LATERNE,
            new de.freimarken.kern.Werkzeugwerte.Art("lantern", 800L, 60, 1, 5L)));
    private final de.freimarken.kern.SpeicherWerkzeuge wzAblage =
            new de.freimarken.kern.SpeicherWerkzeuge();

    private SchmiedBefehle mitWerkzeugen(Kasse kasse) {
        SchmiedBefehle s = schmied(kasse);
        s.setzeWerkzeuge(new de.freimarken.kern.Werkzeugbuch(wzAblage, kasse,
                new Speicherzug(), () -> WZ, java.time.Instant::now));
        return s;
    }

    @Test
    @DisplayName("Spezialwerkzeug: Kauf genau einmal, Doppel-Bestaetigen zahlt einmal, Platz vor Geld")
    void werkzeugKauf() {
        Mitschrift kasse = new Mitschrift(10_000L);
        SchmiedBefehle s = mitWerkzeugen(kasse);
        Player anna = spieler(true, new ArrayList<>());
        assertTrue(text(s.werkzeugListe(anna)).contains("Laterne des Wanderers"));
        // Ohne Angebot nennt bestaetigen erst eines.
        assertTrue(text(s.bezahleWerkzeug(anna, de.freimarken.kern.Werkzeugbuch.Tat.KAUF,
                "laterne")).contains("bestaetigen"));
        naht.platz = false;
        assertTrue(text(s.bezahleWerkzeug(anna, de.freimarken.kern.Werkzeugbuch.Tat.KAUF,
                "laterne")).contains("Platz"));
        assertTrue(kasse.abbuchungen.isEmpty(), "kein Platz - kein Geld");
        naht.platz = true;
        s.bieteWerkzeug(anna, de.freimarken.kern.Werkzeugbuch.Tat.KAUF, "laterne");
        assertTrue(text(s.bezahleWerkzeug(anna, de.freimarken.kern.Werkzeugbuch.Tat.KAUF,
                "laterne")).contains("gehoert jetzt dir"));
        // Das zweite Bestaetigen hat kein Angebot mehr - es nennt eines, und das sagt ab.
        assertTrue(text(s.bezahleWerkzeug(anna, de.freimarken.kern.Werkzeugbuch.Tat.KAUF,
                "laterne")).contains("schon"));
        assertEquals(List.of("800 WERKZEUG_KAUF"), kasse.abbuchungen);
        assertEquals(1, naht.gegeben.size());
        assertTrue(naht.gegeben.get(0).startsWith("laterne:"), naht.gegeben.toString());
        assertTrue(naht.gegeben.get(0).endsWith(":1 lantern"), naht.gegeben.toString());
        assertTrue(text(s.bieteWerkzeug(anna, de.freimarken.kern.Werkzeugbuch.Tat.KAUF,
                "schwert")).contains("fuehrt der Schmied nicht"));
    }

    @Test
    @DisplayName("Spezialwerkzeug: Ersatz macht das alte Stueck ungueltig - es zerfaellt beim Beruehren")
    void werkzeugErsatz() {
        Mitschrift kasse = new Mitschrift(10_000L);
        SchmiedBefehle s = mitWerkzeugen(kasse);
        Player anna = spieler(true, new ArrayList<>());
        s.bieteWerkzeug(anna, de.freimarken.kern.Werkzeugbuch.Tat.KAUF, "laterne");
        s.bezahleWerkzeug(anna, de.freimarken.kern.Werkzeugbuch.Tat.KAUF, "laterne");
        String alt = naht.gegeben.get(0).split(" ")[0];
        naht.marke = alt;
        assertFalse(s.pruefeHand(anna), "das gueltige Stueck bleibt");
        s.bieteWerkzeug(anna, de.freimarken.kern.Werkzeugbuch.Tat.ERSATZ, "laterne");
        assertTrue(text(s.bezahleWerkzeug(anna, de.freimarken.kern.Werkzeugbuch.Tat.ERSATZ,
                "laterne")).contains("gilt nicht mehr"));
        assertEquals(List.of("800 WERKZEUG_KAUF", "400 WERKZEUG_ERSATZ"), kasse.abbuchungen);
        assertTrue(naht.gegeben.get(1).contains(":2 "), naht.gegeben.toString());
        assertTrue(s.pruefeHand(anna), "das alte Stueck ist erloschen");
        assertEquals(1, naht.entfernt);
        naht.marke = naht.gegeben.get(1).split(" ")[0];
        assertFalse(s.pruefeHand(anna), "das neue gilt");
        naht.marke = "laterne:999:1";
        assertFalse(s.pruefeHand(anna), "unbekannt entfernt nie");
    }

    @Test
    @DisplayName("Spezialwerkzeug: Reparatur bucht schmied_reparatur, der normale Weg weist ab")
    void werkzeugReparatur() {
        Mitschrift kasse = new Mitschrift(10_000L);
        SchmiedBefehle s = mitWerkzeugen(kasse);
        Player anna = spieler(true, new ArrayList<>());
        s.bieteWerkzeug(anna, de.freimarken.kern.Werkzeugbuch.Tat.KAUF, "laterne");
        s.bezahleWerkzeug(anna, de.freimarken.kern.Werkzeugbuch.Tat.KAUF, "laterne");
        long nummer = wzAblage.von(anna.getUniqueId()).get(0).nummer();
        wzAblage.nutze(nummer, anna.getUniqueId(), 1, 12, 60, java.time.Instant.now());
        // Der normale Weg mit dem Stueck in der Hand: abgewiesen, mit Hinweis.
        naht.stueck = new Schmiedebuch.Stueck("paper", 0, 0, false, false, true, 0, 0);
        assertTrue(text(s.biete(anna, Schmiedebuch.Tat.REPARATUR))
                .contains("Werkzeugschmied"));
        assertTrue(text(s.bieteWerkzeug(anna, de.freimarken.kern.Werkzeugbuch.Tat.REPARATUR,
                "laterne")).contains("60"));
        assertTrue(text(s.bezahleWerkzeug(anna, de.freimarken.kern.Werkzeugbuch.Tat.REPARATUR,
                "laterne")).contains("wie neu"));
        assertEquals(0, wzAblage.nummer(nummer).orElseThrow().abnutzung());
        assertEquals(List.of("800 WERKZEUG_KAUF", "60 SCHMIED_REPARATUR"), kasse.abbuchungen);
        assertEquals(0, naht.repariert, "der Balken-Weg lief nicht");
    }

    /** Ein Zug, der festschreibt und DANACH ungewiss meldet - die Antwort ging verloren. */
    private static de.freimarken.kern.Zug angekommen(Runnable danach) {
        return new de.freimarken.kern.Zug() {
            @Override
            public <T> T fuehreAus(java.util.function.Supplier<T> tat) {
                tat.get();
                danach.run();
                throw new de.freimarken.kern.Zug.Ungewiss(new RuntimeException("Netz"));
            }
        };
    }

    @Test
    @DisplayName("Spezialwerkzeug: Ungewiss und die Ablage antwortet nicht - sperrt, liefert nichts")
    void werkzeugUngewiss() {
        Mitschrift kasse = new Mitschrift(100_000L);
        SchmiedBefehle s = schmied(kasse);
        boolean[] kaputt = {false};
        de.freimarken.kern.Werkzeugablage wackelt = new de.freimarken.kern.Werkzeugablage() {
            @Override
            public List<Stueck> von(UUID besitzer) {
                if (kaputt[0]) {
                    throw new IllegalStateException("Netz");
                }
                return wzAblage.von(besitzer);
            }

            @Override
            public java.util.Optional<Stueck> nummer(long nummer) {
                return wzAblage.nummer(nummer);
            }

            @Override
            public long lege(UUID besitzer, de.freimarken.kern.Werkzeugart art,
                             java.time.Instant am) {
                return wzAblage.lege(besitzer, art, am);
            }

            @Override
            public boolean ersetze(long nummer, UUID besitzer, int bisher, java.time.Instant am) {
                return wzAblage.ersetze(nummer, besitzer, bisher, am);
            }

            @Override
            public boolean repariere(long nummer, UUID besitzer, int bisher,
                                     java.time.Instant am) {
                return wzAblage.repariere(nummer, besitzer, bisher, am);
            }

            @Override
            public boolean nutze(long nummer, UUID besitzer, int generation, int punkte,
                                 int hoechst, java.time.Instant am) {
                return wzAblage.nutze(nummer, besitzer, generation, punkte, hoechst, am);
            }
        };
        s.setzeWerkzeuge(new de.freimarken.kern.Werkzeugbuch(wackelt, kasse,
                angekommen(() -> kaputt[0] = true), () -> WZ, java.time.Instant::now));
        Player anna = spieler(true, new ArrayList<>());
        s.bieteWerkzeug(anna, de.freimarken.kern.Werkzeugbuch.Tat.KAUF, "laterne");
        assertTrue(text(s.bezahleWerkzeug(anna, de.freimarken.kern.Werkzeugbuch.Tat.KAUF,
                "laterne")).contains("Ob bezahlt wurde"));
        assertTrue(naht.gegeben.isEmpty());
        kaputt[0] = false;
        assertTrue(text(s.bieteWerkzeug(anna, de.freimarken.kern.Werkzeugbuch.Tat.KAUF,
                "laterne")).contains("prueft noch"));
    }

    @Test
    @DisplayName("Spezialwerkzeug: Ungewiss, aber angekommen - Stueck genau einmal, keine Sperre")
    void werkzeugUngewissAngekommen() {
        Mitschrift kasse = new Mitschrift(100_000L);
        SchmiedBefehle s = schmied(kasse);
        s.setzeWerkzeuge(new de.freimarken.kern.Werkzeugbuch(wzAblage, kasse,
                angekommen(() -> { }), () -> WZ, java.time.Instant::now));
        Player anna = spieler(true, new ArrayList<>());
        s.bieteWerkzeug(anna, de.freimarken.kern.Werkzeugbuch.Tat.KAUF, "laterne");
        s.bezahleWerkzeug(anna, de.freimarken.kern.Werkzeugbuch.Tat.KAUF, "laterne");
        assertEquals(1, naht.gegeben.size(), "geliefert");
        assertTrue(naht.gegeben.get(0).startsWith("laterne:"
                + wzAblage.von(anna.getUniqueId()).get(0).nummer() + ":1 "), naht.gegeben.get(0));
        s.bieteWerkzeug(anna, de.freimarken.kern.Werkzeugbuch.Tat.KAUF, "laterne");
        s.bezahleWerkzeug(anna, de.freimarken.kern.Werkzeugbuch.Tat.KAUF, "laterne");
        assertEquals(1, naht.gegeben.size(), "kein zweites Stueck");
        assertEquals(List.of("800 WERKZEUG_KAUF"), kasse.abbuchungen);
    }

    // --- Team-Weg [08.12.2026, F5] --------------------------------------------------------

    @Test
    @DisplayName("Team gibt ohne Geld: geliefert mit Generation 1, zweites Geben abgewiesen")
    void teamGeben() {
        Mitschrift kasse = new Mitschrift(0L);
        SchmiedBefehle s = mitWerkzeugen(kasse);
        List<Component> post = new ArrayList<>();
        Player anna = spieler(true, post);
        String antwort = s.teamGib(anna, "Anna", de.freimarken.kern.Werkzeugbuch.Tat.KAUF,
                "laterne", "Team");
        assertTrue(antwort.startsWith("Gegeben: laterne fuer Anna, Generation 1"), antwort);
        assertEquals(1, naht.gegeben.size());
        assertTrue(naht.gegeben.get(0).endsWith(":1 lantern"), naht.gegeben.toString());
        assertTrue(kasse.abbuchungen.isEmpty(), "ohne Geld");
        // Der Spieler liest es EINMAL [09.12.2026, F6].
        assertEquals("Das Team hat dir Laterne des Wanderers gegeben.", text(post));
        assertTrue(s.teamGib(anna, "Anna", de.freimarken.kern.Werkzeugbuch.Tat.KAUF, "laterne",
                "Team").contains("hat schon eines"));
        assertEquals(1, naht.gegeben.size(), "kein zweites Stueck");
        assertEquals(1, post.size(), "die Absage geht nur an das Team, nicht an den Spieler");
    }

    @Test
    @DisplayName("Team ersetzt: Generation 2 geliefert, das alte Stueck zerfaellt in der Hand")
    void teamErsetzen() {
        Mitschrift kasse = new Mitschrift(0L);
        SchmiedBefehle s = mitWerkzeugen(kasse);
        List<Component> post = new ArrayList<>();
        Player anna = spieler(true, post);
        s.teamGib(anna, "Anna", de.freimarken.kern.Werkzeugbuch.Tat.KAUF, "laterne", "Team");
        String alt = naht.gegeben.get(0).split(" ")[0];
        naht.marke = alt;
        assertFalse(s.pruefeHand(anna), "noch gueltig - und jetzt im Zwischenspeicher");
        post.clear();
        String antwort = s.teamGib(anna, "Anna", de.freimarken.kern.Werkzeugbuch.Tat.ERSATZ,
                "laterne", "Team");
        assertTrue(antwort.contains("Generation 2") && antwort.contains("erloschen"), antwort);
        assertEquals("Das Team hat dir Laterne des Wanderers ersetzt - das alte Stueck ist"
                + " erloschen.", text(post), "der Ersatz-Satz, EINMAL [09.12.2026, F6]");
        assertTrue(naht.gegeben.get(1).endsWith(":2 lantern"), naht.gegeben.toString());
        assertTrue(s.pruefeHand(anna), "das alte Stueck ist sofort erloschen");
        assertTrue(kasse.abbuchungen.isEmpty(), "ohne Geld");
    }

    @Test
    @DisplayName("Team-Weg: abwesend oder voller Rucksack -> Absage, nichts geschrieben")
    void teamAbsagen() {
        Mitschrift kasse = new Mitschrift(0L);
        SchmiedBefehle s = mitWerkzeugen(kasse);
        assertTrue(s.teamGib(null, "Bert", de.freimarken.kern.Werkzeugbuch.Tat.KAUF, "laterne",
                "Team").contains("nicht da"));
        List<Component> post = new ArrayList<>();
        Player anna = spieler(true, post);
        naht.platz = false;
        assertTrue(s.teamGib(anna, "Anna", de.freimarken.kern.Werkzeugbuch.Tat.KAUF, "laterne",
                "Team").contains("keinen freien Platz"));
        assertTrue(wzAblage.von(anna.getUniqueId()).isEmpty(), "nichts geschrieben");
        assertTrue(naht.gegeben.isEmpty());
        assertTrue(post.isEmpty(), "bei einer Absage liest der Spieler nichts [F6]");
        naht.platz = true;
        assertTrue(s.teamGib(anna, "Anna", de.freimarken.kern.Werkzeugbuch.Tat.KAUF, "schwert",
                "Team").contains("Unbekannte Art"));
    }

    @Test
    @DisplayName("43f-1 - /schmied: die Wurzel haengt im echten Befehlsbaum und laeuft ihren Zweig")
    void wurzelDispatcht() throws Exception {
        Befehlsprobe baum = new Befehlsprobe(List.of(schmied(new SpeicherKasse(0L)).schmied()));
        Spielerprobe wer = new Spielerprobe("Anna", UUID.randomUUID(), SchmiedBefehle.RECHT);
        Befehlsdeckung.jederZweig(b -> baum.tippe(b, wer), "schmied", "schmied");
    }
}
