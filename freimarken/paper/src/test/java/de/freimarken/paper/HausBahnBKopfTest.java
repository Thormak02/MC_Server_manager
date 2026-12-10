package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Kopf-Profil im Rueckbau [09.12.2026, B16 Block 2]: das Profil kommt ueber die Komponente
 * PROFILE (ResolvableProfile) statt ueber die veraltete PlayerProfile-Methode. Ohne Server
 * pruefbar ist nur die Quelle - ob der Kopf sein Profil wirklich behaelt, ist ein Punkt fuer
 * den Probeserver.
 */
class HausBahnBKopfTest {

    @Test
    @DisplayName("31sa - Tafel Kopf-Profil: Rueckbau liest Skull.getProfile und setzt PROFILE"
            + " genau einmal NACH setItemMeta; die veralteten PlayerProfile-Methoden fehlen")
    void kopfProfilNachDerMeta() {
        String quelle = quelle("Rueckbau.java");
        int anfang = quelle.indexOf("private static void uebernimmTeile(BlockState zustand,");
        assertTrue(anfang > 0, "uebernimmTeile gefunden");
        int ende = quelle.indexOf("\n        }\n", anfang);
        String teile = quelle.substring(anfang, ende);
        assertEquals(1, zaehle(teile, "profil = kopf.getProfile();"));
        assertEquals(1, zaehle(quelle, "stapel.setData(DataComponentTypes.PROFILE, profil);"));
        assertEquals(1, zaehle(teile, "stapel.setItemMeta(meta);"));
        int meta = teile.indexOf("stapel.setItemMeta(meta);");
        int profil = teile.indexOf("stapel.setData(DataComponentTypes.PROFILE, profil);");
        assertTrue(meta > 0 && profil > meta, "PROFILE nach setItemMeta, sonst ueberschrieben");
        assertEquals(1, zaehle(teile, "if (profil != null) {"), "ohne Profil kein PROFILE");
        assertEquals(0, zaehle(quelle, "PlayerProfile("), "keine veraltete Profil-Methode");
    }

    private static String quelle(String name) {
        for (Path datei : Quellen.alleDateien()) {
            if (datei.getFileName().toString().equals(name)) {
                return Quellen.text(datei);
            }
        }
        throw new AssertionError(name + " nicht gefunden");
    }

    private static int zaehle(String text, String stueck) {
        int n = 0;
        for (int i = text.indexOf(stueck); i >= 0; i = text.indexOf(stueck, i + 1)) {
            n++;
        }
        return n;
    }
}
