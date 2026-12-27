/* Die Zeit bis zum Abmelden.
 *
 * Der Server meldet ab, wenn lange niemand etwas bedient hat (anmeldung_service.py). Als
 * Bedienung zaehlt dort jede geoeffnete Seite und jedes Formular - nicht aber die Abfragen,
 * mit denen eine offene Seite sich auffrischt. Wer lange auf EINER Seite schreibt, waere darum
 * nach Stunden abgemeldet: Diese Datei schickt beim Tippen und Klicken hoechstens alle zwei
 * Minuten ein Zeichen. Fuenf Minuten vor dem Ende fragt sie nach.
 */
(function () {
    var hinweis = document.getElementById("sitzung-hinweis");
    if (!hinweis || !window.fetch) return;
    var text = document.getElementById("sitzung-text");
    var titel = document.getElementById("sitzung-titel");
    var bleiben = document.getElementById("sitzung-bleiben");
    var anmelden = document.getElementById("sitzung-anmelden");

    var VORHER = 300;             // Sekunden
    var ZEICHEN_ALLE = 120000;    // Millisekunden
    var ende = null;              // Zeitpunkt des Abmeldens nach der Uhr dieses Rechners
    var letztesZeichen = Date.now();
    var getippt = [];             // Felder, in die hier jemand etwas eingegeben hat
    var vorbei = false;

    /* Die zuletzt benutzte Seite dieses Browsers. Wer nach dem Abmelden den Manager frisch
     * oeffnet, kommt nach der Anmeldung dorthin (static/js/login.js) statt aufs Dashboard. */
    var MERKER = "mcsm_letzte_seite";
    function hier() { return location.pathname + location.search + location.hash; }
    function merkeSeite() {
        if (vorbei || document.querySelector(".fehlerseite")) return;
        try {
            localStorage.setItem(MERKER, JSON.stringify({ wer: hinweis.dataset.wer, seite: hier() }));
        } catch (e) { /* gesperrter Speicher: dann eben das Dashboard */ }
    }

    function schliesse() {
        if (hinweis.open) hinweis.close();
    }

    /* Steht noch etwas da, das beim Weiterleiten verloren ginge? Gefragt wird erst am Ende
     * und nach dem Inhalt: Ein abgesendetes Formular sagt nichts ueber die anderen Felder. */
    function ungespeichert() {
        return getippt.some(function (feld) {
            if (!feld.isConnected) return false;
            if (feld.tagName === "SELECT") {
                // Ohne "selected" im HTML zeigt der Browser den ersten Eintrag.
                var ab = Array.prototype.slice.call(feld.options);
                var werk = ab.filter(function (o) { return o.defaultSelected; });
                if (!werk.length && !feld.multiple) werk = ab.slice(0, 1);
                return ab.some(function (o) { return o.selected !== (werk.indexOf(o) >= 0); });
            }
            if (feld.isContentEditable) return feld.textContent.trim() !== "";
            if (feld.type === "checkbox" || feld.type === "radio") return feld.checked !== feld.defaultChecked;
            return feld.value !== feld.defaultValue && feld.value !== "";
        });
    }

    function abgemeldet() {
        if (vorbei) return;
        vorbei = true;
        var ziel = "/login?weiter=" + encodeURIComponent(hier());
        if (!ungespeichert()) {
            location.assign(ziel);
            return;
        }
        // Hier steht noch etwas Getipptes: nicht wegwerfen, sondern anmelden lassen.
        titel.textContent = "Du bist abgemeldet";
        text.textContent = "Deine Eingaben auf dieser Seite sind noch da. Melde dich in einem "
            + "neuen Tab an, komm hierher zurück und speichere dann.";
        anmelden.href = ziel;
        anmelden.hidden = false;
        bleiben.textContent = "Schließen";
        if (!hinweis.open) hinweis.showModal();
    }

    function frage(methode) {
        return fetch("/api/sitzung", { method: methode, credentials: "same-origin", cache: "no-store" })
            .then(function (antwort) {
                if (antwort.status === 401) { abgemeldet(); return null; }
                if (!antwort.ok) return null;
                return antwort.json().then(function (daten) {
                    ende = Date.now() + daten.rest * 1000;
                    if (vorbei) {
                        // In einem anderen Tab wieder angemeldet: Es geht hier einfach weiter.
                        vorbei = false;
                        anmelden.hidden = true;
                        titel.textContent = "Noch da?";
                        bleiben.textContent = "Angemeldet bleiben";
                        schliesse();
                    }
                    return daten.rest;
                });
            })
            .catch(function () { return null; });   // Manager gerade nicht erreichbar
    }

    function bedient() {
        merkeSeite();
        if (vorbei || Date.now() - letztesZeichen < ZEICHEN_ALLE) return;
        letztesZeichen = Date.now();
        frage("POST").then(function (rest) { if (rest !== null && rest > VORHER) schliesse(); });
    }

    function zeige(rest) {
        var minuten = Math.max(1, Math.ceil(rest / 60));
        text.textContent = "Hier wurde lange nichts bedient. In "
            + (minuten === 1 ? "einer Minute" : minuten + " Minuten") + " wirst du abgemeldet.";
        if (!hinweis.open) hinweis.showModal();
    }

    function schaue() {
        if (vorbei || ende === null) return;
        var rest = (ende - Date.now()) / 1000;
        if (rest > VORHER) return;
        // Vielleicht wird gerade in einem anderen Tab gearbeitet - der Server weiss es.
        frage("GET").then(function (echt) {
            if (echt === null) return;
            if (echt > VORHER) { schliesse(); return; }
            zeige(echt);
        });
    }

    bleiben.addEventListener("click", function () {
        if (vorbei) { schliesse(); return; }
        letztesZeichen = Date.now();
        frage("POST").then(function (rest) { if (rest !== null) schliesse(); });
    });
    // Escape schliesst nur das Fenster; wer es drueckt, ist aber da.
    hinweis.addEventListener("cancel", function () {
        if (!vorbei) { letztesZeichen = Date.now(); frage("POST"); }
    });
    ["pointerdown", "keydown"].forEach(function (art) {
        document.addEventListener(art, bedient, { passive: true, capture: true });
    });
    document.addEventListener("input", function (ereignis) {
        var feld = ereignis.target;
        // Ein Suchfeld oder Filter ist keine Eingabe, die jemand vermisst.
        var auswahl = feld && (feld.tagName === "SELECT" || feld.type === "checkbox" || feld.type === "radio");
        var filter = feld && (feld.type === "search" || (feld.form && feld.form.method === "get"
            && feld.tagName !== "TEXTAREA") || (auswahl && !feld.form));
        if (feld && !filter && getippt.indexOf(feld) < 0) getippt.push(feld);
    });
    document.addEventListener("submit", function (ereignis) {
        // Wer sich selbst abmeldet, faengt beim naechsten Mal vorn an.
        if (ereignis.target.getAttribute("action") !== "/logout") return;
        try { localStorage.removeItem(MERKER); } catch (e) { /* siehe oben */ }
    });
    window.addEventListener("hashchange", merkeSeite);
    document.addEventListener("visibilitychange", function () {
        // Auch nach dem Aufwachen des Rechners: Die Zeit lief weiter, die Uhr hier nicht.
        if (!document.hidden) frage("GET").then(function (rest) {
            if (rest !== null && rest <= VORHER) zeige(rest);
        });
    });
    merkeSeite();
    frage("GET");
    window.setInterval(schaue, 15000);
})();
