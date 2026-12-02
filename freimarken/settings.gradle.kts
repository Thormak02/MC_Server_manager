rootProject.name = "freimarken"

dependencyResolutionManagement {
    // Projekte duerfen keine eigenen Quellen anmelden: sonst haengt irgendwann ein Modul
    // an einem Spiegel, den niemand mehr kennt.
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        mavenCentral()
        maven("https://repo.papermc.io/repository/maven-public/")
        // Die BlueMap-API fuer die Stadtkarte [Plan 15 Zeile 18a, K7] - nur von dort,
        // Maven Central fuehrt sie nicht.
        maven("https://repo.bluecolored.de/releases")
    }
}

include("core", "daten", "paper")
