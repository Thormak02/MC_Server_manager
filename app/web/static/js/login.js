/* Nach der Anmeldung zurueck auf die vorige Seite.
 *
 * Meist steht das Ziel schon im Feld "weiter". Hier kommt dazu, was der Server nicht weiss:
 * der Teil der Adresse hinter dem #, die zuletzt benutzte Seite dieses Browsers (sitzung.js)
 * und dass in einem anderen Tab schon jemand angemeldet ist.
 */
(function () {
    var form = document.getElementById("anmeldung");
    if (!form) return;
    var weiter = form.elements.weiter;

    // Bei einer Umleitung behaelt der Browser das #, der Server sieht es nie.
    if (weiter.value && weiter.value.indexOf("#") < 0) weiter.value += location.hash;

    form.addEventListener("submit", function () {
        if (weiter.value) return;
        try {
            var letzte = JSON.parse(localStorage.getItem("mcsm_letzte_seite") || "null");
            // Nur fuer denselben Benutzer: Ein anderer darf die Seite vielleicht nicht sehen.
            if (letzte && String(letzte.wer).toLowerCase() === form.elements.username.value.trim().toLowerCase()) {
                weiter.value = letzte.seite;
            }
        } catch (e) { /* dann das Dashboard */ }
    });

    document.addEventListener("visibilitychange", function () {
        if (document.hidden || form.elements.password.value) return;
        fetch("/api/sitzung", { credentials: "same-origin", cache: "no-store" }).then(function (antwort) {
            // Der Server prueft das Ziel und schickt Angemeldete gleich weiter.
            if (antwort.ok) location.replace("/login?weiter=" + encodeURIComponent(weiter.value));
        }).catch(function () { /* Manager gerade nicht erreichbar */ });
    });
})();
