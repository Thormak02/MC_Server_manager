/* Kopfmenue und "Adresse kopieren" (vorlagen/base.html, vorlagen/start.html).
 *
 * Die Gruppen sind <details>: Sie gehen auch ohne dieses Skript auf und zu, mit Maus wie
 * Tastatur. Das Skript schliesst sie beim Klick daneben und mit Escape, haelt am grossen
 * Bildschirm nur eine offen und bringt am Handy den Menue-Knopf. Ohne Skript steht das
 * Menue am Handy offen unter dem Kopf. Es laedt nichts nach und merkt sich nichts.
 */
(function () {
  "use strict";

  var wurzel = document.documentElement;
  var knopf = document.querySelector(".menue-knopf");
  var menue = document.getElementById("menue");
  var gruppen = menue ? Array.prototype.slice.call(menue.querySelectorAll("details")) : [];
  // Dieselbe Grenze wie in seite.css.
  var schmal = window.matchMedia("(max-width: 56rem)");

  function schliesse(ausser) {
    gruppen.forEach(function (g) {
      if (g !== ausser) {
        g.open = false;
      }
    });
  }

  function stelle(offen) {
    wurzel.classList.toggle("menue-offen", offen);
    knopf.setAttribute("aria-expanded", offen ? "true" : "false");
    // Am Handy sind alle Gruppen aufgeklappt - ein Tipp weniger bis zum Ziel.
    gruppen.forEach(function (g) {
      g.open = offen;
    });
  }

  if (menue && knopf) {
    wurzel.classList.add("mit-menue-knopf");
    knopf.hidden = false;
    knopf.addEventListener("click", function () {
      stelle(knopf.getAttribute("aria-expanded") !== "true");
    });
    gruppen.forEach(function (g) {
      g.addEventListener("toggle", function () {
        if (g.open && !schmal.matches) {
          schliesse(g);
        }
      });
    });
    document.addEventListener("click", function (e) {
      if (!schmal.matches && !menue.contains(e.target)) {
        schliesse(null);
      }
    });
    document.addEventListener("keydown", function (e) {
      if (e.key !== "Escape") {
        return;
      }
      if (schmal.matches) {
        if (knopf.getAttribute("aria-expanded") === "true") {
          stelle(false);
          knopf.focus();
        }
        return;
      }
      var offen = gruppen.filter(function (g) { return g.open; })[0];
      if (offen) {
        offen.open = false;
        offen.querySelector("summary").focus();
      }
    });
    schmal.addEventListener("change", function () {
      stelle(false);
    });
  }

  // "Kopieren": data-kopiere nennt die id des Textes, data-meldung die der Rueckmeldung.
  Array.prototype.forEach.call(document.querySelectorAll("[data-kopiere]"), function (k) {
    var quelle = document.getElementById(k.getAttribute("data-kopiere"));
    var meldung = document.getElementById(k.getAttribute("data-meldung"));
    if (!quelle || !meldung || !navigator.clipboard) {
      return;
    }
    k.hidden = false;
    k.addEventListener("click", function () {
      navigator.clipboard.writeText(quelle.textContent.trim()).then(function () {
        meldung.textContent = "Kopiert. In Minecraft unter Mehrspieler, Server hinzufügen einsetzen.";
      }, function () {
        meldung.textContent = "Kopieren ging nicht. Markiere die Adresse und kopiere sie von Hand.";
      });
    });
  });
}());
