dependencies {
    implementation(project(":core"))
    implementation(project(":daten"))

    // compileOnly, NIE implementation: Paper bringt seine API selbst mit. Wer sie in die
    // eigene Jar packt, hat zwei Fassungen derselben Klassen in einer JVM - das endet in
    // LinkageError oder, schlimmer, in stillem Fehlverhalten.
    compileOnly("io.papermc.paper:paper-api:26.3.build.231-stable")

    // Fuer die Proben an Stadtboden. Die Blocktabelle und die Wertung einer Stelle
    // brauchen keinen Server, nur die Material-Aufzaehlung - und genau dort sassen
    // zwei Fehler, die kein Kerntest finden konnte.
    testImplementation("io.papermc.paper:paper-api:26.3.build.231-stable")

    // Fuer den Befehlsfilter am Wurzellogger (Plan 12b.7): Paper liefert log4j-core mit,
    // paper-api nennt nur log4j-api. Aus demselben Grund wie oben compileOnly und NIE
    // implementation. Die Fassung ist GENAU die von log4j-api aus paper-api - gelesen
    // mit ":paper:dependencies --configuration compileClasspath"; wer paper-api hebt,
    // hebt sie mit.
    compileOnly("org.apache.logging.log4j:log4j-core:2.26.0")
    testImplementation("org.apache.logging.log4j:log4j-core:2.26.0")

    // Die Stadtkarte auf BlueMap [Plan 15 Zeile 18a, K7]. compileOnly aus demselben Grund
    // wie paper-api: BlueMap bringt seine API selbst mit, und eine zweite Fassung in
    // unserer Jar endete in LinkageError. Die Fassung passt zu deploy/bluemap/karte.yml
    // (BlueMap 5.29 haengt an bluemap-api 2.8.2) - gehoben wird BEIDES ZUSAMMEN. Die
    // Proben bauen die Marker mit den echten Klassen, darum auch testImplementation.
    compileOnly("de.bluecolored:bluemap-api:2.8.2")
    testImplementation("de.bluecolored:bluemap-api:2.8.2")

    // Der geteilte Vertrag aus dem Kern. Dieselbe Zeile steht in daten/build.gradle.kts,
    // und aus demselben Grund: Eine Ablage, die der Kern beschreibt, soll in JEDER
    // Umsetzung von denselben Proben geprueft werden. Hier ist es Chunkmarken - die eine
    // Ablage dieses Projekts, die nicht in der Datenbank liegt, sondern in der Weltdatei.
    testImplementation(testFixtures(project(":core")))
}

tasks.jar {
    manifest {
        // Der MariaDB-Treiber ist ein Multi-Release-Jar: Unter META-INF/versions/11 liegt
        // eine eigene Fassung seines SocketHelper, und genau dort stehen die
        // Socket-Einstellungen, auf die sich socketTimeout stuetzt. Ohne diesen Eintrag
        // wandert die Datei mit in die Jar, wird aber nie geladen - die JVM sieht das
        // Verzeichnis gar nicht an.
        attributes("Multi-Release" to "true")
    }

    // Kern, Datenschicht und der MariaDB-Treiber gehoeren IN die Jar. Der Treiber bewusst
    // mit: Paper liefert keinen mit, und ihn zur Laufzeit nachladen zu lassen hiesse, dass
    // ein Server ohne Internet beim ersten Start nicht hochkommt.
    //
    // Ohne Umbenennung der Treiberpakete, und das ist Absicht: Paper gibt jedem Plugin
    // seinen eigenen Klassenlader, also stoert ein zweiter MariaDB-Treiber in einem anderen
    // Plugin nicht. Die eine Stelle, an der es doch global zugeht - DriverManager - umgeht
    // Datenbank.java, indem sie den Treiber direkt anspricht.
    from(configurations.runtimeClasspath.map { pfad ->
        pfad.filter { it.name.endsWith(".jar") }.map { zipTree(it) }
    })

    // Signaturen fremder Jars werden ungueltig, sobald deren Inhalt in eine andere Jar
    // wandert - bleiben sie drin, lehnt die JVM die Klassen ab. module-info.class landete
    // durch das Auspacken im Wurzelverzeichnis und gehoert dort nicht hin.
    exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA", "META-INF/*.EC")
    exclude("module-info.class", "META-INF/versions/*/module-info.class")

    // Zwei Module koennen dieselbe Datei beisteuern (etwa META-INF): die erste gewinnt,
    // statt den Build mit einer Dublettenmeldung abzubrechen.
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}

tasks.processResources {
    // Die Version steht im Gradle-Projekt, nicht doppelt in der plugin.yml. Sonst weicht
    // die Versionsangabe in der Jar irgendwann vom Build ab, und der Manager zeigt etwas
    // anderes an, als tatsaechlich laeuft.
    val angaben = mapOf("version" to project.version.toString())
    inputs.properties(angaben)
    filesMatching("plugin.yml") {
        expand(angaben)
    }
}
