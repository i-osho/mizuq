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
  function syncThemeLabel() {
    if (themeLabel) themeLabel.textContent = isDarkNow() ? "Paper" : "Dark";
    if (themeBtn) themeBtn.setAttribute("aria-label", isDarkNow() ? "Switch to Paper theme" : "Switch to Dark theme");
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

  // Terrain route interactive stops
  var routeStops = document.querySelectorAll("[data-route-step]");
  var routeData = [
    {
      title: "Bank SMS or email arrives",
      body: "On the phone, the SMS receiver watches incoming alerts when SMS permission is granted. If you opt into the separate Gmail addon, it queries only allowlisted financial senders over HTTPS.",
      fact: "Personal texts and unrelated mail are skipped before parsing begins."
    },
    {
      title: "Allowlist & authenticity check",
      body: "SMS headers must match a bundled or user-added bank pattern. Email alerts must pass the allowlist and explicit SPF, DKIM, or DMARC verification; spam and trash are excluded.",
      fact: "Zero arbitrary sender access; email alerts always land in your Inbox for review."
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
  if (routeStops.length) {
    var rTitle = document.getElementById("routeTitle");
    var rBody = document.getElementById("routeBody");
    var rFact = document.getElementById("routeFact");
    routeStops.forEach(function (btn, idx) {
      btn.addEventListener("click", function () {
        routeStops.forEach(function (b) { b.setAttribute("aria-pressed", String(b === btn)); });
        var item = routeData[idx];
        if (rTitle) rTitle.textContent = item.title;
        if (rBody) rBody.textContent = item.body;
        if (rFact) rFact.textContent = item.fact;
      });
    });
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
        s.rows.forEach(function (pair) {
          var div = document.createElement("div");
          div.className = "kv";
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
        dSvg.innerHTML = "";
        d.cats.forEach(function (c) {
          var frac = c.amt / d.expense;
          var len = Math.max(0, frac * circ - 4);
          var circle = document.createElementNS("http://www.w3.org/2000/svg", "circle");
          circle.setAttribute("cx", "98");
          circle.setAttribute("cy", "98");
          circle.setAttribute("r", "72");
          circle.setAttribute("fill", "none");
          circle.setAttribute("stroke", c.color);
          circle.setAttribute("stroke-width", "18");
          circle.setAttribute("stroke-dasharray", len.toFixed(2) + " " + circ.toFixed(2));
          circle.setAttribute("stroke-dashoffset", (-offset).toFixed(2));
          circle.setAttribute("transform", "rotate(-90 98 98)");
          circle.setAttribute("class", "donut-seg");
          dSvg.appendChild(circle);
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
})();
