package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Bankfachbuch;
import de.freimarken.kern.Bankfachwerte;
import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Parzelle;
import de.freimarken.kern.SpeicherAbholfach;
import de.freimarken.kern.SpeicherBankfaecher;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Steuersperre;
import java.lang.reflect.Proxy;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@code /bankfach mieten ... bestaetigen} [09.12.2026, B5 Block 0]: Das Angebot geht erst
 * NACH den Riegeln weg (Lehre angebot-erst-nach-dem-riegel-verbrauchen).
 */
class BankfachAngebotBahnBTest {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();

    private final SpeicherBankfaecher ablage = new SpeicherBankfaecher();
    private final SpeicherKasse kasse = new SpeicherKasse(0L);
    private Bankfachwerte werte = new Bankfachwerte(true, Map.of(
            "klein", new Bankfachwerte.Groesse(3, 1_500L)), 0, 3, 0);
    private boolean steuerschuld;
    private final Bankfachbuch buch = new Bankfachbuch(ablage, new SpeicherAbholfach(), kasse,
            new Speicherzug(), () -> werte, () -> LocalDate.of(2026, 12, 7).atTime(12, 0)
            .atZone(ZONE).toInstant(), () -> ZONE);
    private final BankfachBefehle befehle = new BankfachBefehle(buch, SPRACHE,
            Logger.getAnonymousLogger());
    private final Player anna = (Player) Proxy.newProxyInstance(
            BankfachAngebotBahnBTest.class.getClassLoader(), new Class<?>[] {Player.class},
            (selbst, m, a) -> switch (m.getName()) {
                case "getUniqueId" -> ANNA;
                case "getName" -> "Anna";
                case "hasPermission", "isOnline" -> true;
                case "equals" -> selbst == a[0];
                case "hashCode" -> System.identityHashCode(selbst);
                default -> m.getReturnType() == boolean.class ? false : null;
            });

    BankfachAngebotBahnBTest() {
        buch.gibSteuersperre(new Steuersperre() {
            @Override
            public boolean gesperrt(UUID spieler) {
                return steuerschuld && ANNA.equals(spieler);
            }

            @Override
            public boolean bundkaufGesperrt(UUID spieler) {
                return gesperrt(spieler);
            }

            @Override
            public boolean stadtGesperrt(Parzelle stadt) {
                return false;
            }
        });
    }

    private void geld(long betrag) {
        kasse.gutschreiben(ANNA, betrag, Buchungsgrund.TAGESBONUS);
    }

    private String bestaetige() {
        return Sprachprobe.bild(befehle.mieten(anna, "klein", true));
    }

    private int faecher() {
        return ablage.vonSpieler(ANNA).size();
    }

    @Test
    @DisplayName("31lr - Bankfach: Fehlversuch (Geld, Steuerschuld) laesst das Angebot stehen; Erfolg verbraucht es; neuer Preis ersetzt es")
    void fehlversuchLaesstAngebotStehen() {
        geld(1_000L);
        befehle.mieten(anna, "klein", false);
        // Zu wenig Geld: nichts gebucht, das Angebot bleibt.
        String zuWenig = bestaetige();
        assertEquals(0, faecher(), zuWenig);
        assertEquals(1_000L, kasse.guthaben(ANNA));
        // Steuerschuld: nichts gebucht, das Angebot bleibt.
        geld(1_000L);
        steuerschuld = true;
        String steuer = bestaetige();
        assertEquals(0, faecher(), steuer);
        assertEquals(2_000L, kasse.guthaben(ANNA));
        // OHNE neue Frage: Das gemerkte Angebot bucht - genau einmal.
        steuerschuld = false;
        String gebucht = bestaetige();
        assertEquals(1, faecher(), "das stehende Angebot bucht: " + gebucht);
        assertEquals(500L, kasse.guthaben(ANNA));
        // Verbraucht: das naechste Bestaetigen fragt nur neu.
        String neu = bestaetige();
        assertEquals(1, faecher(), "verbraucht: " + neu);
        assertEquals(500L, kasse.guthaben(ANNA));
        // Neuer Preis: neues Angebot, nichts gebucht - und es ERSETZT das alte.
        werte = new Bankfachwerte(true, Map.of("klein", new Bankfachwerte.Groesse(3, 2_000L)),
                0, 3, 0);
        geld(5_000L);
        String anders = bestaetige();
        assertEquals(1, faecher(), anders);
        assertEquals(5_500L, kasse.guthaben(ANNA));
        assertTrue(anders.contains("2.000"), anders);
        String ersetzt = bestaetige();
        assertEquals(2, faecher(), "das ersetzte Angebot bucht: " + ersetzt);
        assertEquals(3_500L, kasse.guthaben(ANNA));
    }

    @Test
    @DisplayName("43f-1 - /bankfach: die Wurzel haengt im echten Befehlsbaum, und Wurzel und liste laufen ihre Zweige")
    void wurzelDispatcht() throws Exception {
        Befehlsprobe baum = new Befehlsprobe(java.util.List.of(befehle.bankfach()));
        Spielerprobe wer = new Spielerprobe("Anna", ANNA, BankfachBefehle.RECHT);
        Befehlsdeckung.jederZweig(b -> baum.tippe(b, wer),
                "bankfach", "bankfach", "bankfach liste", "bankfach liste");
    }
}
