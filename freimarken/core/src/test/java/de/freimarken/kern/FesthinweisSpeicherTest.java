package de.freimarken.kern;

import org.junit.jupiter.api.DisplayName;

/** Der Besitzerhinweis im Speicher [Abschluss 34]. */
@DisplayName("Stadtfeste im Speicher - Besitzerhinweis (Abschluss 34)")
class FesthinweisSpeicherTest extends FesthinweisVertrag {

    @Override
    protected Festablage ablage() {
        return new SpeicherFeste();
    }
}
