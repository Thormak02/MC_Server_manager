package de.freimarken.kern;

/**
 * Welches Raster eine Markstadt-Welt hat - die eine Stelle, an der das entschieden wird.
 *
 * <p>Das Raster steht in der config.yml (welten.markstadt.raster), aber eine Welt haelt
 * fest, mit welchem Raster sie entstand: den Rasterstempel, eine kleine Textdatei
 * {@link #STEMPEL_DATEI} in ihrem Ordner. Die Datei und nicht der PersistentDataContainer,
 * weil der Generator das Raster kennen muss, BEVOR die Welt geladen ist, und weil der
 * Manager sie bei gestopptem Server lesen kann.
 *
 * <p>Die Regel: Das Raster einer schon erzeugten Welt aendert sich NIE von selbst. Sonst
 * laege ein neues Raster quer ueber verkauften Parzellen - Mauern mitten durch Haeuser,
 * Besitz an der falschen Stelle.
 *
 * <ul>
 *   <li>Keine Welt da: es gilt die Einstellung, und der Stempel wird geschrieben.</li>
 *   <li>Welt da, Stempel da: es gilt der Stempel.</li>
 *   <li>Welt da, KEIN Stempel: es gilt {@link Rasterplan#alt()} - bis zum 12.12.2026 stand
 *       64 x 64 fest im Code, jede aeltere Welt hat dieses Raster. Der Stempel wird
 *       nachgetragen, damit der Manager es lesen kann.</li>
 * </ul>
 *
 * <p>Weicht die Einstellung vom geltenden Raster ab, gibt es eine Klage. Die Welt neu zu
 * erzeugen ist nicht Sache des Plugins: Das macht der Manager vor dem naechsten Start,
 * und nur, wenn dort nichts vergeben ist (live_start_service, wie bei Hafenwerder).
 */
public final class Rasterwahl {

    /** Der Dateiname des Rasterstempels im Weltordner. Gleich im Manager. */
    public static final String STEMPEL_DATEI = "freimarken-raster.txt";

    /**
     * Was gilt.
     *
     * @param plan       das Raster, mit dem die Welt laeuft
     * @param schreiben  ob der Stempel (neu) geschrieben werden muss
     * @param klage      eine severe-Zeile fuers Protokoll, oder {@code null}
     */
    public record Wahl(Rasterplan plan, boolean schreiben, String klage, String sperre) {

        /** Ohne Sperre - der Regelfall. */
        public Wahl(Rasterplan plan, boolean schreiben, String klage) {
            this(plan, schreiben, klage, null);
        }
    }

    /**
     * [43d] Was nach dem Laden der Welt geschieht.
     *
     * @param stempelSchreiben ob die Stempeldatei (neu) geschrieben wird
     * @param weltSchreiben    ob das Raster in die Welt selbst (PersistentDataContainer)
     *                         geschrieben wird - die zweite Quelle, die mit der Welt wandert
     * @param sperre           Grund, den Parzellenbetrieb zu sperren, oder {@code null}
     */
    public record Nachlauf(boolean stempelSchreiben, boolean weltSchreiben, String sperre) {
    }

    /** Der Namensraum der Freimarken-Dimensionen. Gleich im Manager (NAMENSRAUM). */
    public static final String NAMENSRAUM = "freimarken";

    private Rasterwahl() {
    }

    /**
     * [43d] Der Ordner einer Freimarken-Welt - DIE Regel, dieselbe wie im Manager
     * (live_start_service._weltordner): Weltcontainer / level-name / dimensions /
     * freimarken / welt. Fehlt level-name, gilt "world" wie bei Minecraft.
     */
    public static java.nio.file.Path weltordner(java.nio.file.Path container, String levelName,
                                                String welt) {
        String haupt = levelName == null || levelName.isBlank() ? "world" : levelName.strip();
        return container.resolve(haupt).resolve("dimensions").resolve(NAMENSRAUM).resolve(welt);
    }

    /**
     * @param welt           der Weltschluessel, nur fuer die Klage
     * @param ausEinstellung das Raster aus der config.yml
     * @param weltDa         ob der Ordner der Welt schon existiert
     * @param stempel        der gelesene Stempel, oder {@code null} wenn keiner da ist
     */
    public static Wahl waehle(String welt, Rasterplan ausEinstellung, boolean weltDa,
                              Rasterplan stempel) {
        return waehle(welt, ausEinstellung, weltDa, stempel, false);
    }

    /**
     * [43d] Wie oben, mit der Datenbank als Zeugin: Findet sich kein Ordner, fuehrt die
     * Datenbank aber Parzellen in dieser Welt, dann liegt die Welt woanders oder fehlt.
     * Das Raster der Einstellung waere dann geraten - es gilt das alte, nichts wird
     * geschrieben, und der Parzellenbetrieb bleibt gesperrt, bis es geklaert ist.
     *
     * @param parzellenVergeben ob die Datenbank Parzellen in dieser Welt fuehrt
     */
    public static Wahl waehle(String welt, Rasterplan ausEinstellung, boolean weltDa,
                              Rasterplan stempel, boolean parzellenVergeben) {
        if (!weltDa && parzellenVergeben) {
            String grund = "Kein Ordner der Welt " + welt + " gefunden, die Datenbank fuehrt"
                    + " dort aber Parzellen - die Welt liegt woanders oder fehlt. Es gilt das"
                    + " alte Raster " + Rasterplan.alt().alsText() + ", kein Stempel wird"
                    + " geschrieben, der Parzellenbetrieb ist gesperrt. Bitte den Weltordner"
                    + " pruefen (level-name in server.properties).";
            return new Wahl(Rasterplan.alt(), false, grund, grund);
        }
        if (!weltDa) {
            return new Wahl(ausEinstellung, true, null);
        }
        Rasterplan gilt = stempel != null ? stempel : Rasterplan.alt();
        String klage = null;
        if (!gilt.equals(ausEinstellung)) {
            klage = "welten." + welt + ".raster nennt " + ausEinstellung.alsText()
                    + ", die Welt hat aber " + gilt.alsText()
                    + (stempel == null ? " (ohne Rasterstempel: das alte Raster)" : "")
                    + " - es gilt " + gilt.alsText() + ". Das Raster einer erzeugten Welt"
                    + " aendert sich nie unter verkauften Parzellen. Sind dort keine"
                    + " Parzellen vergeben, muss die Welt neu erzeugt werden: Der Manager"
                    + " legt sie vor dem naechsten Start beiseite. Sonst bleibt es bei "
                    + gilt.alsText() + " - dann die Zeile in der config.yml zuruecknehmen.";
        }
        return new Wahl(gilt, stempel == null, klage);
    }

    /**
     * [43d] Nach dem Laden: Stimmen Stempel, Welt und Vorhersage zusammen? Die eine Stelle,
     * die entscheidet, ob geschrieben oder gesperrt wird. Bei jedem Widerspruch wird
     * NICHTS geschrieben - ein Nachtrag machte den Irrtum dauerhaft.
     *
     * @param wahl          die Wahl vor dem Laden
     * @param weltWarDa     ob der Ordner vor dem Laden da war
     * @param ordnerJetzt   ob der Ordner nach dem Laden da ist
     * @param neu           ob Bukkit die Welt als neu erzeugt meldet
     * @param stempelKaputt ob ein Stempel da, aber unlesbar war
     * @param ausWelt       der Rastertext aus der Welt selbst, oder {@code null}
     * @param parzellenVergeben ob die Datenbank Parzellen in der Welt fuehrt
     */
    public static Nachlauf nachDemLaden(Wahl wahl, boolean weltWarDa, boolean ordnerJetzt,
                                        boolean neu, boolean stempelKaputt, String ausWelt,
                                        boolean parzellenVergeben) {
        if (wahl.sperre() != null) {
            return new Nachlauf(false, false, wahl.sperre());
        }
        String geltend = wahl.plan().alsText();
        if (!weltWarDa && !ordnerJetzt && !neu) {
            return new Nachlauf(false, false, "Die Markstadt lag nicht im erwarteten Ordner"
                    + " und ist auch nicht neu - die Pfadannahme stimmt nicht. Raster dieses"
                    + " Laufs: " + geltend + ", kein Stempel, der Parzellenbetrieb ist gesperrt.");
        }
        if (!weltWarDa && neu && parzellenVergeben) {
            return new Nachlauf(false, false, "Die Markstadt wurde neu erzeugt, die Datenbank"
                    + " fuehrt dort aber Parzellen - die alte Welt fehlt. Kein Stempel, der"
                    + " Parzellenbetrieb ist gesperrt. Bitte die Welt zurueckholen.");
        }
        Rasterplan inWelt = null;
        if (ausWelt != null) {
            try {
                inWelt = Rasterplan.ausText(ausWelt);
            } catch (IllegalArgumentException e) {
                return new Nachlauf(false, false, "Das Raster in der Welt selbst ist unlesbar ("
                        + ausWelt + ") - nichts wird geschrieben, der Parzellenbetrieb ist"
                        + " gesperrt.");
            }
        }
        if (inWelt != null && !inWelt.equals(wahl.plan())) {
            return new Nachlauf(false, false, "Die Welt haelt das Raster " + inWelt.alsText()
                    + " fest, es gilt aber " + geltend + (wahl.schreiben()
                    ? " (Stempeldatei " + STEMPEL_DATEI + " fehlt)" : " (aus dem Stempel)")
                    + ". Nichts wird geschrieben, der Parzellenbetrieb ist gesperrt. Bitte die"
                    + " Datei " + STEMPEL_DATEI + " im Weltordner mit " + inWelt.alsText()
                    + " anlegen bzw. richtigstellen und neu starten.");
        }
        if (stempelKaputt) {
            return new Nachlauf(false, false, null);
        }
        boolean stempel = !weltWarDa || wahl.schreiben();
        return new Nachlauf(stempel, inWelt == null, null);
    }
}
