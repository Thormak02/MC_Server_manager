package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Auftrag;
import de.freimarken.kern.Auftragsbuch;
import de.freimarken.kern.Auftragswerte;
import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.SpeicherAbholfach;
import de.freimarken.kern.SpeicherAuftraege;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Treuhand;
import de.freimarken.kern.Zug;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** /auftrag entfernen - das Team nimmt einen offenen Auftrag vom Brett [09.12.2026, A21]. */
@DisplayName("Auftragsbrett - /auftrag entfernen (Bahn A, A21/A22)")
class AuftraegeBahnAEntfernenTest {

    private static final UUID GEBER = new UUID(0L, 51L);
    private static final UUID NEHMER = new UUID(0L, 52L);
    private static final UUID TEAM = new UUID(0L, 53L);

    private final Instant jetzt = Instant.parse("2026-12-09T20:00:00Z");
    /** 0: Zug normal; 1: Zug schreibt fest und meldet dann Ungewiss. */
    private final AtomicInteger zugArt = new AtomicInteger(0);
    /** 0: Geber da; 1: nicht da. */
    private final AtomicInteger boteArt = new AtomicInteger(1);
    /** Wer trotz boteArt 0 nicht da ist [A22]. */
    private final java.util.Set<UUID> abwesend = new java.util.HashSet<>();
    private final List<String> gesendet = new ArrayList<>();
    private final List<String> protokoll = new ArrayList<>();
    private SpeicherAuftraege ablage;
    private SpeicherKasse kasse;
    private Treuhand treuhand;
    private Auftragsbuch buch;
    private AuftragBefehle befehle;

    @BeforeEach
    void frisch() {
        ablage = new SpeicherAuftraege();
        kasse = new SpeicherKasse(100_000L);
        treuhand = new Treuhand(new SpeicherKasse(0L));
        Speicherzug speicherzug = new Speicherzug();
        Zug zug = new Zug() {
            @Override
            public <T> T fuehreAus(Supplier<T> tat) {
                if (zugArt.get() == 1) {
                    speicherzug.fuehreAus(tat);
                    throw new Zug.Ungewiss(new IllegalStateException("Absturz"));
                }
                return speicherzug.fuehreAus(tat);
            }
        };
        buch = new Auftragsbuch(ablage, kasse, treuhand, zug,
                () -> new Auftragswerte(true, 5, 0L, 100L, 14, 0, 3), () -> 0, () -> jetzt);
        Logger log = Logger.getAnonymousLogger();
        log.setUseParentHandlers(false);
        log.addHandler(new Handler() {
            @Override
            public void publish(LogRecord r) {
                protokoll.add(r.getLevel() + " " + r.getMessage());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        befehle = new AuftragBefehle(() -> buch, wer -> "Gerd", Sprachprobe.spracheAusDemJar(),
                log, (wer, satz, e) -> {
                    // Die Mitschrift VOR dem Senden (Lehre mitschrift-sieht-keinen-wurf).
                    gesendet.add(satz + " " + new TreeMap<>(e.werte()));
                    return boteArt.get() == 0 && !abwesend.contains(wer);
                });
    }

    private static String text(List<Component> zeilen) {
        StringBuilder s = new StringBuilder();
        zeilen.forEach(z -> s.append(PlainTextComponentSerializer.plainText().serialize(z))
                .append('|'));
        return s.toString();
    }

    private String alsTeam(UUID wer, long nr, String grund) {
        return text(befehle.alsTeam(AuftragBefehle.RECHT::equals, wer,
                w -> befehle.entferne(w, nr, grund)));
    }

    private long erstattet() {
        return kasse.verlauf(GEBER, 100).stream()
                .filter(b -> b.grund() == Buchungsgrund.AUFTRAG_ERSTATTET).count();
    }

    /** Liefer 5 Stueck fuer 1.000, davon 2 geliefert: offener Rest 600. */
    private Auftrag teilgeliefert() {
        Auftrag a = buch.einstellen(GEBER, "muster-weizen", 5, 1_000L, "").auftrag();
        assertEquals(Auftragsbuch.Bescheid.GUT,
                buch.liefern(NEHMER, a.id(), "muster-weizen", 2).bescheid());
        assertEquals(600L, ablage.hole(a.id()).orElseThrow().rest());
        return a;
    }

    @Test
    @DisplayName("31kc-51 - OFFEN mit Teillieferung: Rest genau einmal an den Geber"
            + " (AUFTRAG_ERSTATTET), Gebuehr nicht, Zustand zurueck, eine Protokollzeile mit"
            + " Team und Grund; zweimal entfernen zahlt einmal")
    void teillieferung() {
        Auftrag a = teilgeliefert();
        long vorher = kasse.guthaben(GEBER);
        String antwort = alsTeam(TEAM, a.id(), "  anstoessiger Text  ");
        assertTrue(antwort.contains("Auftrag " + a.id() + " ist vom Brett")
                && antwort.contains("600"), antwort);
        assertEquals(vorher + 600L, kasse.guthaben(GEBER));
        assertEquals(1L, erstattet());
        assertEquals(0L, treuhand.stand());
        Auftrag nach = ablage.hole(a.id()).orElseThrow();
        assertEquals(Auftrag.Zustand.ZURUECK, nach.zustand());
        assertEquals(0L, nach.rest());
        assertEquals("anstoessiger Text", ablage.vermerk(a.id()));
        assertEquals(Optional.of(TEAM), ablage.entschiedenVon(a.id()));
        assertEquals(List.of("INFO Auftrag " + a.id() + " entfernt von " + TEAM
                + ": anstoessiger Text - 600 zurueck an " + GEBER), protokoll);

        String zweit = alsTeam(TEAM, a.id(), "nochmal");
        assertTrue(zweit.contains("haengt nicht mehr am Brett"), zweit);
        assertEquals(vorher + 600L, kasse.guthaben(GEBER));
        assertEquals(1L, erstattet());
        assertEquals(1, protokoll.size(), protokoll.toString());
        assertEquals("anstoessiger Text", ablage.vermerk(a.id()));
    }

    @Test
    @DisplayName("31kc-52 - FERTIG und STREIT: Absage mit dem wahren Weg, nichts gebucht,"
            + " Zustand bleibt (ANGENOMMEN ist seit A22 erlaubt, siehe 31kc-60)")
    void nichtOffen() {
        Auftrag a = buch.einstellenDienst(GEBER, 1_000L, "Zaun streichen").auftrag();
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.annehmen(NEHMER, a.id()).bescheid());
        long vorher = kasse.guthaben(GEBER);

        assertEquals(Auftragsbuch.Bescheid.GUT, buch.fertigMelden(NEHMER, a.id()).bescheid());
        String fertig = alsTeam(TEAM, a.id(), "weg damit");
        assertTrue(fertig.contains("ist fertig gemeldet") && !fertig.contains("angenommen"),
                fertig);
        assertEquals(Auftrag.Zustand.FERTIG, ablage.hole(a.id()).orElseThrow().zustand());

        assertEquals(Auftragsbuch.Bescheid.GUT,
                buch.ablehnen(GEBER, a.id(), "nur halb gestrichen").bescheid());
        String streit = alsTeam(TEAM, a.id(), "weg damit");
        assertTrue(streit.contains("/auftrag entscheiden"), streit);
        assertEquals(Auftrag.Zustand.STREIT, ablage.hole(a.id()).orElseThrow().zustand());

        assertEquals(vorher, kasse.guthaben(GEBER));
        assertEquals(0L, erstattet());
        assertEquals(1_000L, treuhand.stand());
        assertEquals(List.of(), protokoll);
        assertEquals(List.of(), gesendet);
    }

    @Test
    @DisplayName("31kc-53 - ohne Recht abgewiesen (das Buch wird nicht gefragt); die Konsole"
            + " (null) darf; ein leerer Grund wird abgewiesen")
    void rechtUndKonsole() {
        Auftrag a = buch.einstellenDienst(GEBER, 1_000L, "Zaun streichen").auftrag();
        long vorher = kasse.guthaben(GEBER);
        String ohne = text(befehle.alsTeam(r -> false, TEAM,
                w -> befehle.entferne(w, a.id(), "weg")));
        assertTrue(ohne.contains("dir fehlt das Recht"), ohne);
        assertEquals(Auftrag.Zustand.OFFEN, ablage.hole(a.id()).orElseThrow().zustand());
        assertEquals(vorher, kasse.guthaben(GEBER));

        String leer = alsTeam(TEAM, a.id(), "   ");
        assertTrue(leer.contains("Der Grund fehlt"), leer);
        assertEquals(Auftrag.Zustand.OFFEN, ablage.hole(a.id()).orElseThrow().zustand());

        String konsole = alsTeam(null, a.id(), "Werbung");
        assertTrue(konsole.contains("ist vom Brett"), konsole);
        assertEquals(vorher + 1_000L, kasse.guthaben(GEBER));
        assertEquals(Optional.empty(), ablage.entschiedenVon(a.id()));
        assertEquals(List.of("INFO Auftrag " + a.id() + " entfernt von Konsole: Werbung - 1000"
                + " zurueck an " + GEBER), protokoll);
    }

    @Test
    @DisplayName("31kc-54 - Geber da: sein Satz mit Grund und Betrag, danach gelesen; Geber"
            + " weg: die Marke bleibt, beim Beitritt genau EINE Zeile mit dem Grund")
    void geberDaUndWeg() {
        Auftrag da = buch.einstellenDienst(GEBER, 1_000L, "Zaun streichen").auftrag();
        boteArt.set(0);
        alsTeam(TEAM, da.id(), "Beleidigung");
        assertEquals(List.of("ENTFERNT {betrag=1.000 Mark, grund=Beleidigung, nr="
                + da.id() + "}"), gesendet);
        assertEquals(List.of(), buch.ungeleseneFuer(GEBER));

        Auftrag weg = teilgeliefert();
        boteArt.set(1);
        gesendet.clear();
        alsTeam(TEAM, weg.id(), "Werbung fuer fremde Server");
        assertEquals(1, buch.ungeleseneFuer(GEBER).size());

        List<String> beitritt = new ArrayList<>();
        Auftragmenue menue = new Auftragmenue(buch, new SpeicherAbholfach(), () -> jetzt,
                b -> b + " M", muster -> new Auftragmenue.Bild("Weizen", "wheat"),
                (wer, satz, e) -> {
                    beitritt.add(satz + " " + new TreeMap<>(e.werte()));
                    return true;
                }, protokoll::add);
        menue.liefereHinweise(GEBER);
        assertEquals(List.of("BEITRITT_ENTFERNT_WARE {grund=Werbung fuer fremde Server, nr="
                + weg.id() + ", stueck=2}"), beitritt);
        beitritt.clear();
        menue.liefereHinweise(GEBER);
        assertEquals(List.of(), beitritt, "EINMAL");

        // Ein Zurueckziehen des Gebers setzt keine Marke und ist kein "entfernt".
        Auftrag selbst = buch.einstellenDienst(GEBER, 1_000L, "Holz hacken").auftrag();
        assertEquals(Auftragsbuch.Bescheid.GUT,
                buch.zurueckziehen(GEBER, selbst.id()).bescheid());
        menue.liefereHinweise(GEBER);
        assertEquals(List.of(), beitritt);
    }

    @Test
    @DisplayName("31kc-55 - Zug ungewiss: 'vielleicht gebucht', kein Satz an den Geber, die"
            + " Marke liegt fuer den Beitritt; ein zweiter Versuch zahlt nicht noch einmal")
    void ungewiss() {
        Auftrag a = teilgeliefert();
        long vorher = kasse.guthaben(GEBER);
        boteArt.set(0);
        zugArt.set(1);
        String antwort = alsTeam(TEAM, a.id(), "Spam");
        assertEquals("Ob Auftrag " + a.id() + " vom Brett ist, liess sich nicht feststellen"
                + " - vielleicht gebucht. Sieh im Protokoll nach, bevor du es wiederholst;"
                + " doppelt bucht ein zweiter Versuch nicht.|", antwort);
        assertTrue(!antwort.contains("Das Team prueft"), antwort);
        assertEquals(List.of(), gesendet);
        assertEquals(1, protokoll.size(), protokoll.toString());
        assertTrue(protokoll.get(0).startsWith("WARNING Auftrag " + a.id()
                + ": Entfernen ungewiss") && protokoll.get(0).contains("Spam"), protokoll.get(0));
        assertEquals(1, buch.ungeleseneFuer(GEBER).size());

        zugArt.set(0);
        String zweit = alsTeam(TEAM, a.id(), "Spam");
        assertTrue(zweit.contains("haengt nicht mehr am Brett"), zweit);
        assertEquals(vorher + 600L, kasse.guthaben(GEBER));
        assertEquals(1L, erstattet());
    }

    /** Ein angenommener Dienst fuer 1.000 [A22]. */
    private Auftrag angenommen() {
        Auftrag a = buch.einstellenDienst(GEBER, 1_000L, "Zaun streichen").auftrag();
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.annehmen(NEHMER, a.id()).bescheid());
        return a;
    }

    private Auftragmenue menue(List<String> beitritt) {
        return new Auftragmenue(buch, new SpeicherAbholfach(), () -> jetzt,
                b -> b + " M", muster -> new Auftragmenue.Bild("Weizen", "wheat"),
                (wer, satz, e) -> {
                    beitritt.add(wer + " " + satz + " " + new TreeMap<>(e.werte()));
                    return true;
                }, protokoll::add);
    }

    @Test
    @DisplayName("31kc-60 - ANGENOMMENER Dienst [A22]: Belohnung genau einmal an den Geber"
            + " (AUFTRAG_ERSTATTET), Gebuehr nicht, Zustand zurueck, EINE Protokollzeile mit"
            + " dem Nehmer; Geber und Nehmer da: je ihr Satz, danach beide gelesen")
    void angenommenDa() {
        Auftrag a = angenommen();
        long vorher = kasse.guthaben(GEBER);
        boteArt.set(0);
        String antwort = alsTeam(TEAM, a.id(), "Beleidigung im Text");
        assertTrue(antwort.contains("Auftrag " + a.id() + " ist vom Brett")
                && antwort.contains("1.000"), antwort);
        assertEquals(vorher + 1_000L, kasse.guthaben(GEBER));
        assertEquals(1L, erstattet());
        assertEquals(0L, treuhand.stand());
        Auftrag nach = ablage.hole(a.id()).orElseThrow();
        assertEquals(Auftrag.Zustand.ZURUECK, nach.zustand());
        assertEquals(NEHMER, nach.nehmer());
        assertEquals(List.of("INFO Auftrag " + a.id() + " entfernt von " + TEAM
                + ": Beleidigung im Text - 1000 zurueck an " + GEBER + " (Nehmer " + NEHMER
                + ")"), protokoll);
        assertEquals(List.of("ENTFERNT {betrag=1.000 Mark, grund=Beleidigung im Text, nr="
                + a.id() + "}", "NEHMER_ENTFERNT {grund=Beleidigung im Text, nr=" + a.id()
                + "}"), gesendet);
        assertEquals(List.of(), buch.ungeleseneFuer(GEBER));
        assertEquals(List.of(), buch.ungeleseneFuerNehmer(NEHMER));

        String zweit = alsTeam(TEAM, a.id(), "nochmal");
        assertTrue(zweit.contains("haengt nicht mehr am Brett"), zweit);
        assertEquals(1L, erstattet());
        assertEquals(1, protokoll.size(), protokoll.toString());
    }

    @Test
    @DisplayName("31kc-61 - ANGENOMMENER Dienst, Nehmer weg [A22]: seine Marke bleibt, beim"
            + " Beitritt genau EINE Zeile NEHMER_BEITRITT_ENTFERNT mit dem Grund, beim zweiten"
            + " nichts; der Geber wie A21")
    void angenommenNehmerWeg() {
        Auftrag a = angenommen();
        boteArt.set(0);
        abwesend.add(NEHMER);
        alsTeam(TEAM, a.id(), "Werbung fuer fremde Server");
        assertEquals(List.of(), buch.ungeleseneFuer(GEBER));
        assertEquals(1, buch.ungeleseneFuerNehmer(NEHMER).size());

        List<String> beitritt = new ArrayList<>();
        Auftragmenue m = menue(beitritt);
        m.liefereHinweise(NEHMER);
        assertEquals(List.of(NEHMER + " NEHMER_BEITRITT_ENTFERNT {grund=Werbung fuer fremde"
                + " Server, nr=" + a.id() + "}"), beitritt);
        beitritt.clear();
        m.liefereHinweise(NEHMER);
        assertEquals(List.of(), beitritt, "EINMAL");

        // Der Geber weg: seine Zeile wie A21 (BEITRITT_ENTFERNT), auch beim Dienst.
        Auftrag b = angenommen();
        abwesend.add(GEBER);
        gesendet.clear();
        alsTeam(TEAM, b.id(), "Spam");
        m.liefereHinweise(GEBER);
        assertEquals(List.of(GEBER + " BEITRITT_ENTFERNT {grund=Spam, nr=" + b.id() + "}"),
                beitritt);
    }

    @Test
    @DisplayName("31kc-62 - ANGENOMMENER Dienst, Zug ungewiss [A22]: 'vielleicht gebucht',"
            + " kein Satz an Geber oder Nehmer, beide Marken liegen; ein zweiter Versuch zahlt"
            + " nicht noch einmal")
    void angenommenUngewiss() {
        Auftrag a = angenommen();
        long vorher = kasse.guthaben(GEBER);
        boteArt.set(0);
        zugArt.set(1);
        String antwort = alsTeam(TEAM, a.id(), "Spam");
        assertTrue(antwort.contains("vielleicht gebucht"), antwort);
        assertEquals(List.of(), gesendet);
        assertEquals(1, buch.ungeleseneFuer(GEBER).size());
        assertEquals(1, buch.ungeleseneFuerNehmer(NEHMER).size());

        zugArt.set(0);
        String zweit = alsTeam(TEAM, a.id(), "Spam");
        assertTrue(zweit.contains("haengt nicht mehr am Brett"), zweit);
        assertEquals(vorher + 1_000L, kasse.guthaben(GEBER));
        assertEquals(1L, erstattet());
    }

    /** Liefer 5 Stueck fuer 1.000, davon {@code stueck} geliefert. */
    private Auftrag geliefert(int stueck) {
        Auftrag a = buch.einstellen(GEBER, "muster-weizen", 5, 1_000L, "").auftrag();
        if (stueck > 0) {
            assertEquals(Auftragsbuch.Bescheid.GUT,
                    buch.liefern(NEHMER, a.id(), "muster-weizen", stueck).bescheid());
        }
        return a;
    }

    @Test
    @DisplayName("31kc-65 - Ware schon geliefert [A23]: Geber da -> ENTFERNT_WARE mit {stueck};"
            + " Geber weg -> beim Beitritt genau EINE Zeile BEITRITT_ENTFERNT_WARE; nichts"
            + " geliefert -> die Saetze ohne Zusatz")
    void wareSchonGeliefert() {
        Auftrag da = geliefert(3);
        boteArt.set(0);
        alsTeam(TEAM, da.id(), "Spam");
        assertEquals(List.of("ENTFERNT_WARE {betrag=400 Mark, grund=Spam, nr=" + da.id()
                + ", stueck=3}"), gesendet);
        assertEquals(List.of(), buch.ungeleseneFuer(GEBER));

        Auftrag weg = geliefert(3);
        boteArt.set(1);
        gesendet.clear();
        alsTeam(TEAM, weg.id(), "Werbung");
        assertEquals(1, buch.ungeleseneFuer(GEBER).size());
        List<String> beitritt = new ArrayList<>();
        Auftragmenue m = menue(beitritt);
        m.liefereHinweise(GEBER);
        assertEquals(List.of(GEBER + " BEITRITT_ENTFERNT_WARE {grund=Werbung, nr=" + weg.id()
                + ", stueck=3}"), beitritt);
        beitritt.clear();
        m.liefereHinweise(GEBER);
        assertEquals(List.of(), beitritt, "EINMAL");

        // Nichts geliefert: kein Zusatz, kein "0 Stueck" - online und beim Beitritt.
        Auftrag leerDa = geliefert(0);
        boteArt.set(0);
        gesendet.clear();
        alsTeam(TEAM, leerDa.id(), "Spam");
        assertEquals(List.of("ENTFERNT {betrag=1.000 Mark, grund=Spam, nr=" + leerDa.id()
                + "}"), gesendet);
        Auftrag leerWeg = geliefert(0);
        boteArt.set(1);
        alsTeam(TEAM, leerWeg.id(), "Werbung");
        m.liefereHinweise(GEBER);
        assertEquals(List.of(GEBER + " BEITRITT_ENTFERNT {grund=Werbung, nr=" + leerWeg.id()
                + "}"), beitritt);
    }

    @Test
    @DisplayName("31kc-66 - plugin.yml: das Recht freimarken.auftrag.schlichten nennt auch das"
            + " Entfernen angenommener Dienste [A23]")
    void rechtBeschreibung() throws java.io.IOException {
        String yml;
        try (java.io.InputStream in = getClass().getResourceAsStream("/plugin.yml")) {
            yml = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        }
        int recht = yml.indexOf("  freimarken.auftrag.schlichten:");
        assertTrue(recht >= 0, "Recht fehlt");
        assertTrue(yml.startsWith("    description: Streit um Dienstauftraege entscheiden,"
                + " offene Auftraege und angenommene Dienste entfernen (/auftrag)",
                yml.indexOf("    description:", recht)), "Beschreibung des Rechts");
    }

    @Test
    @DisplayName("31kc-64 - angenommener Dienst in eigener Sache: der Geber im Team bekommt"
            + " 'betrifft dich selbst', nichts gebucht, kein Protokoll, kein Satz [A22]")
    void eigeneSache() {
        Auftrag a = angenommen();
        long vorher = kasse.guthaben(GEBER);
        String antwort = alsTeam(GEBER, a.id(), "meins");
        assertTrue(antwort.contains("betrifft dich selbst"), antwort);
        assertEquals(Auftrag.Zustand.ANGENOMMEN, ablage.hole(a.id()).orElseThrow().zustand());
        assertEquals(vorher, kasse.guthaben(GEBER));
        assertEquals(0L, erstattet());
        assertEquals(List.of(), protokoll);
        assertEquals(List.of(), gesendet);
    }
}
