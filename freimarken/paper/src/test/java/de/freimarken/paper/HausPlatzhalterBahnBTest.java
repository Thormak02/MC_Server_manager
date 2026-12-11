package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Bankfach;
import de.freimarken.kern.Bankfachbuch;
import de.freimarken.kern.Bankfachwerte;
import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Haus;
import de.freimarken.kern.Hausbuch;
import de.freimarken.kern.Haushinweis;
import de.freimarken.kern.Hausvertrag;
import de.freimarken.kern.Hausverzeichnis;
import de.freimarken.kern.Hauswerte;
import de.freimarken.kern.Quader;
import de.freimarken.kern.SpeicherAbholfach;
import de.freimarken.kern.SpeicherBankfaecher;
import de.freimarken.kern.SpeicherHausmiete;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import java.lang.reflect.Proxy;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Platzhalter-Tafel der Hausmiete und des Bankfachs [10.12.2026, B31]: Jeder Zeilen-Bauer
 * wird ueber ALLE Werte seiner Eingabe getrieben (Bescheid, Ausgang, Hinweisart, Zustand der
 * Liste), die Seiten ueber den Aufbau aus HausBahnBWegSatzTest, und jede gebaute Zeile geht
 * durch die Sprache aus dem Jar. Zwei Faenger: ein Handler am Protokoll der Sprache (sie
 * meldet einen fehlenden Wert als SEVERE und sendet den Satz mit sichtbarer Klammer) und die
 * Frage "keine offene geschweifte Klammer im Text". Die Eingabewerte tragen selbst keine.
 *
 * <p>Getrieben wird die EINGABE der Bauer, nicht die Liste der Saetze: Eine Schleife ueber
 * alle Saetze setzte ihre Werte selbst ein und saehe nie, welche Werte die Naht einsetzt.
 */
class HausPlatzhalterBahnBTest {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();
    private static final Figurenliste.Klaenge KLAENGE = new Figurenliste.Klaenge(
            "probe:oeffnen", "probe:blaettern", "probe:bestaetigen", "probe:absage",
            "probe:erfolg");
    /** Betraege, die sich im Bild wiederfinden lassen. */
    private static final long BETRAG = 1_234L;
    private static final long KAUTION = 2_345L;
    private static final long REST = 345L;

    private final World altfurt = (World) Proxy.newProxyInstance(
            HausPlatzhalterBahnBTest.class.getClassLoader(), new Class<?>[] {World.class},
            (selbst, m, a) -> switch (m.getName()) {
                case "equals" -> selbst == a[0];
                case "hashCode" -> System.identityHashCode(selbst);
                default -> null;
            });
    private final SpeicherHausmiete echt = new SpeicherHausmiete();
    private final SpeicherKasse kasse = new SpeicherKasse(0L);
    private final Hauswerte werte = werte(true);
    private final Instant jetzt = LocalDate.of(2026, 12, 7).atTime(12, 0).atZone(ZONE)
            .toInstant();
    private final Hausverzeichnis verzeichnis = verzeichnis();
    private final Hausbuch buch = new Hausbuch(echt, kasse, new Speicherzug(), () -> werte,
            () -> verzeichnis, () -> jetzt, () -> ZONE);
    private final List<String> gesendet = new ArrayList<>();
    private final Player anna = spieler();
    private final HausBefehle befehle = new HausBefehle(buch, SPRACHE,
            Logger.getAnonymousLogger(), name -> "Anna".equals(name) ? ANNA : null,
            id -> ANNA.equals(id) ? "Anna" : null, id -> null);
    private final Figurenliste.Figur meinhard = new Figurenliste.Figur("hausverwalter",
            "altfurt", 0, 0, 0, 0F, "librarian", "plains", "Hausverwalter Meinhard", "haus",
            List.of());
    private final Spaeter spaeter = (ticks, was) -> () -> { };
    private Hausseiten s;

    /** Was die Sprache als SEVERE meldet, waehrend die Probe laeuft. */
    private final List<LogRecord> schwer = new ArrayList<>();
    private final Handler faenger = new Handler() {
        @Override
        public void publish(LogRecord r) {
            if (r.getLevel().intValue() >= Level.SEVERE.intValue()) {
                schwer.add(r);
            }
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
        }
    };
    /** Wie viele Zeilen die Faenger gesehen haben - eine leere Tafel prueft nichts. */
    private int gesehen;

    @BeforeEach
    void faengerAn() {
        Logger.getLogger(Sprache.class.getName()).addHandler(faenger);
        s = new Hausseiten(befehle, SPRACHE, name -> "altfurt".equals(name) ? altfurt : null);
        s.gibKlaenge(() -> KLAENGE);
        s.gibEingabe(new Dialogeingabe(SPRACHE, spaeter, Logger.getAnonymousLogger()),
                spaeter, (wer, figur, seite) -> s.seite(wer, figur, seite) != null);
    }

    @AfterEach
    void faengerAus() {
        Logger.getLogger(Sprache.class.getName()).removeHandler(faenger);
    }

    private static Haus haus(String schluessel, String name, int x) {
        return new Haus(schluessel, "patrizier", name, "altfurt", List.of(),
                List.of(new Quader(x, 0, 0, x + 5, 5, 5)), new Haus.Punkt(x + 1, 0, 1), null, 0);
    }

    private static Hausverzeichnis verzeichnis() {
        return Hausverzeichnis.pruefe(List.of(haus("anker", "Zum Anker", 0),
                haus("kate", "Die Kate", 100)), List.of("patrizier"), List.of()).verzeichnis();
    }

    private static Hauswerte werte(boolean an) {
        Map<String, Long> stufen = new LinkedHashMap<>();
        stufen.put("patrizier", 1_000L);
        return new Hauswerte(an, 3, 1, 2, 8, stufen, 12);
    }

    private Player spieler() {
        return (Player) Proxy.newProxyInstance(HausPlatzhalterBahnBTest.class.getClassLoader(),
                new Class<?>[] {Player.class}, (selbst, m, a) -> switch (m.getName()) {
                    case "hasPermission", "isOnline" -> true;
                    case "getUniqueId" -> ANNA;
                    case "getName" -> "Anna";
                    case "getLocation" -> new Location(altfurt, 1, 0, 1);
                    case "sendMessage" -> {
                        if (a != null && a.length == 1 && a[0] instanceof Component c) {
                            gesendet.add(Sprachprobe.nurText(c));
                        }
                        yield null;
                    }
                    case "equals" -> selbst == a[0];
                    case "hashCode" -> System.identityHashCode(selbst);
                    default -> m.getReturnType() == boolean.class ? false : null;
                });
    }

    private Hausvertrag vertrag(boolean gekuendigt, int ausfaelle) {
        return new Hausvertrag("anker", ANNA, 1_000L, KAUTION, LocalDate.of(2026, 12, 14),
                ausfaelle, gekuendigt, "Ankerstube", jetzt, 1L);
    }

    /** Beide Faenger ueber gebaute Zeilen; gibt den Text zurueck. */
    private String pruefe(String fall, List<Component> zeilen) {
        assertNotNull(zeilen, fall);
        assertFalse(zeilen.isEmpty(), fall + ": keine Zeile - dann prueft hier nichts");
        StringBuilder alles = new StringBuilder();
        for (Component z : zeilen) {
            String text = Sprachprobe.nurText(z);
            assertFalse(text.contains("{"), fall + ": offener Platzhalter in '" + text + "'");
            alles.append(text).append('\n');
            gesehen++;
        }
        return alles.toString();
    }

    /** Der Titel und jeder Eintrag einer Seite, mit den Werten, die die Seite einsetzt. */
    private void pruefeTafel(String fall, Menuetafel t) {
        if (t == null) {
            return;
        }
        pruefe(fall + " Titel", SPRACHE.bau(t.titel(), 1L, t.titelwerte()));
        for (Menuetafel.Eintrag e : t.eintraege()) {
            pruefe(fall + " Fach " + e.fach(), SPRACHE.bau(e.name(), 1L, e.einsatz()));
            pruefe(fall + " Fach " + e.fach() + " Erklaerung",
                    SPRACHE.bau(e.erklaerung(), 1L, e.einsatz()));
        }
    }

    private void keinSevere() {
        assertEquals(List.of(), schwer.stream().map(LogRecord::getMessage).toList(),
                "die Sprache meldete fehlende Werte");
    }

    @Test
    @DisplayName("31ug-1 - die Zeilen-Bauer der Hausmiete ueber JEDEN Bescheid, Ausgang und"
            + " Hinweis: kein offener Platzhalter, keine SEVERE-Zeile; Betraege kommen an")
    void hausBauerUeberAlleWerte() {
        int faelle = 0;
        for (Hausbuch.Bescheid b : Hausbuch.Bescheid.values()) {
            Hausbuch.Ergebnis e = new Hausbuch.Ergebnis(b, BETRAG, KAUTION, REST,
                    vertrag(false, 0));
            String fall = b.name();
            pruefe(fall + " miet", HausBefehle.mietZeilen(SPRACHE, e, "Zum Anker", werte));
            pruefe(fall + " zahl", HausBefehle.zahlZeilen(SPRACHE, e));
            pruefe(fall + " kuendig ja", HausBefehle.kuendigZeilen(SPRACHE, e, "anker",
                    "Zum Anker", true));
            pruefe(fall + " kuendig frage", HausBefehle.kuendigZeilen(SPRACHE, e, "anker",
                    "Zum Anker", false));
            pruefe(fall + " gast dazu", HausBefehle.gastZeilen(SPRACHE, e, "Zum Anker", "Bert",
                    true));
            pruefe(fall + " gast weg", HausBefehle.gastZeilen(SPRACHE, e, "Zum Anker", "Bert",
                    false));
            pruefe(fall + " gastfenster", HausBefehle.gastFensterZeilen(SPRACHE, e,
                    "Zum Anker", "Bert", true));
            pruefe(fall + " schild", HausBefehle.schildZeilen(SPRACHE, e, "Zum Anker",
                    "Ankerstube", 12));
            pruefe(fall + " raeum", HausBefehle.raeumZeilen(SPRACHE, e, "Zum Anker"));
            faelle += 9;
        }
        for (Hausbuch.Ausgang a : Hausbuch.Ausgang.values()) {
            for (String grund : new String[] {null, Hausbuch.GRUND_STEUERSCHULD}) {
                List<Component> z = HausBefehle.meldung(SPRACHE,
                        new Hausbuch.Posten(a, vertrag(false, 1), BETRAG, grund), "Zum Anker");
                boolean spricht = a == Hausbuch.Ausgang.GESPERRT
                        || a == Hausbuch.Ausgang.GERAEUMT || a == Hausbuch.Ausgang.BEENDET;
                assertEquals(spricht, !z.isEmpty(), a.name());
                if (spricht) {
                    String text = pruefe(a + " meldung " + grund, z);
                    assertTrue(text.contains(SPRACHE.betrag(BETRAG)), a + ": " + text);
                    assertTrue(text.contains("Zum Anker"), a + ": " + text);
                }
                faelle++;
            }
        }
        for (Haushinweis.Art art : Haushinweis.Art.values()) {
            String text = pruefe(art + " hinweis", HausBefehle.hinweisZeilen(SPRACHE,
                    new Haushinweis(1L, ANNA, "anker", art, jetzt), "Zum Anker"));
            assertTrue(text.contains("Zum Anker"), art + ": " + text);
            faelle++;
        }
        pruefe("hausWeg", HausBefehle.hausWeg(SPRACHE, "anker"));
        faelle++;
        // Der Schildhinweis beim Beitritt [B37]: ein Vertrag mit Fuellschild.
        String schild = pruefe("schildhinweis", HausBefehle.schildHinweisZeilen(SPRACHE,
                List.of(new Hausvertrag("anker", ANNA, 1_000L, KAUTION,
                        LocalDate.of(2026, 12, 14), 0, false, String.valueOf((char) 0x3164),
                        jetzt, 1L)), haus -> new Haus(haus, "patrizier", "Zum Anker", "altfurt",
                        List.of(), List.of(new Quader(0, 0, 0, 5, 5, 5)), new Haus.Punkt(1, 0, 1),
                        null, 0)));
        assertTrue(schild.contains("Zum Anker"), schild);
        faelle++;
        assertEquals(Hausbuch.Bescheid.values().length * 9
                + Hausbuch.Ausgang.values().length * 2 + Haushinweis.Art.values().length + 2,
                faelle);
        // Stichproben: die Naht setzt die Werte ein, die sie bekam.
        Hausbuch.Ergebnis gut = new Hausbuch.Ergebnis(Hausbuch.Bescheid.GUT, BETRAG, KAUTION,
                REST, vertrag(false, 0));
        String gemietet = pruefe("gut", HausBefehle.mietZeilen(SPRACHE, gut, "Zum Anker",
                werte));
        assertTrue(gemietet.contains(SPRACHE.betrag(BETRAG)) && gemietet.contains("Zum Anker"),
                gemietet);
        String frage = pruefe("frage", HausBefehle.kuendigZeilen(SPRACHE, gut, "anker",
                "Zum Anker", false));
        assertTrue(frage.contains(SPRACHE.betrag(KAUTION)), frage);
        String teil = pruefe("teil", HausBefehle.zahlZeilen(SPRACHE, new Hausbuch.Ergebnis(
                Hausbuch.Bescheid.TEILWEISE, BETRAG, 0L, REST, null)));
        assertTrue(teil.contains(SPRACHE.betrag(BETRAG)) && teil.contains(SPRACHE.betrag(REST)),
                teil);
        assertTrue(gesehen >= faelle - 8, "gesehen: " + gesehen);
        keinSevere();
    }

    @Test
    @DisplayName("31ug-2 - die Liste /haus in jedem Zustand und das Weltschild frei, bewohnt"
            + " und ohne Namensschild: kein offener Platzhalter, keine SEVERE-Zeile")
    void listeUndWeltschild() {
        java.util.function.Function<String, Haus> haeuser = verzeichnis::mitSchluessel;
        List<Haus> frei = List.of(verzeichnis.mitSchluessel("kate"));
        Map<String, String> gaeste = Map.of("anker", "Bert, Carla");
        String voll = pruefe("liste voll", HausBefehle.listeZeilen(SPRACHE,
                List.of(vertrag(false, 0)), gaeste, BETRAG, frei, werte, haeuser));
        assertTrue(voll.contains("Bert, Carla") && voll.contains(SPRACHE.betrag(BETRAG))
                && voll.contains("Die Kate"), voll);
        pruefe("liste gesperrt", HausBefehle.listeZeilen(SPRACHE, List.of(vertrag(false, 2)),
                Map.of(), 0L, frei, werte, haeuser));
        pruefe("liste gekuendigt", HausBefehle.listeZeilen(SPRACHE, List.of(vertrag(true, 0)),
                Map.of(), 0L, List.of(), werte, haeuser));
        pruefe("liste leer", HausBefehle.listeZeilen(SPRACHE, List.of(), Map.of(), 0L, frei,
                werte, haeuser));
        pruefe("liste aus", HausBefehle.listeZeilen(SPRACHE, List.of(), Map.of(), 0L, frei,
                werte(false), haeuser));
        Haus anker = verzeichnis.mitSchluessel("anker");
        pruefe("schild frei", Hausschildwache.schildzeilen(SPRACHE, anker, null, null));
        String bewohnt = pruefe("schild bewohnt", Hausschildwache.schildzeilen(SPRACHE, anker,
                vertrag(false, 0), "Anna"));
        assertTrue(bewohnt.contains("Ankerstube") && bewohnt.contains("Anna"), bewohnt);
        pruefe("schild ohne spieler", Hausschildwache.schildzeilen(SPRACHE, anker,
                vertrag(false, 0), null));
        assertTrue(gesehen >= 20, "gesehen: " + gesehen);
        keinSevere();
    }

    @Test
    @DisplayName("31ug-3 - die Hausseiten von der Miete bis zur Kuendigung, mit Schuld und"
            + " Kaemmerer: jeder Titel, jeder Knopf und jede gesendete Zeile ohne offenen"
            + " Platzhalter, keine SEVERE-Zeile")
    void hausseiten() {
        kasse.gutschreiben(ANNA, 20_000L, Buchungsgrund.TAGESBONUS);
        List<String> vorher = List.of("", Hausseiten.HAUS + "anker",
                Hausseiten.JA_MIETEN + "anker", Hausseiten.TU_MIETEN + "anker");
        List<String> nachher = List.of("", Hausseiten.HAUS + "anker", Hausseiten.HAUS + "kate",
                Hausseiten.HEIM + "anker", Hausseiten.SCHILD + "anker",
                Hausseiten.EINLADEN + "anker", Hausseiten.GAESTE + "anker",
                Hausseiten.GAST_WEG + "anker:Bert", Hausseiten.GAESTE_NACH_TAT + "anker",
                Hausseiten.JA_MIETEN + "anker", Hausseiten.TU_MIETEN + "anker",
                Hausseiten.JA_ZAHLEN, Hausseiten.TU_ZAHLEN);
        int seiten = 0;
        for (String seite : vorher) {
            pruefeTafel(seite, s.seite(anna, meinhard, seite));
            seiten++;
        }
        Hausvertrag v = buch.vertrag("anker");
        assertNotNull(v, "gemietet");
        for (String seite : nachher) {
            pruefeTafel(seite, s.seite(anna, meinhard, seite));
            seiten++;
        }
        // Die Fenster-Rueckwege: Schild gut und unbrauchbar, Gast unbekannt und selbst.
        s.nachSchildFenster(anna, meinhard, verzeichnis.mitSchluessel("anker"), "Ankerstube",
                v.gemietetAm());
        s.nachSchildFenster(anna, meinhard, verzeichnis.mitSchluessel("anker"), "!!",
                v.gemietetAm());
        s.nachGastFenster(anna, meinhard, verzeichnis.mitSchluessel("anker"), "Bert",
                v.gemietetAm());
        s.nachGastFenster(anna, meinhard, verzeichnis.mitSchluessel("anker"), "Anna",
                v.gemietetAm());
        // Schuld: gesperrtes Haus und Hausschuld - Zahlknopf, Ja-Seite, Kaemmerer.
        assertTrue(echt.setzeMiete(buch.vertrag("anker"), LocalDate.of(2026, 12, 7), 1));
        echt.mehreHausschuld(ANNA, 700L, jetzt);
        for (String seite : List.of("", Hausseiten.HAUS + "anker", Hausseiten.JA_ZAHLEN,
                Hausseiten.KF_JA_ZAHLEN)) {
            pruefeTafel(seite, seite.equals(Hausseiten.KF_JA_ZAHLEN)
                    ? s.kaemmererSeite(anna, meinhard, seite, () -> null)
                    : s.seite(anna, meinhard, seite));
            seiten++;
        }
        Menuetafel.Eintrag knopf = s.kaemmererKnopf(anna, 3);
        assertNotNull(knopf, "mit Schuld gibt es den Knopf");
        pruefe("kaemmererknopf", SPRACHE.bau(knopf.name(), 1L, knopf.einsatz()));
        pruefe("kaemmererknopf erklaerung", SPRACHE.bau(knopf.erklaerung(), 1L,
                knopf.einsatz()));
        pruefeTafel("kf tu", s.kaemmererSeite(anna, meinhard, Hausseiten.KF_TU_ZAHLEN + "1",
                () -> null));
        pruefeTafel(Hausseiten.TU_ZAHLEN, s.seite(anna, meinhard, Hausseiten.TU_ZAHLEN));
        pruefeTafel("kuendigen ja", s.seite(anna, meinhard, Hausseiten.JA_KUENDIGEN + "anker"));
        pruefeTafel("kuendigen tu", s.seite(anna, meinhard, Hausseiten.TU_KUENDIGEN + "anker"));
        pruefeTafel("nach kuendigung", s.seite(anna, meinhard, Hausseiten.HAUS + "anker"));
        for (String zeile : gesendet) {
            assertFalse(zeile.contains("{"), "gesendet: " + zeile);
        }
        assertTrue(gesendet.size() >= 8, "gesendet: " + gesendet);
        assertEquals(21, seiten);
        assertTrue(gesehen >= 60, "gesehen: " + gesehen);
        keinSevere();
    }

    @Test
    @DisplayName("31ug-4 - das Bankfach: Zeilen-Bauer ueber JEDEN Bescheid, die Liste in jedem"
            + " Zustand, das Fenster fern und ohne Fach: kein offener Platzhalter, keine"
            + " SEVERE-Zeile")
    void bankfach() {
        Bankfachwerte bw = new Bankfachwerte(true, Map.of("klein",
                new Bankfachwerte.Groesse(3, 1_500L)), 2, 3, 7);
        Bankfach fach = new Bankfach(1L, ANNA, 2, "klein", 27, 1_500L,
                LocalDate.of(2026, 12, 14), 0, "", 1L, jetzt, null);
        Bankfach gesperrt = new Bankfach(2L, ANNA, 3, "klein", 27, 1_500L,
                LocalDate.of(2026, 12, 7), 1, "", 1L, jetzt, null);
        int faelle = 0;
        for (Bankfachbuch.Bescheid b : Bankfachbuch.Bescheid.values()) {
            Bankfachbuch.Ergebnis e = new Bankfachbuch.Ergebnis(b, BETRAG, REST, 5, fach);
            pruefe(b + " miet", BankfachBefehle.mietZeilen(SPRACHE, e, "klein", bw));
            pruefe(b + " zahl", BankfachBefehle.zahlZeilen(SPRACHE, e));
            pruefe(b + " kuendig ja", BankfachBefehle.kuendigZeilen(SPRACHE, e, 2, true));
            pruefe(b + " kuendig frage", BankfachBefehle.kuendigZeilen(SPRACHE, e, 2, false));
            faelle += 4;
        }
        assertEquals(Bankfachbuch.Bescheid.values().length * 4, faelle);
        String liste = pruefe("liste", BankfachBefehle.listeZeilen(SPRACHE,
                List.of(fach, gesperrt), bw));
        assertTrue(liste.contains(SPRACHE.betrag(1_500L)) && liste.contains("klein"), liste);
        pruefe("liste leer", BankfachBefehle.listeZeilen(SPRACHE, List.of(), bw));
        pruefe("liste aus", BankfachBefehle.listeZeilen(SPRACHE, List.of(fach),
                new Bankfachwerte(false, Map.of(), 0, 3)));
        String gemietet = pruefe("gemietet", BankfachBefehle.mietZeilen(SPRACHE,
                new Bankfachbuch.Ergebnis(Bankfachbuch.Bescheid.GUT, BETRAG, 0L, 0, fach),
                "klein", bw));
        assertTrue(gemietet.contains(SPRACHE.betrag(BETRAG)), gemietet);
        Bankfachbuch bb = new Bankfachbuch(new SpeicherBankfaecher(), new SpeicherAbholfach(),
                kasse, new Speicherzug(), () -> bw, () -> jetzt, () -> ZONE);
        Bankfachfenster fenster = new Bankfachfenster(bb, SPRACHE, spaeter,
                Logger.getAnonymousLogger());
        pruefe("fenster fern", fenster.oeffne(anna, 2, null));
        pruefe("fenster kein fach", fenster.oeffne(anna, 2, new Location(altfurt, 1, 0, 1)));
        assertTrue(gesehen > faelle, "gesehen: " + gesehen);
        keinSevere();
    }

    @Test
    @DisplayName("31ug-5 - die Faenger greifen: ein Satz ohne seinen Wert gibt eine SEVERE-Zeile"
            + " und eine sichtbare Klammer")
    void faengerGreifen() {
        List<Component> ohneWert = SPRACHE.bau(HausSatz.GEMIETET, 1L, Einsatz.keine());
        assertTrue(ohneWert.stream().map(Sprachprobe::nurText).anyMatch(t -> t.contains("{")),
                "sichtbare Klammer");
        assertFalse(schwer.isEmpty(), "die Sprache meldet SEVERE");
    }
}
