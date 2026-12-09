package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Teamwerte;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Quelltext-Tafeln zum Gesamtgutachten Geld/Rechte [08.12.2026]: Stellen, die ohne Server
 * nicht laufen - Ungewiss-Zweige, Reichweite des Kaemmerers, Team-Recht der Werbung.
 */
class GeldwegeTafelTest {

    private static String quelle(String name) {
        for (Path datei : Quellen.alleDateien()) {
            if (datei.getFileName().toString().equals(name)) {
                return Quellen.text(datei);
            }
        }
        throw new AssertionError(name + " nicht gefunden");
    }

    /** Ob {@code erst} in {@code text} ab {@code ab} VOR {@code dann} steht - beide da. */
    private static boolean davor(String text, int ab, String erst, String dann) {
        int a = text.indexOf(erst, ab);
        int b = text.indexOf(dann, ab);
        return ab >= 0 && a > 0 && b > 0 && a < b;
    }

    @Test
    @DisplayName("Reisekosten: Ungewiss beim Bezahlen eigener Satz VOR dem Stoerungszweig, kein Teleport")
    void reiseUngewiss() {
        String reise = quelle("Reise.java");
        int bezahle = reise.indexOf("private boolean bezahle(List<Anteil> anteile, String name)");
        assertTrue(davor(reise, bezahle, "catch (de.freimarken.kern.Zug.Ungewiss ungewiss)",
                "catch (RuntimeException fehler)"));
        int fang = reise.indexOf("catch (de.freimarken.kern.Zug.Ungewiss ungewiss)", bezahle);
        assertTrue(davor(reise, fang, "MarkSatz.UNGEWISS", "return false;"));
        assertTrue(davor(reise, fang, "return false;", "sendeNichtGeklappt"),
                "der Ungewiss-Zweig sendet nie 'nicht geklappt'");
        int erstatte = reise.indexOf("reisekasse.erstatte(posten(anteile));");
        assertTrue(davor(reise, erstatte, "VIELLEICHT erstattet",
                "catch (RuntimeException | LinkageError fehler)"));
    }

    @Test
    @DisplayName("/steuer zahlen: Ungewiss ist mark.ungewiss, nicht Stoerung")
    void steuerUngewiss() {
        String steuer = quelle("SteuerBefehle.java");
        int zahlen = steuer.indexOf("List<Component> zahlen(Entity wer)");
        assertTrue(davor(steuer, zahlen, "catch (de.freimarken.kern.Zug.Ungewiss ungewiss)",
                "catch (RuntimeException fehler)"));
        assertTrue(davor(steuer, zahlen, "MarkSatz.UNGEWISS", "return stoerung(\"Zahlung\""));
    }

    @Test
    @DisplayName("Bankfach-Ware: der Kaemmerer prueft die Reichweite VOR dem Herausgeben")
    void kaemmererReichweite() {
        String menue = quelle("Ortsmenues.java");
        int abholen = menue.indexOf("Figurmenue.KF_ABHOLEN.equals(seite)");
        assertTrue(davor(menue, abholen, "Bankfachfenster.nahGenug(", "bf.holeAb(wer)"));
        String laden = quelle("LadenBefehle.java");
        assertTrue(laden.contains("Ladenware.freiePlaetze(spieler))));"),
                "/laden abholfach nimmt den allgemeinen Bereich (ohne Bereichsangabe)");
        assertTrue(!laden.contains("Abholbuch.BANKFACH"));
    }

    @Test
    @DisplayName("werbung.verwalten tragen Moderator und Verwalter in der Vorgabe")
    void werbungImTeam() {
        for (Teamwerte.Rolle rolle : Teamwerte.VORGABE.rollen()) {
            if (rolle.schluessel().equals("moderator") || rolle.schluessel().equals("verwalter")) {
                assertTrue(rolle.rechte().contains("werbung.verwalten"), rolle.schluessel());
            }
        }
        assertTrue(WerbungBefehle.RECHT_VERWALTEN.equals(Teamwerte.VORSILBE + "werbung.verwalten"));
    }
}
