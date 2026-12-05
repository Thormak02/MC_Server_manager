/* Altfurt-Karte (vorlagen/altfurt.html): Ein Klick auf eine Marke fuellt das Infofeld,
 * die Legende blendet Arten aus und ein.
 *
 * Alles, was hier erscheint, steht schon in der Seite: Die Marken tragen Name, Text, Art,
 * Ziel und Lage als data-Attribute, vom Server aus karte.json gelesen und maskiert. Das
 * Skript setzt diese Werte nur als textContent ein - nie als HTML. Es laedt nichts nach und
 * merkt sich nichts im Browser.
 *
 * Ohne Skript springt ein Klick auf eine Marke zu ihrem Eintrag in der Liste unter der Karte.
 */
(function () {
  "use strict";

  var wurzel = document.querySelector(".altfurt");
  var karte = wurzel && wurzel.querySelector(".karte-ebene");
  var info = wurzel && wurzel.querySelector(".karte-info");
  if (!karte || !info) {
    return;
  }
  wurzel.classList.add("karte-mit-skript");

  function feld(name) {
    return info.querySelector("[data-feld='" + name + "']");
  }

  function setze(name, wert) {
    var ziel = feld(name);
    if (ziel) {
      ziel.textContent = wert;
    }
  }

  var marken = Array.prototype.slice.call(karte.querySelectorAll("a[data-name]"));
  var gewaehlt = null;

  function waehle(marke, verschieben) {
    if (gewaehlt) {
      gewaehlt.classList.remove("karte-gewaehlt");
    }
    gewaehlt = marke;
    marke.classList.add("karte-gewaehlt");
    setze("art", marke.getAttribute("data-artname") || "");
    setze("name", marke.getAttribute("data-name") || "");
    setze("text", marke.getAttribute("data-text") || "");
    setze("lage", marke.getAttribute("data-lage") || "");
    var ziel = marke.getAttribute("data-ziel") || "";
    setze("ziel-wert", ziel);
    var zielzeile = feld("ziel");
    if (zielzeile) {
      zielzeile.hidden = !ziel;
    }
    if (verschieben && info.scrollIntoView) {
      info.scrollIntoView({ block: "nearest" });
    }
  }

  karte.addEventListener("click", function (ereignis) {
    var ziel = ereignis.target;
    var marke = ziel && ziel.closest ? ziel.closest("a[data-name]") : null;
    if (!marke || !karte.contains(marke)) {
      return;
    }
    ereignis.preventDefault();
    waehle(marke, true);
    if (window.history && window.history.replaceState) {
      window.history.replaceState(null, "", marke.getAttribute("href"));
    }
  });

  // Mit einer Sprungmarke in der Adresse (geteilter Verweis): diesen Ort gleich zeigen.
  if (window.location.hash) {
    marken.forEach(function (marke) {
      if (marke.getAttribute("href") === window.location.hash) {
        waehle(marke, false);
      }
    });
  }

  var schalter = wurzel.querySelectorAll(".karte-schalter[data-art]");
  Array.prototype.forEach.call(schalter, function (knopf) {
    knopf.disabled = false;
    knopf.addEventListener("click", function () {
      var an = knopf.getAttribute("aria-pressed") !== "true";
      var art = knopf.getAttribute("data-art");
      knopf.setAttribute("aria-pressed", an ? "true" : "false");
      Array.prototype.forEach.call(karte.querySelectorAll("g[data-art]"), function (schicht) {
        if (schicht.getAttribute("data-art") === art) {
          schicht.classList.toggle("karte-aus", !an);
        }
      });
    });
  });
})();
