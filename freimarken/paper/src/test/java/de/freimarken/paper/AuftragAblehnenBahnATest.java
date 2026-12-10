package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Auftrag;
import de.freimarken.kern.Auftragsbuch;
import de.freimarken.kern.Auftragswerte;
import de.freimarken.kern.SpeicherAbholfach;
import de.freimarken.kern.SpeicherAuftraege;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Treuhand;
import de.freimarken.kern.Zug;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Ablehnen am Kontorschreiber (Grund Pflicht, Streit ans Team) und der Team-Satz bei
 * ungewissem Entscheid [10.12.2026, A25].
 */
@DisplayName("Auftragsbrett - Ablehnen im Menue, Entscheid ungewiss (Bahn A, A25)")
class AuftragAblehnenBahnATest {

    private static final UUID GEBER = new UUID(0L, 0xA1L);
    private static final UUID BERT = new UUID(0L, 0xB1L);
    private static final UUID TEAM = new UUID(0L, 0xE1L);

    private final SpeicherAuftraege ablage = new SpeicherAuftraege();
    private final SpeicherKasse kasse = new SpeicherKasse(10_000L);
    private final Treuhand treuhand = new Treuhand(new SpeicherKasse(0L));
    private final Instant jetzt = Instant.parse("2026-12-10T10:00:00Z");
    /** true: der Zug schreibt fest und meldet dann ungewiss. */
    private final AtomicBoolean ungewiss = new AtomicBoolean();
    private final Speicherzug speicherzug = new Speicherzug();
    private final Auftragsbuch buch = new Auftragsbuch(ablage, kasse, treuhand, new Zug() {
        @Override
        public <T> T fuehreAus(Supplier<T> tat) {
            T t = speicherzug.fuehreAus(tat);
            if (ungewiss.get()) {
                throw new Zug.Ungewiss(new IllegalStateException("Absturz"));
            }
            return t;
        }
    }, () -> Auftragswerte.VORGABE, () -> 0, () -> jetzt);
    private final List<String> gesagt = new ArrayList<>();
    private final List<String> boten = new ArrayList<>();
    private final List<String> gemeldet = new ArrayList<>();
    private final Auftragmenue menue = new Auftragmenue(buch, new SpeicherAbholfach(),
            () -> jetzt, b -> b + " M", muster -> new Auftragmenue.Bild("Weizen", "wheat"),
            (wer, satz, e) -> boten.add(wer + ":" + satz), gesagt::add);

    private Auftragmenue.Sager sag() {
        return (satz, werte) -> gesagt.add(satz.toString());
    }

    /** Ein fertig gemeldeter Dienst: Geber GEBER, Nehmer BERT, Belohnung 1.000. */
    private Auftrag fertig() {
        long nr = buch.einstellenDienst(GEBER, 1_000L, "Zaun streichen").auftrag().id();
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.annehmen(BERT, nr).bescheid());
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.fertigMelden(BERT, nr).bescheid());
        boten.clear();
        return ablage.hole(nr).orElseThrow();
    }

    @Test
    @DisplayName("31kc-86 - der Geber eines fertigen Dienstes hat [Ablehnen] (ax:nr); ohne"
            + " brauchbaren Grund kommt das Fenster wieder, mit Grund steht der Streit beim Team"
            + " (Satz, Meldung, Vermerk, eine Zeile an den Nehmer), die Belohnung bleibt")
    void ablehnen() {
        buch.gibStreitmelder((melder, betroffener, grund) -> gemeldet.add(grund),
                gesagt::add);
        Auftrag a = fertig();
        Menuetafel detail = menue.seite(GEBER, "K", "ar:" + a.id(), () -> true, null, sag());
        assertEquals(AuftragSatz.ABLEHNEN_NAME, detail.imFach(13).orElseThrow().name());
        Menuetafel.Ziel z = detail.imFach(13).orElseThrow().ziel();
        assertEquals("ax:" + a.id(), ((Menuetafel.Ziel.Seite) z).name());
        assertTrue(menue.seite(BERT, "K", "ar:" + a.id(), () -> true, null, sag()).imFach(13)
                .isEmpty(), "der Nehmer lehnt nie ab");

        assertTrue(menue.ablehnen(GEBER, a.id(), "   ", sag()), "leer: wieder das Fenster");
        assertTrue(menue.ablehnen(GEBER, a.id(), "ab", sag()), "zu kurz: wieder das Fenster");
        assertEquals(List.of("OHNE_GRUND", "OHNE_GRUND"), gesagt);
        assertEquals(Auftrag.Zustand.FERTIG, ablage.hole(a.id()).orElseThrow().zustand());

        gesagt.clear();
        assertFalse(menue.ablehnen(BERT, a.id(), "Zaun ist schief", sag()));
        assertEquals(List.of("NICHT_DEINER"), gesagt, "der Nehmer lehnt nie ab");

        gesagt.clear();
        assertFalse(menue.ablehnen(GEBER, a.id(), "Zaun ist schief", sag()));
        assertEquals(List.of("ABGELEHNT"), gesagt);
        assertEquals(List.of(a.id()), buch.streitfaelle().stream().map(Auftrag::id).toList());
        assertEquals(Auftrag.Zustand.STREIT, ablage.hole(a.id()).orElseThrow().zustand());
        assertEquals("Zaun ist schief", buch.vermerk(a.id()));
        assertEquals(List.of("auftrag:" + a.id() + " Zaun ist schief"), gemeldet);
        assertEquals(List.of(BERT + ":NEHMER_STREIT"), boten);
        assertEquals(List.of(), buch.ungeleseneFuerNehmer(BERT), "live gesagt = gelesen");
        assertEquals(1_000L, treuhand.stand());
    }

    @Test
    @DisplayName("31kc-87 - /auftrag entscheiden, der Zug meldet ungewiss: der Team-Satz"
            + " woertlich, nicht der Spielersatz auftrag.ungewiss")
    void entscheidenUngewiss() {
        Auftrag a = fertig();
        assertEquals(Auftragsbuch.Bescheid.GUT,
                buch.ablehnen(GEBER, a.id(), "Zaun ist schief").bescheid());
        AuftragBefehle befehle = new AuftragBefehle(() -> buch, wer -> "Gerd",
                Sprachprobe.spracheAusDemJar(), Logger.getLogger("A25"), (w, s, e) -> false);
        ungewiss.set(true);
        assertEquals("Ob Auftrag " + a.id() + " entschieden ist, liess sich nicht feststellen -"
                + " vielleicht gebucht. Sieh in /auftrag streitfaelle und im Protokoll nach;"
                + " doppelt bucht ein zweiter Versuch nicht.",
                text(befehle.entscheide(TEAM, a.id(), 50, "halb und halb")));
    }

    private static String text(List<Component> zeilen) {
        StringBuilder s = new StringBuilder();
        zeilen.forEach(z -> s.append(PlainTextComponentSerializer.plainText().serialize(z)));
        return s.toString();
    }
}
