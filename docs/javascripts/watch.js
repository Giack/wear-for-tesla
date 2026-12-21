/* Homepage watch demo. Car images are the project's own renders (ADR-0002).
   Icons are drawn here. Nothing is sent off the page. */
(function () {
  "use strict";

  var root = document.getElementById("watch-root");
  if (!root) return;

  var HOLD_MS = 680;
  var IN_RANGE = 78;
  var SCREENS = ["home", "climate", "nearby"];
  var COACH = {
    home: "Drag the car sideways to switch. Hold a command until the ring fills.",
    climate: "Set a target, then hold the fan to turn climate on or off.",
    nearby: "Hold a command to arm it, then move the watch into range. Unlock is offered only while the car is locked."
  };

  var cars = [
    {
      id: "y",
      name: "Red",
      model: "Model Y",
      image: root.getAttribute("data-car-y"),
      glow: "#9a2433",
      battery: 78,
      rangeKm: 401,
      limit: 80,
      locked: true,
      frunkOpen: false,
      trunkOpen: false,
      portOpen: false,
      climateOn: false,
      insideC: 19.5,
      setC: 21
    },
    {
      id: "3",
      name: "Blue",
      model: "Model 3",
      image: root.getAttribute("data-car-3"),
      glow: "#1e4f93",
      battery: 54,
      rangeKm: 268,
      limit: 80,
      locked: false,
      frunkOpen: false,
      trunkOpen: true,
      portOpen: false,
      climateOn: true,
      insideC: 22,
      setC: 20.5
    }
  ];

  var ui = { car: 0, screen: "home", armed: null, distance: 12 };
  var hold = null;
  var flashTimer = 0;
  var sentNote = "";

  root.innerHTML =
    '<div class="stage">' +
      '<div class="tabs" role="tablist" aria-label="Watch screens">' +
        '<button type="button" role="tab" data-screen="home" aria-selected="true">Home</button>' +
        '<button type="button" role="tab" data-screen="climate" aria-selected="false">Climate</button>' +
        '<button type="button" role="tab" data-screen="nearby" aria-selected="false">Nearby</button>' +
      "</div>" +
      '<div class="bezel-wrap">' +
        '<div class="bezel"><div class="screen">' +
          '<div class="watch-time" aria-hidden="true"></div>' +
          '<div class="face"></div>' +
        "</div></div>" +
      "</div>" +
      '<p class="coach"></p>' +
      '<div class="prox" hidden>' +
        '<div class="prox-head"><span>Watch distance</span><strong id="prox-read">Out of range</strong></div>' +
        '<input id="watch-distance" type="range" min="0" max="100" value="12" aria-label="Distance to the car">' +
        '<div class="prox-scale"><span>Far</span><span>In range</span></div>' +
      "</div>" +
      '<p class="note">Project-owned car renders. Simulated commands stay in the browser.</p>' +
      '<p class="sr-only" id="watch-live" aria-live="polite"></p>' +
    "</div>";

  var face = root.querySelector(".face");
  var screenEl = root.querySelector(".screen");
  var coach = root.querySelector(".coach");
  var prox = root.querySelector(".prox");
  var proxRead = document.getElementById("prox-read");
  var distanceInput = document.getElementById("watch-distance");
  var live = document.getElementById("watch-live");
  var stage = root.closest(".hero-stage");

  function car() { return cars[ui.car]; }

  function esc(value) {
    return String(value).replace(/[&<>"']/g, function (ch) {
      return { "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[ch];
    });
  }

  function tempText(n) { return n.toFixed(1) + "°"; }

  function pad(n) { return (n < 10 ? "0" : "") + n; }

  function tickClock() {
    var now = new Date();
    var node = root.querySelector(".watch-time");
    if (node) node.textContent = pad(now.getHours()) + ":" + pad(now.getMinutes());
  }

  function icon(name) {
    var paths = {
      lock: '<rect x="6" y="11" width="12" height="9" rx="1.6"/><path d="M8.5 11V8.2a3.5 3.5 0 0 1 7 0V11"/>',
      unlock: '<rect x="6" y="11" width="12" height="9" rx="1.6"/><path d="M8.5 11V8.2a3.5 3.5 0 0 1 6.7-1.4"/>',
      frunk: '<path d="M4 15h16M6 15l1.4-3.2A2 2 0 0 1 9.2 10.5h5.6a2 2 0 0 1 1.8 1.3L18 15"/><path d="M7 15v2.2M17 15v2.2"/><path d="M8.2 12.2h3.2"/>',
      trunk: '<path d="M4 14.5h16M6.2 14.5l1.2-2.4A2 2 0 0 1 9.2 11h5.6a2 2 0 0 1 1.8 1.1l1.2 2.4"/><path d="M7 14.5V17M17 14.5V17"/><path d="M13.2 12.4h2.6"/>',
      port: '<path d="M9 8v3M15 8v3"/><path d="M8 11h8v3.2a4 4 0 0 1-8 0V11z"/><path d="M12 18.2V21"/>',
      fan: '<circle cx="12" cy="12" r="2.1"/><path d="M12 9.6c2.2-2.6 5.2-.6 4.2 1.6M14.4 12c2.6 2.2.6 5.2-1.6 4.2M12 14.4c-2.2 2.6-5.2.6-4.2-1.6M9.6 12c-2.6-2.2-.6-5.2 1.6-4.2"/>'
    };
    var body = paths[name];
    if (!body) throw new Error("Unknown icon " + name);
    return '<svg class="icon" viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linejoin="round" stroke-linecap="round">' + body + "</svg>";
  }

  function ring() {
    return '<svg class="ring" viewBox="0 0 36 36" aria-hidden="true">' +
      '<circle class="track" pathLength="100" cx="18" cy="18" r="15.5"></circle>' +
      '<circle class="fill" pathLength="100" cx="18" cy="18" r="15.5"></circle>' +
      "</svg>";
  }

  function holdButton(cmd, glyph, label, pressed, aria) {
    return '<div class="action"><button type="button" class="hold" data-cmd="' + cmd + '" data-on="' + (pressed ? "true" : "false") + '" aria-label="' + esc(aria) + '">' +
      ring() + icon(glyph) + "</button><span>" + esc(label) + "</span></div>";
  }

  function closureLine(c) {
    var parts = [];
    if (c.frunkOpen) parts.push("Frunk open");
    if (c.trunkOpen) parts.push("Trunk open");
    if (c.portOpen) parts.push("Charge port open");
    return parts.join(" · ");
  }

  function nearbyChoices(c) {
    var list = [];
    if (!c.frunkOpen) list.push({ cmd: "arm-frunk", glyph: "frunk", label: "Open frunk", aria: "Hold to arm open frunk" });
    list.push({
      cmd: "arm-trunk",
      glyph: "trunk",
      label: c.trunkOpen ? "Close trunk" : "Open trunk",
      aria: c.trunkOpen ? "Hold to arm close trunk" : "Hold to arm open trunk"
    });
    if (c.locked) list.push({ cmd: "arm-unlock", glyph: "unlock", label: "Unlock", aria: "Hold to arm unlock" });
    else list.push({ cmd: "arm-lock", glyph: "lock", label: "Lock", aria: "Hold to arm lock" });
    return list;
  }

  function carReel(c) {
    var slides = cars.map(function (item) {
      return '<img src="' + esc(item.image) + '" alt="" draggable="false">';
    }).join("");
    return '<div class="car-reel" tabindex="0" aria-label="' +
      esc(c.name + ", " + c.model + ". Drag sideways to switch cars.") + '">' +
      '<div class="car-track" style="width:' + (cars.length * 100) + '%">' + slides + "</div></div>";
  }

  function renderHome(c) {
    return '<p class="car-name"><strong>' + esc(c.name) + "</strong><span>" + esc(c.model) + "</span></p>" +
      '<p class="status"' + (c.locked ? "" : ' data-unlocked="true"') + ">" + (c.locked ? "Locked" : "Unlocked") + "</p>" +
      carReel(c) +
      '<p class="readout"><span class="pct">' + c.battery + '%</span><span class="range">' + c.rangeKm + " km</span></p>" +
      '<div class="bar" style="--pct:' + c.battery + ";--limit:" + c.limit + '"><span class="bar-fill"></span><span class="bar-limit"></span></div>' +
      '<p class="closures">' + esc(closureLine(c)) + "</p>" +
      '<div class="actions actions-quad">' +
        holdButton("lock", c.locked ? "lock" : "unlock", c.locked ? "Unlock" : "Lock", c.locked, c.locked ? "Hold to unlock" : "Hold to lock") +
        holdButton("frunk", "frunk", "Frunk", c.frunkOpen, c.frunkOpen ? "Hold to close the frunk" : "Hold to open the frunk") +
        holdButton("trunk", "trunk", "Trunk", c.trunkOpen, c.trunkOpen ? "Hold to close the trunk" : "Hold to open the trunk") +
        holdButton("port", "port", "Port", c.portOpen, c.portOpen ? "Hold to close the charge port" : "Hold to open the charge port") +
      "</div>";
  }

  function renderClimate(c) {
    var on = c.climateOn;
    return '<div class="climate">' +
      '<p class="kicker"' + (on ? ' data-on="true"' : "") + ">Climate · " + (on ? "On" : "Off") + "</p>" +
      '<p class="inside"><span class="inside-temp">' + tempText(c.insideC) + "</span><small>inside</small></p>" +
      '<div class="setrow">' +
        '<button type="button" class="step" data-temp="-0.5" aria-label="Lower target temperature">−</button>' +
        "<div class=\"set\"><strong>" + tempText(c.setC) + "</strong><small>set</small></div>" +
        '<button type="button" class="step" data-temp="0.5" aria-label="Raise target temperature">+</button>' +
      "</div>" +
      holdButton("climate", "fan", on ? "Turn off" : "Turn on", on, on ? "Hold to turn climate off" : "Hold to turn climate on") +
      "</div>";
  }

  function renderNearby(c) {
    var armed = ui.armed;
    var buttons = nearbyChoices(c).map(function (item) {
      return holdButton(item.cmd, item.glyph, item.label, false, item.aria);
    }).join("");
    var banner = "";
    if (armed) {
      banner = '<p class="armed">Armed · ' + esc(armed.label) + " · 10 min</p>" +
        '<button type="button" class="cancel" data-cancel>Cancel</button>';
    }
    return '<p class="nearby-copy">One command, once, over Bluetooth, when the car is in range.</p>' +
      banner +
      '<div class="actions">' + buttons + "</div>" +
      (c.locked ? '<p class="hint hint-note">Unlocks in Bluetooth range.</p>' : "");
  }

  function renderFace() {
    var c = car();
    var html;
    switch (ui.screen) {
      case "home": html = renderHome(c); break;
      case "climate": html = renderClimate(c); break;
      case "nearby": html = renderNearby(c); break;
      default: throw new Error("Unknown screen " + ui.screen);
    }
    face.innerHTML = html;
    face.classList.toggle("face-center", ui.screen === "nearby");
    var fan = face.querySelector('[data-cmd="climate"] .icon');
    if (fan && c.climateOn) fan.classList.add("spin");
    var track = face.querySelector(".car-track");
    if (track) track.style.transform = "translateX(" + (-ui.car * (100 / cars.length)) + "%)";
  }

  function paint() {
    root.querySelectorAll("[data-screen]").forEach(function (tab) {
      var on = tab.dataset.screen === ui.screen;
      tab.setAttribute("aria-selected", on ? "true" : "false");
    });
    coach.textContent = COACH[ui.screen];
    prox.hidden = ui.screen !== "nearby";
    var product = root.closest(".product");
    if (product) product.style.setProperty("--glow", car().glow);
    if (stage) stage.style.setProperty("--glow", car().glow);
    renderFace();
    syncDistance();
  }

  function announce(text) {
    live.textContent = text;
    window.clearTimeout(flashTimer);
    if (text.indexOf("Sent") === 0) sentNote = text;
    syncDistance();
    flashTimer = window.setTimeout(function () {
      if (live.textContent === text) live.textContent = "";
      if (sentNote === text) sentNote = "";
      syncDistance();
    }, 2200);
  }

  function setScreen(name) {
    if (SCREENS.indexOf(name) === -1) throw new Error("Unknown screen " + name);
    if (ui.screen === name) return;
    cancelHold();
    ui.screen = name;
    paint();
  }

  function switchCarTo(index) {
    if (index === ui.car || index < 0 || index >= cars.length) return;
    cancelHold();
    ui.car = index;
    ui.armed = null;
    ui.distance = 12;
    distanceInput.value = "12";
    paint();
    announce(car().name + ", " + car().model);
  }

  function adjustTemp(delta) {
    var c = car();
    var next = Math.round((c.setC + delta) * 2) / 2;
    if (next < 15 || next > 28) return;
    c.setC = next;
    paint();
  }

  function applyToggle(cmd) {
    var c = car();
    switch (cmd) {
      case "lock":
        c.locked = !c.locked;
        return c.locked ? "Locked" : "Unlocked";
      case "frunk":
        c.frunkOpen = !c.frunkOpen;
        return c.frunkOpen ? "Frunk open" : "Frunk closed";
      case "trunk":
        c.trunkOpen = !c.trunkOpen;
        return c.trunkOpen ? "Trunk open" : "Trunk closed";
      case "port":
        c.portOpen = !c.portOpen;
        return c.portOpen ? "Charge port open" : "Charge port closed";
      case "climate":
        c.climateOn = !c.climateOn;
        return c.climateOn ? "Climate on" : "Climate off";
      default:
        throw new Error("Unknown command " + cmd);
    }
  }

  function armLabel(cmd) {
    var c = car();
    switch (cmd) {
      case "arm-frunk": return "Open frunk";
      case "arm-trunk": return c.trunkOpen ? "Close trunk" : "Open trunk";
      case "arm-lock": return "Lock";
      case "arm-unlock": return "Unlock";
      default: throw new Error("Unknown arm " + cmd);
    }
  }

  function runArmed() {
    var armed = ui.armed;
    if (!armed) return;
    var c = car();
    ui.armed = null;
    switch (armed.cmd) {
      case "arm-frunk": c.frunkOpen = true; break;
      case "arm-trunk": c.trunkOpen = !armed.trunkWasOpen; break;
      case "arm-lock": c.locked = true; break;
      case "arm-unlock": c.locked = false; break;
      default: throw new Error("Unknown armed command " + armed.cmd);
    }
    paint();
    announce("Sent · " + armed.label);
  }

  function arm(cmd) {
    var c = car();
    ui.armed = {
      cmd: cmd,
      label: armLabel(cmd),
      trunkWasOpen: c.trunkOpen
    };
    if (ui.distance >= IN_RANGE) {
      runArmed();
      return;
    }
    paint();
    announce("Armed · " + ui.armed.label);
  }

  function commit(cmd) {
    if (cmd.indexOf("arm-") === 0) {
      arm(cmd);
      return;
    }
    var message = applyToggle(cmd);
    paint();
    announce(message);
  }

  function cancelHold() {
    if (!hold) return;
    window.cancelAnimationFrame(hold.raf);
    hold = null;
  }

  function startHold(button) {
    if (button.disabled) return;
    cancelHold();
    var fill = button.querySelector(".fill");
    var started = performance.now();
    var cmd = button.dataset.cmd;
    function frame(now) {
      if (!hold || hold.cmd !== cmd) return;
      var progress = Math.min(1, (now - started) / HOLD_MS);
      if (fill) fill.style.strokeDashoffset = String(100 - progress * 100);
      if (progress < 1) {
        hold.raf = window.requestAnimationFrame(frame);
        return;
      }
      hold = null;
      commit(cmd);
    }
    hold = { cmd: cmd, raf: 0 };
    hold.raf = window.requestAnimationFrame(frame);
  }

  function inRangeText() {
    if (sentNote) return sentNote;
    var near = ui.distance >= IN_RANGE;
    if (ui.armed && near) return "In range";
    if (ui.armed) return "Armed · out of range";
    if (near) return "In range · nothing armed";
    return "Out of range";
  }

  function syncDistance() {
    var near = ui.distance >= IN_RANGE;
    proxRead.textContent = inRangeText();
    proxRead.dataset.hot = near ? "true" : "false";
    var valueText = near ? "In Bluetooth range" : "Out of range";
    distanceInput.setAttribute("aria-valuetext", valueText);
  }

  function setDistance(value) {
    ui.distance = Math.max(0, Math.min(100, value));
    syncDistance();
    if (ui.armed && ui.distance >= IN_RANGE) runArmed();
  }

  face.addEventListener("pointerdown", function (event) {
    var button = event.target.closest(".hold");
    if (!button || event.button > 0) return;
    event.preventDefault();
    startHold(button);
  });

  face.addEventListener("keydown", function (event) {
    if (event.repeat) return;
    if (event.key !== " " && event.key !== "Enter") return;
    var button = event.target.closest(".hold");
    if (!button) return;
    event.preventDefault();
    startHold(button);
  });

  function endHold() {
    if (!hold) return;
    cancelHold();
    face.querySelectorAll(".fill").forEach(function (node) {
      node.style.strokeDashoffset = "100";
    });
  }

  window.addEventListener("pointerup", endHold);
  window.addEventListener("pointercancel", endHold);
  face.addEventListener("keyup", function (event) {
    if (event.key === " " || event.key === "Enter") endHold();
  });

  face.addEventListener("contextmenu", function (event) {
    if (event.target.closest(".hold")) event.preventDefault();
  });

  face.addEventListener("click", function (event) {
    var temp = event.target.closest("[data-temp]");
    if (temp) { adjustTemp(Number(temp.dataset.temp)); return; }
    if (event.target.closest("[data-cancel]")) {
      ui.armed = null;
      paint();
      announce("Cancelled");
    }
  });

  root.querySelector(".tabs").addEventListener("click", function (event) {
    var tab = event.target.closest("[data-screen]");
    if (tab) setScreen(tab.dataset.screen);
  });

  var drag = null;
  var settleToken = 0;

  function motionOk() {
    return !window.matchMedia("(prefers-reduced-motion: reduce)").matches;
  }

  function placeTrack(track, index, px) {
    var shift = -index * (100 / cars.length);
    track.style.transform = "translateX(calc(" + shift + "% + " + px + "px))";
  }

  function finishDrag() {
    if (!drag) return;
    var dx = drag.dx;
    var width = drag.width;
    var track = drag.track;
    var moved = drag.locked;
    drag = null;
    if (!moved || !track) return;
    var threshold = Math.min(72, width * 0.22);
    var next = ui.car;
    if (dx <= -threshold && ui.car < cars.length - 1) next = ui.car + 1;
    else if (dx >= threshold && ui.car > 0) next = ui.car - 1;
    if (!motionOk()) {
      switchCarTo(next);
      return;
    }
    var token = ++settleToken;
    track.classList.add("is-settling");
    placeTrack(track, next, 0);
    function done() {
      if (token !== settleToken) return;
      settleToken += 1;
      switchCarTo(next);
    }
    track.addEventListener("transitionend", function onEnd(event) {
      if (event.target !== track) return;
      track.removeEventListener("transitionend", onEnd);
      done();
    });
    window.setTimeout(done, 320);
  }

  face.addEventListener("pointerdown", function (event) {
    var reel = event.target.closest(".car-reel");
    if (!reel || event.button > 0) return;
    settleToken += 1;
    drag = {
      id: event.pointerId,
      x: event.clientX,
      y: event.clientY,
      dx: 0,
      locked: false,
      width: reel.clientWidth,
      reel: reel,
      track: reel.querySelector(".car-track")
    };
  });

  face.addEventListener("pointermove", function (event) {
    if (!drag || event.pointerId !== drag.id || !drag.track) return;
    var dx = event.clientX - drag.x;
    var dy = event.clientY - drag.y;
    if (!drag.locked) {
      if (Math.abs(dx) < 8 && Math.abs(dy) < 8) return;
      if (Math.abs(dy) > Math.abs(dx)) {
        drag = null;
        return;
      }
      drag.locked = true;
      drag.track.classList.remove("is-settling");
      drag.reel.setPointerCapture(event.pointerId);
    }
    var pull = dx;
    if ((ui.car === 0 && pull > 0) || (ui.car === cars.length - 1 && pull < 0)) pull *= 0.32;
    drag.dx = pull;
    placeTrack(drag.track, ui.car, pull);
    event.preventDefault();
  });

  face.addEventListener("pointerup", finishDrag);
  face.addEventListener("pointercancel", finishDrag);
  face.addEventListener("dragstart", function (event) {
    if (event.target.closest(".car-reel")) event.preventDefault();
  });

  face.addEventListener("keydown", function (event) {
    if (!event.target.closest(".car-reel")) return;
    if (event.key !== "ArrowRight" && event.key !== "ArrowLeft") return;
    event.preventDefault();
    switchCarTo(ui.car + (event.key === "ArrowRight" ? 1 : -1));
  });

  var swipe = null;
  screenEl.addEventListener("pointerdown", function (event) {
    if (event.target.closest("button") || event.target.closest(".car-reel")) return;
    swipe = { x: event.clientX, y: event.clientY };
  });
  screenEl.addEventListener("pointerup", function (event) {
    if (!swipe) return;
    var dx = event.clientX - swipe.x;
    var dy = event.clientY - swipe.y;
    swipe = null;
    if (Math.abs(dx) < 48 || Math.abs(dx) < Math.abs(dy) * 1.4) return;
    var index = SCREENS.indexOf(ui.screen);
    setScreen(SCREENS[(index + (dx < 0 ? 1 : -1) + SCREENS.length) % SCREENS.length]);
  });

  distanceInput.addEventListener("input", function () {
    setDistance(Number(distanceInput.value));
  });

  document.addEventListener("click", function (event) {
    var menu = document.querySelector(".product .guides");
    if (menu && menu.open && !menu.contains(event.target)) menu.open = false;
  });

  document.addEventListener("keydown", function (event) {
    if (event.key !== "Escape") return;
    var menu = document.querySelector(".product .guides");
    if (menu) menu.open = false;
  });

  window.setInterval(function () {
    if (document.hidden) return;
    var c = car();
    if (!c.climateOn || c.insideC === c.setC) return;
    c.insideC = c.insideC < c.setC
      ? Math.min(c.setC, c.insideC + 0.5)
      : Math.max(c.setC, c.insideC - 0.5);
    var node = face.querySelector(".inside-temp");
    if (node) node.textContent = tempText(c.insideC);
  }, 1200);

  window.setInterval(tickClock, 15000);
  tickClock();
  paint();
})();
