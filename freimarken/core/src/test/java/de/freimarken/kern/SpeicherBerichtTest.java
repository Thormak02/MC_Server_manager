package de.freimarken.kern;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

class SpeicherBerichtTest extends BerichtVertrag {

    private final SpeicherBericht bericht = new SpeicherBericht();

    @Override
    protected Berichtsablage ablage() {
        return bericht;
    }

    @Override
    protected long buche(UUID konto, Instant zeitpunkt, String grund, long betrag) {
        return bericht.buche(konto, zeitpunkt, grund, betrag);
    }

    @Override
    protected void aendereOhneBuchung(UUID konto, long betrag) {
        bericht.aendereOhneBuchung(konto, betrag);
    }

    @Override
    protected void gruendeStadt(UUID kasse) {
        bericht.gruendeStadt(kasse);
    }

    @Override
    protected void loeseStadtAuf(UUID kasse) {
        bericht.loeseStadtAuf(kasse);
    }

    @Override
    protected void gruendeBuendnis(UUID buendnis, UUID stadtkasse) {
        bericht.gruendeBuendnis(buendnis);
    }

    @Override
    protected void spielt(UUID spieler, LocalDate tag, boolean taetig) {
        if (taetig) {
            bericht.warTaetig(spieler, tag);
        }
    }

    @Override
    protected Map<String, Long> gruppen(LocalDate bis) {
        return bericht.gruppen(bis).entrySet().stream().collect(
                Collectors.toMap(zeile -> zeile.getKey().schluessel(), Map.Entry::getValue));
    }

    @Override
    protected Set<Warenpreis> preise(LocalDate tag) {
        return Set.copyOf(bericht.preise(tag).values());
    }
}
