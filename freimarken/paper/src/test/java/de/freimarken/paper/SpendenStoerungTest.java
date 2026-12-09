package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Bundesprojektablage;
import de.freimarken.kern.Bundesprojektbuch;
import de.freimarken.kern.Bundesprojektwerte;
import de.freimarken.kern.Kasse;
import de.freimarken.kern.Kosmetikablage;
import de.freimarken.kern.Kosmetikwerte;
import de.freimarken.kern.SpeicherBundesprojekte;
import de.freimarken.kern.Zug;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Stoerungen an {@code /spenden} und {@code /bundesprojekt} [07.12.2026, Gutachten J1]:
 * Ein ungewisses Festschreiben sagt NICHT "nichts gebucht" - sonst spendet der Spieler
 * noch einmal und zahlt doppelt. Eine Liste, deren Datenbank mitten im Lesen ausfaellt,
 * antwortet mit dem Stoerungssatz statt mit Brigadiers englischer Absage.
 */
@DisplayName("Bundesprojekte: ungewisses Festschreiben und gestoerte Listen")
class SpendenStoerungTest {

    private static <T> T attrappe(Class<T> art, InvocationHandler wer) {
        return art.cast(Proxy.newProxyInstance(SpendenStoerungTest.class.getClassLoader(),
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

    /** Reich genug fuer jede Spende - sonst endet die Vorpruefung vor dem Zug. */
    private static Kasse reicheKasse() {
        return attrappe(Kasse.class, (selbst, m, a) -> switch (m.getName()) {
            case "guthaben" -> 1_000_000L;
            case "abbuchen" -> true;
            default -> standard(selbst, m, a);
        });
    }

    /** Fuehrt die Tat aus und wirft DANACH: Das Festschreiben kam womoeglich an. */
    private static Zug ungewisserZug() {
        return new Zug() {
            @Override
            public <T> T fuehreAus(Supplier<T> tat) {
                tat.get();
                throw new Zug.Ungewiss(new IllegalStateException("Netz ist weg"));
            }
        };
    }

    private static Bundesprojektbuch buch(Bundesprojektablage ablage, Zug zug) {
        return new Bundesprojektbuch(ablage, () -> Bundesprojektwerte.VORGABE, reicheKasse(),
                attrappe(Kosmetikablage.class, SpendenStoerungTest::standard),
                () -> Kosmetikwerte.VORGABE, zug);
    }

    private static Player spieler() {
        UUID kennung = UUID.randomUUID();
        return attrappe(Player.class, (selbst, m, a) -> switch (m.getName()) {
            case "hasPermission" -> true;
            case "getUniqueId" -> kennung;
            case "getName" -> "Anna";
            default -> standard(selbst, m, a);
        });
    }

    /** Merkt sich, was ins Protokoll geht. */
    private static final class Mitschrift extends Handler {
        final List<LogRecord> zeilen = new ArrayList<>();

        @Override
        public void publish(LogRecord zeile) {
            zeilen.add(zeile);
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
        }
    }

    private static Logger protokoll(Mitschrift mitschrift) {
        Logger logger = Logger.getAnonymousLogger();
        logger.setUseParentHandlers(false);
        logger.addHandler(mitschrift);
        return logger;
    }

    private static SpendenBefehle befehle(Bundesprojektbuch buch, Logger protokoll) {
        return new SpendenBefehle(buch, Sprachprobe.spracheAusDemJar(), List::of,
                kennung -> "Anna", () -> { }, protokoll, Clock.systemUTC());
    }

    private static String text(List<Component> zeilen) {
        return Sprachprobe.nurText(Component.join(JoinConfiguration.newlines(), zeilen));
    }

    private static void legeAn(Bundesprojektbuch buch) {
        assertEquals(Bundesprojektbuch.Neubescheid.ANGELEGT,
                buch.neu("leuchtturm", 500_000L, "Leuchtturm", Instant.EPOCH));
    }

    @Test
    @DisplayName("Spende mit ungewissem Festschreiben: kein 'nichts gebucht', sondern"
            + " nachsehen - und eine WARNING mit Spieler und Betrag")
    void spendeUngewiss() {
        Mitschrift mitschrift = new Mitschrift();
        Bundesprojektbuch buch = buch(new SpeicherBundesprojekte(), ungewisserZug());
        legeAn(buch);
        SpendenBefehle befehle = befehle(buch, protokoll(mitschrift));

        // 1000 liegt ueber der Mindestspende und unter bestaetigen-ab: direkt in den Zug.
        String antwort = text(befehle.spende(spieler(), "1000", "leuchtturm", false));
        assertFalse(antwort.contains("nichts gebucht"), antwort);
        assertTrue(antwort.contains("/mark verlauf"), antwort);
        assertTrue(antwort.contains("/spenden"), antwort);

        LogRecord zeile = mitschrift.zeilen.stream()
                .filter(z -> z.getMessage().contains("ungewiss")).findFirst().orElseThrow(
                        () -> new AssertionError("keine Ungewiss-Zeile: " + mitschrift.zeilen
                                .stream().map(LogRecord::getMessage).toList()));
        assertEquals(Level.WARNING, zeile.getLevel());
        assertTrue(zeile.getMessage().contains("Anna"), zeile.getMessage());
        assertTrue(zeile.getMessage().contains("1000"), zeile.getMessage());
        assertTrue(zeile.getMessage().contains("Ungewiss"), zeile.getMessage());
    }

    @Test
    @DisplayName("Schliessen mit ungewissem Festschreiben: das Team sieht mit"
            + " /bundesprojekt liste nach, kein 'nichts gebucht'")
    void schliessenUngewiss() {
        Mitschrift mitschrift = new Mitschrift();
        Bundesprojektbuch buch = buch(new SpeicherBundesprojekte(), ungewisserZug());
        legeAn(buch);
        SpendenBefehle befehle = befehle(buch, protokoll(mitschrift));

        String antwort = text(befehle.schliesse(spieler(), "leuchtturm"));
        assertFalse(antwort.contains("nichts gebucht"), antwort);
        assertTrue(antwort.contains("/bundesprojekt liste"), antwort);
        assertTrue(mitschrift.zeilen.stream().anyMatch(z -> z.getLevel() == Level.WARNING
                && z.getMessage().contains("ungewiss")
                && z.getMessage().contains("leuchtturm")), mitschrift.zeilen.stream()
                .map(LogRecord::getMessage).toList().toString());
    }

    /** Die Speicherablage, deren genannte Methoden werfen - die Verbindung riss mittendrin. */
    private static Bundesprojektablage reisstBei(Set<String> methoden) {
        SpeicherBundesprojekte echt = new SpeicherBundesprojekte();
        return attrappe(Bundesprojektablage.class, (selbst, m, a) -> {
            if (methoden.contains(m.getName())) {
                throw new IllegalStateException("Datenbankfehler beim Lesen");
            }
            try {
                return m.invoke(echt, a);
            } catch (InvocationTargetException wurf) {
                throw wurf.getCause();
            }
        });
    }

    @Test
    @DisplayName("Liste: faellt die Datenbank NACH den Projekten aus, kommt der"
            + " Stoerungssatz - kein Wurf an Brigadier")
    void listeGestoert() {
        Mitschrift mitschrift = new Mitschrift();
        Bundesprojektbuch buch = buch(reisstBei(Set.of("summe")), ungewisserZug());
        legeAn(buch);
        SpendenBefehle befehle = befehle(buch, protokoll(mitschrift));

        String antwort = text(befehle.liste(spieler()));
        assertTrue(antwort.contains("antwortet gerade nicht"), antwort);
        assertTrue(text(befehle.stock(spieler(), List.of(1000L)))
                .contains("antwortet gerade nicht"));
        assertTrue(mitschrift.zeilen.stream().anyMatch(z -> z.getLevel() == Level.WARNING
                && z.getMessage().contains("Liste gestoert")));
    }

    @Test
    @DisplayName("Teamliste: faellt die Datenbank bei der Spenderzahl aus, kommt der"
            + " Stoerungssatz - kein Wurf an Brigadier")
    void teamListeGestoert() {
        Mitschrift mitschrift = new Mitschrift();
        Bundesprojektbuch buch = buch(reisstBei(Set.of("spenderzahl")), ungewisserZug());
        legeAn(buch);
        SpendenBefehle befehle = befehle(buch, protokoll(mitschrift));

        String antwort = text(befehle.teamListe());
        assertTrue(antwort.contains("antwortet gerade nicht"), antwort);
        assertTrue(mitschrift.zeilen.stream().anyMatch(z -> z.getLevel() == Level.WARNING
                && z.getMessage().contains("Liste gestoert")));
    }

    @Test
    @DisplayName("Ohne Datenbank: eine eigene Warnung fuer die Bundesprojekte, und der"
            + " Kommentar behauptet keinen einseitigen Geldverlust")
    void warnungOhneDatenbank() {
        Path plugin = Quellen.alleDateien().stream()
                .filter(d -> d.getFileName().toString().equals("FreimarkenPlugin.java"))
                .findFirst().orElseThrow();
        String code = Quellen.text(plugin);
        int anfang = code.indexOf("Keine Datenbank eingetragen");
        int ende = code.indexOf("Zum Festhalten datenbank.url");
        assertTrue(anfang > 0 && ende > anfang, "Warnblock nicht gefunden");
        assertTrue(code.substring(anfang, ende).contains("\"Und die BUNDESPROJEKTE:"),
                "keine Warnzeile fuer die Bundesprojekte im Block ohne Datenbank");
        String mitKommentar = Quellen.mitKommentaren(plugin);
        assertFalse(mitKommentar.contains("die Spenden aber abgebucht"),
                "der Kommentar behauptet noch einen Geldverlust, den es nicht gibt");
    }
}
