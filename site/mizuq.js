/* mizuq shared site runtime — zero external requests, reduced-motion safe */
(function () {
  var root = document.documentElement;
  var reduced = window.matchMedia("(prefers-reduced-motion: reduce)").matches;

  function isDarkNow() {
    var cur = root.getAttribute("data-theme");
    if (cur === "dark") return true;
    if (cur === "paper") return false;
    return window.matchMedia("(prefers-color-scheme: dark)").matches;
  }

  // Water-ripple theme switcher (shared across all pages)
  var themeBtn = document.getElementById("themeBtn");
  var themeLabel = document.getElementById("themeLabel");
  var themeIcon = document.getElementById("themeIcon");
  var sunPath = "M12 4v2m0 12v2M4 12h2m12 0h2m-2.93-5.07-1.41 1.41M8.34 15.66l-1.41 1.41m0-10.14 1.41 1.41m7.32 7.32 1.41 1.41M15.5 12a3.5 3.5 0 1 1-7 0 3.5 3.5 0 0 1 7 0Z";
  var moonPath = "M20 14.5A8 8 0 0 1 9.5 4a6.5 6.5 0 1 0 10.5 10.5Z";
  function syncThemeLabel() {
    var dark = isDarkNow();
    if (themeLabel) themeLabel.textContent = dark ? "Paper" : "Dark";
    if (themeIcon) themeIcon.setAttribute("d", dark ? sunPath : moonPath);
    if (themeBtn) themeBtn.setAttribute("aria-label", dark ? "Switch to Paper theme" : "Switch to Dark theme");
  }
  syncThemeLabel();

  if (themeBtn) {
    themeBtn.addEventListener("click", function () {
      var rect = themeBtn.getBoundingClientRect();
      root.style.setProperty("--rx", (rect.left + rect.width / 2) + "px");
      root.style.setProperty("--ry", (rect.top + rect.height / 2) + "px");
      var next = isDarkNow() ? "paper" : "dark";
      var apply = function () {
        root.setAttribute("data-theme", next);
        try { localStorage.setItem("mizuq-theme", next); } catch (e) {}
        syncThemeLabel();
      };
      if (document.startViewTransition && !reduced) {
        document.startViewTransition(apply);
      } else {
        apply();
      }
    });
  }

  // Mobile navigation drawer
  var menuBtn = document.getElementById("menuBtn");
  var drawer = document.getElementById("mobileDrawer");
  if (menuBtn && drawer) {
    menuBtn.addEventListener("click", function () {
      var open = drawer.classList.toggle("open");
      menuBtn.setAttribute("aria-expanded", String(open));
    });
  }

  // Scroll progress bar
  var progress = document.getElementById("scrollProgress");
  if (progress) {
    var onScroll = function () {
      var h = document.documentElement.scrollHeight - window.innerHeight;
      var p = h > 0 ? Math.min(1, Math.max(0, window.scrollY / h)) : 0;
      progress.style.transform = "scaleX(" + p + ")";
    };
    window.addEventListener("scroll", onScroll, { passive: true });
    onScroll();
  }

  // Scroll reveal + SVG route path draw
  var reveals = document.querySelectorAll(".reveal");
  if (!reduced && "IntersectionObserver" in window) {
    var io = new IntersectionObserver(function (entries) {
      entries.forEach(function (entry) {
        if (entry.isIntersecting) {
          entry.target.classList.add("in");
          if (entry.target.classList.contains("route-canvas")) {
            entry.target.classList.add("drawn");
          }
          io.unobserve(entry.target);
        }
      });
    }, { threshold: 0.04, rootMargin: "0px 0px -8px 0px" });
    reveals.forEach(function (el) { io.observe(el); });
    document.querySelectorAll(".route-canvas").forEach(function (el) { io.observe(el); });
  } else {
    reveals.forEach(function (el) { el.classList.add("in"); });
    document.querySelectorAll(".route-canvas").forEach(function (el) { el.classList.add("drawn"); });
  }

  // Sticky TOC scroll-spy (Privacy Policy & Terms)
  var tocLinks = Array.prototype.slice.call(document.querySelectorAll(".toc a[href^='#']"));
  if (tocLinks.length && "IntersectionObserver" in window) {
    var byId = {};
    tocLinks.forEach(function (a) { byId[a.getAttribute("href").slice(1)] = a; });
    var spy = new IntersectionObserver(function (entries) {
      entries.forEach(function (entry) {
        if (entry.isIntersecting && byId[entry.target.id]) {
          tocLinks.forEach(function (l) { l.classList.remove("active"); });
          byId[entry.target.id].classList.add("active");
        }
      });
    }, { rootMargin: "-20% 0px -65% 0px" });
    Object.keys(byId).forEach(function (id) {
      var target = document.getElementById(id);
      if (target) spy.observe(target);
    });
  }

  // Interactive Phone Showcase tabs (Homepage)
  var phoneTabs = document.querySelectorAll("[data-phone-tab]");
  if (phoneTabs.length) {
    var panes = document.querySelectorAll("[data-phone-pane]");
    phoneTabs.forEach(function (btn) {
      btn.addEventListener("click", function () {
        var id = btn.getAttribute("data-phone-tab");
        phoneTabs.forEach(function (b) { b.setAttribute("aria-selected", String(b === btn)); });
        panes.forEach(function (p) { p.classList.toggle("active", p.getAttribute("data-phone-pane") === id); });
      });
    });
  }

  // Gentle cursor tilt on hero phone
  var phoneFrame = document.getElementById("phoneFrame");
  if (!reduced && phoneFrame && window.matchMedia("(pointer: fine)").matches) {
    window.addEventListener("pointermove", function (e) {
      var nx = (e.clientX / window.innerWidth) * 2 - 1;
      var ny = (e.clientY / window.innerHeight) * 2 - 1;
      phoneFrame.style.transform =
        "perspective(1100px) rotateY(" + (nx * 4.5 - 2).toFixed(2) + "deg) rotateX(" + (-ny * 3 + 1).toFixed(2) + "deg)";
    }, { passive: true });
  }

  // Route pipeline: exact path-locked nodes, interactive draw-to-step, traveling signal pulse & auto-advance
  var routeStops = Array.prototype.slice.call(document.querySelectorAll("[data-route-step]"));
  var routeData = [
    {
      title: "Bank SMS or email arrives",
      body: "On the phone, the SMS receiver watches incoming alerts when SMS permission is granted. If you opt into the separate Gmail addon, it queries only allowlisted financial senders over HTTPS.",
      fact: "Personal texts and unrelated mail are skipped before parsing begins."
    },
    {
      title: "Allowlist & authenticity check",
      body: "SMS headers must match a bundled or user-added bank pattern. Email alerts must pass the allowlist and explicit SPF, DKIM, or DMARC verification; spam and trash are excluded.",
      fact: "Email alerts always land in your Inbox first for review."
    },
    {
      title: "Linear-time RE2/J template match",
      body: "Messages are parsed strictly in memory with Google RE2/J so no crafted text can stall the thread. Amount, date, merchant, last 4 digits, and reference number are extracted cleanly.",
      fact: "Guaranteed linear runtime — zero catastrophic backtracking."
    },
    {
      title: "Raw text discarded immediately",
      body: "Once structured fields are extracted, the raw SMS body, email HTML, subject line, OTPs, PINs, and full account numbers are thrown away. Only a SHA-256 hash remains for deduplication.",
      fact: "Same payment seen in SMS and email merges into one row via reference key."
    },
    {
      title: "Sealed inside SQLCipher",
      body: "Verified entries are written to Room on top of SQLCipher using a 256-bit key wrapped inside Android Keystore. System cloud backup and device-to-device transfer are disabled.",
      fact: "com.mizuq.app declares zero INTERNET permission."
    }
  ];
  var routeTrack = document.getElementById("routeTrack");
  var routeProgress = document.getElementById("routeProgress");
  var routePulse = document.getElementById("routePulse");
  var routeCanvas = document.getElementById("routeCanvas");
  var routeNodes = Array.prototype.slice.call(document.querySelectorAll("[data-step]"));
  if (routeStops.length && routeTrack && routeTrack.getTotalLength) {
    var totalLen = routeTrack.getTotalLength();
    var stepFractions = [0.02, 0.26, 0.50, 0.74, 0.98];
    var stepLengths = stepFractions.map(function (f) { return totalLen * f; });
    var activeStep = 0;
    var userInteracted = false;
    var pulseRaf = null;
    var autoTimer = null;

    // Position every SVG node mathematically ON the curve so nothing ever floats off the path
    routeNodes.forEach(function (node, idx) {
      var pt = routeTrack.getPointAtLength(stepLengths[idx]);
      node.setAttribute("transform", "translate(" + pt.x.toFixed(2) + " " + pt.y.toFixed(2) + ")");
    });
    if (routeProgress) {
      routeProgress.style.strokeDasharray = totalLen.toFixed(2);
      routeProgress.style.strokeDashoffset = (totalLen - stepLengths[0]).toFixed(2);
    }

    var rTitle = document.getElementById("routeTitle");
    var rBody = document.getElementById("routeBody");
    var rFact = document.getElementById("routeFact");
    var rDetail = document.querySelector(".route-detail");
    var startTs = null;

    function selectStep(idx, fromUser) {
      if (fromUser) {
        userInteracted = true;
        if (autoTimer) { clearInterval(autoTimer); autoTimer = null; }
      }
      activeStep = idx;
      startTs = null;
      routeStops.forEach(function (b, i) { b.setAttribute("aria-pressed", String(i === idx)); });
      routeNodes.forEach(function (n, i) {
        n.classList.toggle("is-active", i === idx);
        n.classList.toggle("is-passed", i < idx);
      });
      if (routeProgress) {
        routeProgress.style.strokeDashoffset = (totalLen - stepLengths[idx]).toFixed(2);
      }
      var item = routeData[idx];
      if (rTitle) rTitle.textContent = item.title;
      if (rBody) rBody.textContent = item.body;
      if (rFact) rFact.textContent = item.fact;
      if (rDetail && !reduced) {
        rDetail.classList.remove("swap");
        void rDetail.offsetWidth;
        rDetail.classList.add("swap");
      }
    }

    routeStops.forEach(function (btn, idx) {
      btn.addEventListener("click", function () { selectStep(idx, true); });
    });
    routeNodes.forEach(function (node, idx) {
      node.addEventListener("click", function () { selectStep(idx, true); });
      node.addEventListener("keydown", function (e) {
        if (e.key === "Enter" || e.key === " ") { e.preventDefault(); selectStep(idx, true); }
      });
    });

    selectStep(0, false);

    // Continuous smooth traveling light bead along the active route curve
    if (!reduced && routePulse) {
      var tick = function (ts) {
        if (startTs === null) startTs = ts;
        var span = Math.max(stepLengths[activeStep], totalLen * 0.24);
        var cycle = ((ts - startTs) % 2100) / 2100;
        var eased = cycle < 0.5 ? 2 * cycle * cycle : 1 - Math.pow(-2 * cycle + 2, 2) / 2;
        var dist = eased * span;
        var pt = routeTrack.getPointAtLength(dist);
        routePulse.setAttribute("cx", pt.x.toFixed(2));
        routePulse.setAttribute("cy", pt.y.toFixed(2));
        routePulse.setAttribute("opacity", cycle < 0.08 ? (cycle / 0.08).toFixed(2) : cycle > 0.9 ? ((1 - cycle) / 0.1).toFixed(2) : "1");
        pulseRaf = requestAnimationFrame(tick);
      };
      pulseRaf = requestAnimationFrame(tick);

      // Gentle auto-walk through stops until the visitor interacts or hovers
      var routePaused = false;
      if (routeCanvas) {
        routeCanvas.addEventListener("pointerenter", function () { routePaused = true; });
        routeCanvas.addEventListener("pointerleave", function () { routePaused = false; });
      }
      autoTimer = setInterval(function () {
        if (!userInteracted && !routePaused && document.visibilityState === "visible") {
          selectStep((activeStep + 1) % routeData.length, false);
        }
      }, 2800);
    } else if (routePulse) {
      var endPt = routeTrack.getPointAtLength(stepLengths[0]);
      routePulse.setAttribute("cx", endPt.x.toFixed(2));
      routePulse.setAttribute("cy", endPt.y.toFixed(2));
    }
  }

  // Interactive Afterimage SMS parser demo (sample anonymized data)
  var parserSamples = {
    slice: {
      raw: "sender: VM-SLCBNK-S\nRs. 100.00 spent on your credit card XX1234 at Tonique on 01-Jan-26 (UPI Ref: 400000000001). Not you? Call 080-4832-9999 - slice",
      rows: [
        ["Status", "Parsed · Expense"],
        ["Account", "slice · Credit card ••1234"],
        ["Amount", "₹100.00"],
        ["Merchant", "Tonique"],
        ["Dedupe key", "400000000001"],
        ["Raw SMS stored", "Never (hash only)"]
      ]
    },
    upi: {
      raw: "sender: AD-HDFCBK\nRs. 640.00 debited from A/c XX4821 to Bookshop on 18-Dec-26 Ref No 601234567890.",
      rows: [
        ["Status", "Parsed · Expense"],
        ["Account", "HDFC ••4821"],
        ["Amount", "₹640.00"],
        ["Merchant", "Bookshop"],
        ["Dedupe key", "601234567890"],
        ["Raw SMS stored", "Never (hash only)"]
      ]
    },
    otp: {
      raw: "sender: VM-HDFCBK\n123456 is your OTP for online payment of Rs. 2,400.00. Do not share this code with anyone.",
      rows: [
        ["Status", "Ignored · Reject layer"],
        ["Reason", "OTP security message"],
        ["Ledger entry", "None created"],
        ["OTP stored", "Never"],
        ["Raw SMS stored", "Never"],
        ["Action", "Discarded in memory"]
      ]
    }
  };
  var parserBtns = document.querySelectorAll("[data-sample]");
  if (parserBtns.length) {
    var pRaw = document.getElementById("parserRaw");
    var pOut = document.getElementById("parserOut");
    var renderSample = function (key) {
      var s = parserSamples[key];
      if (!s) return;
      if (pRaw) pRaw.textContent = s.raw;
      if (pOut) {
        pOut.innerHTML = "";
        s.rows.forEach(function (pair, idx) {
          var div = document.createElement("div");
          div.className = "kv";
          div.style.animationDelay = (idx * 35) + "ms";
          var k = document.createElement("span");
          k.textContent = pair[0];
          var v = document.createElement("strong");
          v.className = "tnum";
          v.textContent = pair[1];
          div.appendChild(k);
          div.appendChild(v);
          pOut.appendChild(div);
        });
      }
    };
    parserBtns.forEach(function (btn) {
      btn.addEventListener("click", function () {
        parserBtns.forEach(function (b) { b.setAttribute("aria-pressed", String(b === btn)); });
        renderSample(btn.getAttribute("data-sample"));
      });
    });
    renderSample("slice");
  }

  // Interactive Bento Stats Demo (sample data — recomputes totals + donut SVG)
  var statsData = {
    month: {
      income: 58000, expense: 15820,
      cats: [
        { name: "Dining & Cafe", amt: 4280, color: "var(--expense)" },
        { name: "Groceries", amt: 5140, color: "var(--income)" },
        { name: "Shopping", amt: 3800, color: "var(--gold)" },
        { name: "Transit", amt: 2600, color: "var(--muted)" }
      ],
      txs: [
        ["R", "Roast Cafe", "Card · SMS", "−₹480", "exp"],
        ["G", "Corner Market", "UPI · SMS", "−₹1,420", "exp"],
        ["S", "Salary Credit", "Bank · SMS", "+₹58,000", "inc"],
        ["M", "Metro Pass", "UPI · SMS", "−₹500", "exp"]
      ]
    },
    "30d": {
      income: 58000, expense: 21400,
      cats: [
        { name: "Groceries", amt: 6840, color: "var(--income)" },
        { name: "Dining & Cafe", amt: 5960, color: "var(--expense)" },
        { name: "Shopping", amt: 5400, color: "var(--gold)" },
        { name: "Transit", amt: 3200, color: "var(--muted)" }
      ],
      txs: [
        ["B", "Bookshop", "Cash · Manual", "−₹640", "exp"],
        ["C", "Cloud Storage", "Card · Email", "−₹130", "exp"],
        ["D", "Dinner Split", "UPI · SMS", "−₹890", "exp"],
        ["S", "Salary Credit", "Bank · SMS", "+₹58,000", "inc"]
      ]
    },
    all: {
      income: 174000, expense: 62800,
      cats: [
        { name: "Groceries", amt: 20400, color: "var(--income)" },
        { name: "Shopping", amt: 17200, color: "var(--gold)" },
        { name: "Dining & Cafe", amt: 15800, color: "var(--expense)" },
        { name: "Transit", amt: 9400, color: "var(--muted)" }
      ],
      txs: [
        ["R", "Refund", "Card · SMS", "+₹499", "inc"],
        ["T", "Train Ticket", "Card · SMS", "−₹1,840", "exp"],
        ["G", "Corner Market", "UPI · SMS", "−₹2,180", "exp"],
        ["S", "Salary Credit", "Bank · SMS", "+₹58,000", "inc"]
      ]
    }
  };
  var statBtns = document.querySelectorAll("[data-range]");
  if (statBtns.length) {
    var dSvg = document.getElementById("demoDonut");
    var dCenter = document.getElementById("demoDonutTotal");
    var dLegend = document.getElementById("demoLegend");
    var dIn = document.getElementById("demoIn");
    var dOut = document.getElementById("demoOut");
    var dCount = document.getElementById("demoCount");
    var dTxs = document.getElementById("demoTxs");
    var formatInr = function (n) { return "₹" + n.toLocaleString("en-IN"); };

    var renderStats = function (rangeKey) {
      var d = statsData[rangeKey];
      if (!d) return;
      if (dIn) dIn.textContent = "+" + formatInr(d.income);
      if (dOut) dOut.textContent = "−" + formatInr(d.expense);
      if (dCount) dCount.textContent = String(d.txs.length);
      if (dCenter) dCenter.textContent = formatInr(d.expense);

      var circ = 2 * Math.PI * 72;
      var offset = 0;
      if (dSvg) {
        // Reuse persistent <circle> nodes so CSS stroke transitions morph smoothly across range switches
        var existing = dSvg.querySelectorAll("circle.donut-seg");
        if (existing.length !== d.cats.length) {
          dSvg.innerHTML = "";
          d.cats.forEach(function () {
            var cEl = document.createElementNS("http://www.w3.org/2000/svg", "circle");
            cEl.setAttribute("cx", "98");
            cEl.setAttribute("cy", "98");
            cEl.setAttribute("r", "72");
            cEl.setAttribute("fill", "none");
            cEl.setAttribute("stroke-width", "18");
            cEl.setAttribute("transform", "rotate(-90 98 98)");
            cEl.setAttribute("class", "donut-seg");
            dSvg.appendChild(cEl);
          });
          existing = dSvg.querySelectorAll("circle.donut-seg");
        }
        d.cats.forEach(function (c, i) {
          var frac = c.amt / d.expense;
          var len = Math.max(0, frac * circ - 4);
          var circle = existing[i];
          circle.setAttribute("stroke", c.color);
          circle.setAttribute("stroke-dasharray", len.toFixed(2) + " " + circ.toFixed(2));
          circle.setAttribute("stroke-dashoffset", (-offset).toFixed(2));
          offset += frac * circ;
        });
      }
      if (dLegend) {
        dLegend.innerHTML = "";
        d.cats.forEach(function (c) {
          var pct = ((c.amt / d.expense) * 100).toFixed(1) + "%";
          var row = document.createElement("div");
          row.className = "legend-row tnum";
          row.innerHTML =
            "<span class='dot' style='background:" + c.color + "'></span>" +
            "<span class='name'>" + c.name + "</span>" +
            "<strong>" + formatInr(c.amt) + "</strong>" +
            "<span class='pct'>" + pct + "</span>";
          dLegend.appendChild(row);
        });
      }
      if (dTxs) {
        dTxs.innerHTML = "";
        d.txs.forEach(function (t) {
          var row = document.createElement("div");
          row.className = "demo-tx tnum";
          var bg = t[4] === "inc" ? "color-mix(in srgb, var(--income) 16%, transparent)" : "color-mix(in srgb, var(--expense) 16%, transparent)";
          var fg = t[4] === "inc" ? "var(--income)" : "var(--expense)";
          row.innerHTML =
            "<span class='p-badge' style='background:" + bg + ";color:" + fg + "'>" + t[0] + "</span>" +
            "<div class='m'><strong>" + t[1] + "</strong><small>" + t[2] + "</small></div>" +
            "<strong class='" + t[4] + "'>" + t[3] + "</strong>";
          dTxs.appendChild(row);
        });
      }
    };
    statBtns.forEach(function (btn) {
      btn.addEventListener("click", function () {
        statBtns.forEach(function (b) { b.setAttribute("aria-pressed", String(b === btn)); });
        renderStats(btn.getAttribute("data-range"));
      });
    });
    renderStats("month");
  }

  // Interactive Credit Card Billing Cycle simulator
  var cycleBtns = document.querySelectorAll("[data-cycle]");
  if (cycleBtns.length) {
    var cWindow = document.getElementById("cycleWindow");
    var cDue = document.getElementById("cycleDue");
    var cDays = document.getElementById("cycleDays");
    var cArc = document.getElementById("cycleArc");
    var cCirc = 2 * Math.PI * 44;
    var cycles = {
      "1": { win: "1 Dec – 31 Dec", due: "15 Jan", elapsed: 23, total: 31 },
      "15": { win: "15 Dec – 14 Jan", due: "29 Jan", elapsed: 9, total: 31 },
      "21": { win: "21 Dec – 20 Jan", due: "4 Feb", elapsed: 3, total: 31 },
      "28": { win: "28 Nov – 27 Dec", due: "11 Jan", elapsed: 26, total: 30 }
    };
    var renderCycle = function (day) {
      var c = cycles[day];
      if (!c) return;
      var left = Math.max(0, c.total - c.elapsed);
      if (cWindow) cWindow.textContent = c.win;
      if (cDue) cDue.textContent = c.due + " (+15d)";
      if (cDays) cDays.textContent = left + "d";
      if (cArc) {
        cArc.setAttribute("stroke-dasharray", cCirc.toFixed(1));
        cArc.setAttribute("stroke-dashoffset", (cCirc * (1 - c.elapsed / c.total)).toFixed(1));
      }
    };
    cycleBtns.forEach(function (btn) {
      btn.addEventListener("click", function () {
        cycleBtns.forEach(function (b) { b.setAttribute("aria-pressed", String(b === btn)); });
        renderCycle(btn.getAttribute("data-cycle"));
      });
    });
    renderCycle("28");
  }

  // Circular swipeable Coverflow screen mockup carousel
  var cfWrap = document.getElementById("screenCarousel");
  var cfStage = document.getElementById("cfStage");
  if (cfWrap && cfStage) {
    var cfSlides = Array.prototype.slice.call(cfStage.querySelectorAll(".cf-slide"));
    var cfDotsWrap = document.getElementById("cfDots");
    var cfTitle = document.getElementById("cfTitle");
    var cfSub = document.getElementById("cfSub");
    var cfPrev = document.getElementById("cfPrev");
    var cfNext = document.getElementById("cfNext");
    var cfN = cfSlides.length;
    var cfActive = 0;
    var dragPx = 0;
    var dragging = false;
    var dragStartX = 0;
    var dragMoved = false;
    var wheelLock = 0;

    var cfDots = cfSlides.map(function (slide, idx) {
      var dot = document.createElement("button");
      dot.type = "button";
      dot.className = "cf-dot";
      dot.setAttribute("role", "tab");
      dot.setAttribute("aria-label", slide.getAttribute("data-caption") || ("Screen " + (idx + 1)));
      dot.addEventListener("click", function () { goTo(idx); });
      if (cfDotsWrap) cfDotsWrap.appendChild(dot);
      return dot;
    });

    function signedOffset(idx, center) {
      var d = ((idx - center) % cfN + cfN) % cfN;
      if (d > cfN / 2) d -= cfN;
      return d;
    }

    function layoutSlides() {
      var w = cfStage.clientWidth || 1000;
      var step1 = Math.min(248, w * 0.255);
      var step2 = Math.min(436, w * 0.445);
      var dragFrac = dragPx / Math.max(step1, 1);

      cfSlides.forEach(function (slide, idx) {
        var raw = signedOffset(idx, cfActive) + dragFrac;
        var abs = Math.abs(raw);
        var sign = raw < 0 ? -1 : 1;
        var tx;
        if (abs <= 1) {
          tx = raw * step1;
        } else if (abs <= 2) {
          tx = sign * (step1 + (abs - 1) * (step2 - step1));
        } else {
          tx = sign * (step2 + Math.min(abs - 2, 1) * 90);
        }
        var scale = Math.max(0.48, abs <= 1 ? 1 - 0.19 * abs : 0.81 - 0.18 * (abs - 1));
        var op = abs <= 0.01 ? 1 : abs <= 1 ? 1 - 0.28 * abs : abs <= 2 ? 0.72 - 0.36 * (abs - 1) : Math.max(0, 0.36 * (1 - (abs - 2)));
        var z = 20 - Math.round(abs * 5);

        slide.style.transform = "translate3d(" + tx.toFixed(1) + "px, 0, 0) scale(" + scale.toFixed(3) + ")";
        slide.style.opacity = op.toFixed(3);
        slide.style.zIndex = String(z);
        slide.style.pointerEvents = abs <= 2.2 ? "auto" : "none";
        slide.classList.toggle("is-center", idx === cfActive && !dragging);
        slide.setAttribute("aria-hidden", abs > 2.2 ? "true" : "false");
      });

      var cur = cfSlides[cfActive];
      if (cfTitle) cfTitle.textContent = cur.getAttribute("data-caption") || "";
      if (cfSub) cfSub.textContent = cur.getAttribute("data-sub") || "";
      cfDots.forEach(function (dot, i) { dot.setAttribute("aria-selected", String(i === cfActive)); });
    }

    function goTo(idx) {
      cfActive = ((idx % cfN) + cfN) % cfN;
      dragPx = 0;
      layoutSlides();
    }

    cfSlides.forEach(function (slide, idx) {
      slide.addEventListener("click", function () {
        if (dragMoved) return;
        if (idx !== cfActive) goTo(idx);
      });
    });

    if (cfPrev) cfPrev.addEventListener("click", function () { goTo(cfActive - 1); });
    if (cfNext) cfNext.addEventListener("click", function () { goTo(cfActive + 1); });

    cfStage.addEventListener("pointerdown", function (e) {
      if (e.button !== 0 && e.pointerType === "mouse") return;
      dragging = true;
      dragMoved = false;
      dragStartX = e.clientX;
      dragPx = 0;
      cfStage.classList.add("is-dragging");
      cfStage.setPointerCapture(e.pointerId);
    });
    cfStage.addEventListener("pointermove", function (e) {
      if (!dragging) return;
      dragPx = e.clientX - dragStartX;
      if (Math.abs(dragPx) > 8) dragMoved = true;
      layoutSlides();
    });
    function finishDrag() {
      if (!dragging) return;
      dragging = false;
      cfStage.classList.remove("is-dragging");
      var threshold = Math.min(68, (cfStage.clientWidth || 600) * 0.12);
      if (dragPx <= -threshold) {
        goTo(cfActive + 1);
      } else if (dragPx >= threshold) {
        goTo(cfActive - 1);
      } else {
        dragPx = 0;
        layoutSlides();
      }
      setTimeout(function () { dragMoved = false; }, 0);
    }
    cfStage.addEventListener("pointerup", finishDrag);
    cfStage.addEventListener("pointercancel", finishDrag);

    cfStage.addEventListener("wheel", function (e) {
      var dominant = Math.abs(e.deltaX) > Math.abs(e.deltaY) ? e.deltaX : 0;
      if (Math.abs(dominant) < 18) return;
      e.preventDefault();
      var now = Date.now();
      if (now - wheelLock < 280) return;
      wheelLock = now;
      goTo(cfActive + (dominant > 0 ? 1 : -1));
    }, { passive: false });

    cfWrap.addEventListener("keydown", function (e) {
      if (e.key === "ArrowLeft") { e.preventDefault(); goTo(cfActive - 1); }
      if (e.key === "ArrowRight") { e.preventDefault(); goTo(cfActive + 1); }
    });

    window.addEventListener("resize", layoutSlides);
    layoutSlides();
  }
})();
