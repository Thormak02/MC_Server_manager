/* Ein Doppelklick auf "Anmelden" schickte den Code zweimal: Der erste meldet an, der zweite
 * findet ihn verbraucht vor und meldet gleich wieder ab. */
(function () {
    var formulare = document.querySelectorAll(".anmeldung form");
    formulare.forEach(function (formular) {
        formular.addEventListener("submit", function (ereignis) {
            if (formular.dataset.unterwegs) { ereignis.preventDefault(); return; }
            formular.dataset.unterwegs = "1";
        });
    });
    // Mit "Zurueck" kommt die Seite aus dem Speicher des Browsers, samt Vermerk.
    window.addEventListener("pageshow", function () {
        formulare.forEach(function (formular) { delete formular.dataset.unterwegs; });
    });
})();
