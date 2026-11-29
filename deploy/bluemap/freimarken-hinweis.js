// Feste Leiste fuer die Karte (BlueMap unter /karte/): Impressum, Datenschutz und der
// Hinweis, dass der Server nicht von Mojang oder Microsoft betrieben wird.
//
// Warum eine eigene Datei: Caddy reicht /karte/ direkt an BlueMap weiter, die Fusszeile der
// Spielerseite (base.html) erreicht die Karte darum nicht. BlueMap laedt diese Datei aus
// seinem webroot, eingetragen in webapp.conf unter scripts (docs/reverse_proxy_setup.md,
// Abschnitt "6. Karte").
//
// Bewusst schlicht: Sie legt nur Elemente an und setzt deren Text als reinen Text. Sie laedt
// nichts nach und legt im Browser nichts ab.
(function () {
    "use strict";

    var KENNUNG = "freimarken-hinweis";
    var VERWEISE = [
        { text: "Impressum", ziel: "https://friedrich-dietrich.de/impressum.html" },
        { text: "Datenschutz", ziel: "/datenschutz" }
    ];
    var SATZ = "Nicht von Mojang oder Microsoft betrieben.";

    function baue() {
        if (document.getElementById(KENNUNG)) {
            return;
        }
        var leiste = document.createElement("div");
        leiste.id = KENNUNG;
        var stil = leiste.style;
        stil.position = "fixed";
        stil.left = "0";
        stil.bottom = "0";
        // Unter der Oberflaeche der Karte (deren #app liegt auf 10000), ueber den Markern.
        stil.zIndex = "9999";
        stil.padding = "2px 8px";
        stil.font = "12px/1.5 sans-serif";
        stil.color = "#f2f2f2";
        stil.background = "rgba(0, 0, 0, 0.6)";
        stil.borderTopRightRadius = "4px";

        for (var i = 0; i < VERWEISE.length; i++) {
            var verweis = document.createElement("a");
            verweis.href = VERWEISE[i].ziel;
            verweis.textContent = VERWEISE[i].text;
            verweis.style.color = "inherit";
            verweis.style.marginRight = "10px";
            leiste.appendChild(verweis);
        }
        var satz = document.createElement("span");
        satz.textContent = SATZ;
        leiste.appendChild(satz);

        document.body.appendChild(leiste);
    }

    if (document.body) {
        baue();
    } else {
        document.addEventListener("DOMContentLoaded", baue);
    }
})();
