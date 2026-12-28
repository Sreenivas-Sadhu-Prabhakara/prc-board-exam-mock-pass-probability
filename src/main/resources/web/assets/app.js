/* PRC Mock & Readiness — the local interface.
 *
 * Every rule lives in the Java domain behind /api; this file only draws the
 * answers. All user text goes in with textContent, never as markup. */
(function () {
  "use strict";

  var state = null;     // /api/state
  var cand = null;      // the open candidate view
  var paper = null;     // the open delivered paper
  var editing = null;   // the profile being edited
  var ticker = null;

  function el(tag, cls, text) {
    var n = document.createElement(tag);
    if (cls) n.className = cls;
    if (text !== undefined && text !== null) n.textContent = String(text);
    return n;
  }
  function byId(id) { return document.getElementById(id); }
  function clear(n) { while (n.firstChild) n.removeChild(n.firstChild); }
  function row(cells, header) {
    var tr = el("tr");
    cells.forEach(function (c) {
      var td = el(header ? "th" : "td");
      if (c instanceof Node) td.appendChild(c); else td.textContent = c === null || c === undefined ? "" : String(c);
      tr.appendChild(td);
    });
    return tr;
  }
  function numCell(text) { var td = el("td", "num", text); return td; }
  function chip(text, colour) { return el("span", "chip " + (colour || ""), text); }
  function button(text, onClick, cls) {
    var b = el("button", cls || "", text); b.type = "button";
    b.addEventListener("click", onClick); return b;
  }
  function input(value, placeholder) {
    var i = document.createElement("input"); i.type = "text";
    i.value = value === null || value === undefined ? "" : String(value);
    if (placeholder) i.placeholder = placeholder;
    return i;
  }

  function flash(msg, level) {
    var box = byId("flash");
    box.textContent = msg || "";
    if (level) box.setAttribute("data-level", level); else box.removeAttribute("data-level");
    box.hidden = !msg;
    if (msg) window.scrollTo({ top: 0, behavior: "smooth" });
  }

  function api(method, path, body) {
    var opts = { method: method, headers: {} };
    if (body !== undefined) { opts.headers["Content-Type"] = "application/json"; opts.body = JSON.stringify(body); }
    return fetch(path, opts).then(function (r) {
      return r.json().then(function (j) {
        if (!r.ok) throw new Error(j && j.error ? j.error : "the tool returned " + r.status);
        return j;
      });
    });
  }
  function fail(e) { flash(e.message, "bad"); }
  function q(params) {
    return "?" + Object.keys(params).map(function (k) {
      return encodeURIComponent(k) + "=" + encodeURIComponent(params[k]);
    }).join("&");
  }
  function profileById(id) {
    var found = null;
    (state.profiles || []).forEach(function (p) { if (p.id === id) found = p; });
    return found;
  }

  /* ---------- tabs ---------- */

  function showTab(name) {
    ["profiles", "candidates", "outcomes"].forEach(function (t) {
      byId("pane-" + t).hidden = t !== name;
    });
    Array.prototype.forEach.call(byId("tabs").querySelectorAll("button"), function (b) {
      b.setAttribute("aria-pressed", b.getAttribute("data-tab") === name ? "true" : "false");
    });
    if (name === "outcomes") drawCalibration();
  }
  Array.prototype.forEach.call(byId("tabs").querySelectorAll("button"), function (b) {
    b.addEventListener("click", function () { showTab(b.getAttribute("data-tab")); });
  });

  /* ---------- state ---------- */

  function loadState() {
    return api("GET", "/api/state").then(function (s) {
      state = s;
      byId("data-file").textContent = s.dataFile;
      byId("rules-file").textContent = s.rulesFile;
      drawProfiles();
      drawBank();
      drawCandidates();
      fillProfileSelects();
    });
  }

  function fillProfileSelects() {
    [["c-profile", null], ["o-profile", null]].forEach(function (pair) {
      var sel = byId(pair[0]);
      var keep = sel.value;
      clear(sel);
      (state.profiles || []).forEach(function (p) {
        var o = el("option", "", p.profession + " (" + p.id + ")");
        o.value = p.id;
        sel.appendChild(o);
      });
      if (keep) sel.value = keep;
    });
  }

  /* ---------- rule profiles ---------- */

  function profileStatus(p) {
    var span = el("span");
    if (!p.complete) span.appendChild(chip("incomplete", "red"));
    else if (p.draft) span.appendChild(chip("draft", "amber"));
    else span.appendChild(chip("confirmed", "green"));
    if (p.shippedRetake) span.appendChild(chip("shipped retake rule not taken — open to review", "amber"));
    return span;
  }

  function drawProfiles() {
    var t = byId("profiles");
    clear(t);
    if (!state.profiles.length) {
      t.appendChild(row(["No rule profiles. Add one per profession you prepare candidates for."]));
      return;
    }
    t.appendChild(row(["Id", "Profession", "Pass mark", "No grade below", "Subjects", "Weights", "Status", ""], true));
    state.profiles.forEach(function (p) {
      var tr = row([p.id, p.profession, p.passMark.value === null ? "—" : p.passMark.value + "%",
        p.floor.value === null ? "—" : p.floor.value + "%", p.subjects.length,
        p.subjects.length ? p.weightTotal + "%" : "—", profileStatus(p),
        button("Edit", function () { editProfile(p.id); })]);
      if (editing === p.id) tr.className = "sel";
      t.appendChild(tr);
    });
  }

  function drawBank() {
    var box = byId("bank");
    clear(box);
    var b = state.bank;
    var head = el("p", "hint");
    head.appendChild(b.size ? chip(b.size + " items loaded", "green") : chip("no items loaded", "amber"));
    head.appendChild(document.createTextNode(" from " + (b.origin || "(no file)")));
    box.appendChild(head);
    if (b.size) {
      var t = el("table", "board");
      t.appendChild(row(["Subject code", "Items in the bank"], true));
      Object.keys(b.bySubject).forEach(function (k) { t.appendChild(row([k, b.bySubject[k]])); });
      var w = el("div", "tablewrap"); w.tabIndex = 0; w.appendChild(t); box.appendChild(w);
    }
    if (b.rejected.length) {
      var ul = el("ul", "findings");
      b.rejected.forEach(function (m) {
        var li = el("li", "warn");
        li.appendChild(el("strong", "", "not loaded"));
        li.appendChild(document.createTextNode(m));
        ul.appendChild(li);
      });
      box.appendChild(ul);
    }
  }

  byId("reload-bank").addEventListener("click", function () {
    api("POST", "/api/bank/reload").then(function () { flash("Question bank reloaded.", "ok"); return loadState(); }).catch(fail);
  });

  var BLANK = {
    id: "", profession: "", board: "", passMark: { value: null, source: "" }, floor: { value: null, source: "" },
    roundTo: -1, rounding: { value: null, source: "" }, confirmed: false, confirmedBy: "", confirmedOn: "",
    subjects: [], notes: "", problems: [], unsourced: [], complete: false, draft: true, weightTotal: 0,
    retake: { mark: { value: null, source: "" }, maxSubjects: { value: null, source: "" }, note: "" }, shippedRetake: null
  };
  var NO_RETAKE = BLANK.retake;

  var subjectRows = [];   // the editor's working copy

  function editProfile(id) {
    var p = id === null ? JSON.parse(JSON.stringify(BLANK)) : profileById(id);
    editing = id;
    byId("profile-editor").hidden = false;
    byId("pe-title").textContent = id === null ? "New rule profile" : "Rule profile: " + p.profession;
    byId("pe-notes").textContent = p.notes || "";
    byId("pe-id").value = p.id;
    byId("pe-id").readOnly = id !== null;
    byId("pe-profession").value = p.profession;
    byId("pe-board").value = p.board;
    byId("pe-roundTo").value = String(p.roundTo);
    byId("pe-pass").value = p.passMark.value === null ? "" : p.passMark.value;
    byId("pe-pass-src").value = p.passMark.source;
    byId("pe-floor").value = p.floor.value === null ? "" : p.floor.value;
    byId("pe-floor-src").value = p.floor.source;
    byId("pe-round-src").value = p.rounding.source;
    byId("pe-note").value = p.notes;
    var rt = p.retake || NO_RETAKE;
    byId("pe-retake").value = rt.mark.value === null ? "" : rt.mark.value;
    byId("pe-retake-src").value = rt.mark.source;
    byId("pe-retake-max").value = rt.maxSubjects.value === null ? "" : rt.maxSubjects.value;
    byId("pe-retake-max-src").value = rt.maxSubjects.source;
    byId("pe-retake-note").value = rt.note;
    drawShippedRetake(p);
    byId("pe-delete").hidden = id === null;
    subjectRows = p.subjects.map(function (s) {
      return { code: s.code, name: s.name, weight: s.weightPercent.value === null ? "" : String(s.weightPercent.value),
        source: s.weightPercent.source, items: String(s.items) };
    });
    drawSubjects();
    drawProfileProblems(p);
    drawConfirmState(p);
    drawProfiles();
  }

  /* A profile saved before this version cannot pick up a rule the tool now ships: say so, never apply it silently. */
  function drawShippedRetake(p) {
    var box = byId("pe-shipped"), sh = p.shippedRetake;
    box.hidden = !sh;
    if (!sh) return;
    var have = p.retake && p.retake.mark.value !== null;
    byId("pe-shipped-text").textContent = (have ? "Your saved retake rule differs from the one this version ships"
      : "Your saved profile has no retake rule, but this version ships one (added 29 December 2026)")
      + ": at least " + sh.mark.value + "% in each retaken subject"
      + (sh.maxSubjects.value === null ? "" : ", at most " + sh.maxSubjects.value + " subjects retaken")
      + ". Source: " + sh.mark.source + " Taking it replaces only the retake rule and clears this profile's"
      + " confirmation, so a person must check the figures again.";
  }

  byId("pe-take-shipped").addEventListener("click", function () {
    if (!editing) return;
    api("POST", "/api/profile/take-shipped-retake" + q({ id: editing })).then(function (s) {
      state = s;
      flash("Shipped retake rule taken. The profile is unconfirmed until someone checks it again.", "ok");
      drawProfiles(); fillProfileSelects(); editProfile(editing);
    }).catch(fail);
  });

  function drawProfileProblems(p) {
    var ul = byId("pe-problems");
    clear(ul);
    (p.problems || []).forEach(function (m) {
      var li = el("li", "bad");
      li.appendChild(el("strong", "", "blocks scoring"));
      li.appendChild(document.createTextNode(m));
      ul.appendChild(li);
    });
    (p.unsourced || []).forEach(function (m) {
      var li = el("li", "warn");
      li.appendChild(el("strong", "", "unverified"));
      li.appendChild(document.createTextNode("The " + m + " names no issuance."));
      ul.appendChild(li);
    });
    if (p.id && !p.problems.length && !p.unsourced.length && p.confirmed) {
      ul.appendChild(el("li", "", "Complete, sourced and confirmed: verdicts under this profile can be released."));
    }
  }

  function drawConfirmState(p) {
    byId("pe-confirm-state").textContent = !p.id ? "Save the profile first."
      : p.confirmed ? "Confirmed by " + p.confirmedBy + " on " + p.confirmedOn
        + ". Verdicts under this profile are released, not drafts."
      : "Not confirmed. Every verdict scored under this profile is stamped DRAFT and cannot be released to a"
        + " candidate. Confirming means a person here has checked each figure above against the issuance named.";
    byId("pe-by").value = p.confirmedBy || "";
    byId("pe-unconfirm").hidden = !p.confirmed;
  }

  function drawSubjects() {
    var t = byId("pe-subjects");
    clear(t);
    t.appendChild(row(["Code", "Name", "Weight %", "Issuance for the weight", "Questions per paper", ""], true));
    if (!subjectRows.length) {
      t.appendChild(row(["No subjects yet — the profile cannot score a paper until the subjects and their weights are entered."]));
    }
    subjectRows.forEach(function (s, i) {
      var code = input(s.code, "e.g. NP1");
      var name = input(s.name, "Subject name");
      var weight = input(s.weight, "0");
      var src = input(s.source, "e.g. Board resolution ...");
      var items = input(s.items, "0");
      [[code, "code"], [name, "name"], [weight, "weight"], [src, "source"], [items, "items"]].forEach(function (pair) {
        pair[0].addEventListener("input", function () { subjectRows[i][pair[1]] = pair[0].value; totalWeights(); });
      });
      t.appendChild(row([code, name, weight, src, items,
        button("Remove", function () { subjectRows.splice(i, 1); drawSubjects(); })]));
    });
    totalWeights();
  }

  function totalWeights() {
    var total = 0, bad = false;
    subjectRows.forEach(function (s) {
      var n = Number(s.weight);
      if (s.weight === "" || isNaN(n)) bad = true; else total += n;
    });
    byId("pe-weight-total").textContent = subjectRows.length
      ? "Entered so far: " + (Math.round(total * 10000) / 10000) + "%" + (bad ? " (a weight is missing)" : "")
      : "";
  }

  byId("pe-add-subject").addEventListener("click", function () {
    subjectRows.push({ code: "", name: "", weight: "", source: "", items: "0" });
    drawSubjects();
  });

  byId("new-profile").addEventListener("click", function () { editProfile(null); });

  function editorBody() {
    var current = editing === null ? BLANK : profileById(editing);
    return {
      id: byId("pe-id").value.trim().toLowerCase(),
      profession: byId("pe-profession").value,
      board: byId("pe-board").value,
      passMark: { value: byId("pe-pass").value.trim(), source: byId("pe-pass-src").value },
      floor: { value: byId("pe-floor").value.trim(), source: byId("pe-floor-src").value },
      roundTo: Number(byId("pe-roundTo").value),
      rounding: { value: null, source: byId("pe-round-src").value },
      confirmed: current.confirmed,
      confirmedBy: current.confirmedBy,
      confirmedOn: current.confirmedOn,
      subjects: subjectRows.map(function (s) {
        return { code: s.code.trim(), name: s.name, weightPercent: { value: s.weight.trim(), source: s.source },
          items: Number(s.items || 0) };
      }),
      notes: byId("pe-note").value,
      retake: {
        mark: { value: byId("pe-retake").value.trim(), source: byId("pe-retake-src").value },
        maxSubjects: { value: byId("pe-retake-max").value.trim(), source: byId("pe-retake-max-src").value },
        note: byId("pe-retake-note").value
      }
    };
  }

  byId("pe-form").addEventListener("submit", function (ev) {
    ev.preventDefault();
    var body = editorBody();
    var wasConfirmed = editing !== null && !!(profileById(editing) || {}).confirmed;
    var req = editing === null ? api("POST", "/api/profile", body)
      : api("PUT", "/api/profile" + q({ id: editing }), body);
    req.then(function (s) {
      state = s;
      editing = body.id;
      flash(wasConfirmed && !(profileById(body.id) || {}).confirmed
        ? "Rule profile saved. A figure changed, so it is no longer confirmed: verdicts under it are DRAFT until someone checks it again."
        : "Rule profile saved.", "ok");
      drawProfiles(); drawBank(); fillProfileSelects();
      editProfile(body.id);
      if (cand) openCandidate(cand.id);
    }).catch(fail);
  });

  byId("pe-delete").addEventListener("click", function () {
    if (!editing || !window.confirm("Delete rule profile " + editing + "? Sittings scored under it will report"
      + " \"no rule profile loaded\" until it is entered again.")) return;
    api("DELETE", "/api/profile" + q({ id: editing })).then(function () {
      editing = null;
      byId("profile-editor").hidden = true;
      flash("Rule profile deleted.", "ok");
      return loadState();
    }).catch(fail);
  });

  byId("pe-confirm").addEventListener("submit", function (ev) {
    ev.preventDefault();
    confirmProfile(true);
  });
  byId("pe-unconfirm").addEventListener("click", function () { confirmProfile(false); });

  function confirmProfile(on) {
    if (!editing) { flash("Save the profile first.", "bad"); return; }
    api("POST", "/api/profile/confirm" + q({ id: editing }), { confirmed: on, by: byId("pe-by").value })
      .then(function (s) {
        state = s;
        flash(on ? "Figures confirmed; verdicts under this profile are no longer drafts."
          : "Confirmation withdrawn; verdicts under this profile are drafts again.", "ok");
        drawProfiles(); fillProfileSelects(); editProfile(editing);
        if (cand) openCandidate(cand.id);
      }).catch(fail);
  }

  /* ---------- candidates ---------- */

  function drawCandidates() {
    var t = byId("candidates");
    clear(t);
    if (!state.candidates.length) {
      t.appendChild(row(["No candidates yet."]));
      return;
    }
    t.appendChild(row(["Id", "Name", "Profession", "Mocks", "Latest", "Readiness index", ""], true));
    state.candidates.forEach(function (c) {
      var latest = c.latest;
      var status = el("span");
      if (!latest) status.appendChild(chip("no mock yet", ""));
      else if (latest.outcome === "CANNOT_SCORE") status.appendChild(chip("cannot be scored", "red"));
      else {
        status.appendChild(chip(latest.outcome === "PASS" ? "would pass" : "would not pass",
          latest.outcome === "PASS" ? "green" : "red"));
        if (latest.draft) status.appendChild(chip("draft", "amber"));
      }
      var open = c.openPaper ? chip("paper " + c.openPaper + " open", "amber") : null;
      var nameCell = el("span");
      nameCell.appendChild(document.createTextNode(c.name));
      if (open) { nameCell.appendChild(document.createTextNode(" ")); nameCell.appendChild(open); }
      var tr = row([c.id, nameCell, c.profileId, c.sittings, status,
        latest && latest.index !== null && latest.index !== undefined ? latest.index : "—",
        button("Open", function () { openCandidate(c.id); })]);
      if (cand && cand.id === c.id) tr.className = "sel";
      t.appendChild(tr);
    });
  }

  byId("candidate-form").addEventListener("submit", function (ev) {
    ev.preventDefault();
    var body = { name: byId("c-name").value, profileId: byId("c-profile").value, notes: byId("c-notes").value };
    api("POST", "/api/candidate", body).then(function (v) {
      byId("c-name").value = ""; byId("c-notes").value = "";
      flash("Candidate added. Their name and scores stay in the local data file.", "ok");
      show(v);
      return loadState();
    }).catch(fail);
  });

  function openCandidate(id) {
    return api("GET", "/api/candidate" + q({ id: id }))
      .then(function (v) { show(v); drawCandidates(); }).catch(fail);
  }

  function show(v) {
    cand = v;
    byId("candidate-panel").hidden = false;
    byId("cand-title").textContent = v.name + " · " + v.id;
    byId("export-csv").href = "/api/report.csv" + q({ candidate: v.id });
    drawCandHead();
    drawRatingFields();
    drawSittings();
    // Keep a paper that was just submitted on screen; clear it when another candidate is opened.
    if (v.openPaper) loadPaper(v.openPaper);
    else if (paper && paper.submitted && paper.candidateId === v.id) drawPaper(paper);
    else drawPaper(null);
    if (!byId("s-date").value) byId("s-date").value = state.today;
  }

  function drawCandHead() {
    var box = byId("cand-head");
    clear(box);
    var p = cand.profile;
    var last = cand.sittings.length ? cand.sittings[cand.sittings.length - 1] : null;
    var outcome = last ? last.verdict.outcome : null;
    box.className = "result-primary " + (outcome === "PASS" ? "verdict-pass"
      : outcome === "FAIL" ? "verdict-fail" : "verdict-none");
    box.appendChild(el("div", "k", p ? p.profession + " · pass mark " + (p.passMark.value === null ? "not entered"
      : p.passMark.value + "%") + (p.floor.value === null ? "" : " · no grade below " + p.floor.value + "%")
      : "No rule profile loaded for \"" + cand.profileId + "\""));
    box.appendChild(el("div", "v", last ? last.verdict.outcomeLabel + " (" + last.label + ")" : "No mock recorded yet"));
    box.appendChild(el("div", "sub", cand.sittings.length + " mock" + (cand.sittings.length === 1 ? "" : "s")
      + " recorded" + (p ? " · " + p.roundingRule : "")));

    var ul = byId("cand-problems");
    clear(ul);
    if (!p) {
      var li = el("li", "bad");
      li.appendChild(el("strong", "", "blocks scoring"));
      li.appendChild(document.createTextNode("No rule profile is loaded for \"" + cand.profileId
        + "\". Nothing can be scored for this candidate until one is entered under Rule profiles."));
      ul.appendChild(li);
      return;
    }
    (p.problems || []).forEach(function (m) {
      var li = el("li", "bad");
      li.appendChild(el("strong", "", "blocks scoring"));
      li.appendChild(document.createTextNode("Rule profile \"" + p.id + "\": " + m + "."));
      ul.appendChild(li);
    });
    if (p.draft && !p.problems.length) {
      var d = el("li", "warn");
      d.appendChild(el("strong", "", "draft only"));
      d.appendChild(document.createTextNode("The figures in rule profile \"" + p.id + "\" are not confirmed,"
        + " so every verdict below is a DRAFT and must not be given to the candidate as a result."));
      ul.appendChild(d);
    }
  }

  function drawRatingFields() {
    var box = byId("rating-fields");
    clear(box);
    var p = cand.profile;
    if (!p || !p.subjects.length) {
      box.appendChild(el("p", "hint", "The rule profile has no subjects, so there is nothing to enter."));
      return;
    }
    p.subjects.forEach(function (s) {
      var f = el("div", "field");
      var id = "rate-" + s.code;
      var lab = el("label", "", s.code + " · " + (s.name || "unnamed"));
      lab.htmlFor = id;
      var hint = el("span", "hint", " weight " + (s.weightPercent.value === null ? "not set"
        : s.weightPercent.value + "%"));
      lab.appendChild(hint);
      var i = document.createElement("input");
      i.type = "text"; i.inputMode = "decimal"; i.id = id; i.placeholder = "rating %";
      f.appendChild(lab); f.appendChild(i);
      box.appendChild(f);
    });
  }

  byId("sitting-form").addEventListener("submit", function (ev) {
    ev.preventDefault();
    var ratings = {};
    (cand.profile ? cand.profile.subjects : []).forEach(function (s) {
      var v = byId("rate-" + s.code).value.trim();
      if (v !== "") ratings[s.code] = v;
    });
    var body = { label: byId("s-label").value || "Mock", takenOn: byId("s-date").value, ratings: ratings,
      retake: byId("s-retake").checked };
    api("POST", "/api/sitting" + q({ candidate: cand.id }), body).then(function (v) {
      flash("Paper scored. The verdict shows the rule and the numbers it came from.", "ok");
      show(v);
      return loadState();
    }).catch(fail);
  });

  byId("delete-candidate").addEventListener("click", function () {
    if (!cand || !window.confirm("Delete " + cand.name + " and every mock result and open paper of theirs?"
      + " This cannot be undone.")) return;
    api("DELETE", "/api/candidate" + q({ id: cand.id })).then(function () {
      cand = null;
      byId("candidate-panel").hidden = true;
      flash("Candidate deleted, with all of their data.", "ok");
      return loadState();
    }).catch(fail);
  });

  /* ---------- a scored sitting ---------- */

  var ACTUALS = [["UNKNOWN", "Not known yet"], ["PASSED", "Passed the PRC examination"],
    ["FAILED", "Did not pass the PRC examination"]];

  function verdictCard(s) {
    var v = s.verdict;
    var card = el("div", "sitcard" + (v.draft ? " draft" : ""));
    var h = el("h4");
    h.appendChild(document.createTextNode((s.label || "Mock") + " · sat " + s.takenOn));
    h.appendChild(chip(v.outcome === "PASS" ? "would pass" : v.outcome === "FAIL" ? "would not pass"
      : "cannot be scored", v.outcome === "PASS" ? "green" : v.outcome === "FAIL" ? "red" : "amber"));
    if (v.draft) h.appendChild(chip("DRAFT — rules unconfirmed", "amber"));
    card.appendChild(h);
    card.appendChild(el("p", "hint", "Recorded by this tool at " + (s.recordedAt || "—")
      + " · source: " + s.source + " · sitting " + s.id));

    if (v.outcome === "CANNOT_SCORE") {
      card.appendChild(findingList(v.findings));
      card.appendChild(actualRow(s));
      card.appendChild(deleteRow(s));
      return card;
    }
    if (v.retake) return retakeCard(card, s, v);

    var head = el("p");
    head.appendChild(el("strong", "", "Weighted general average " + v.weightedAverage));
    head.appendChild(document.createTextNode(v.comparedValue !== v.weightedAverage
      ? " → compared as " + v.comparedValue + " after rounding" : " (compared unrounded)"));
    card.appendChild(head);
    card.appendChild(el("p", "", v.readiness.band));

    var rules = el("ol", "ruleset");
    v.rules.forEach(function (r) { rules.appendChild(el("li", "", r)); });
    card.appendChild(el("p", "hint", "The rules applied, and where each came from:"));
    card.appendChild(rules);

    var t = el("table", "board matrix");
    t.appendChild(row(["Subject", "Rating %", "Weight %", "Points of the average", "Points lost", ""], true));
    v.lines.forEach(function (l) {
      var tr = row([l.code + " · " + (l.name || ""), "", "", "", "",
        l.belowFloor ? chip("below the floor", "red") : ""]);
      tr.replaceChild(numCell(l.rating), tr.children[1]);
      tr.replaceChild(numCell(l.weight), tr.children[2]);
      tr.replaceChild(numCell(l.contribution), tr.children[3]);
      tr.replaceChild(numCell(l.shortfall), tr.children[4]);
      if (l.belowFloor) tr.className = "bad";
      t.appendChild(tr);
    });
    var w = el("div", "tablewrap"); w.tabIndex = 0; w.appendChild(t);
    card.appendChild(el("p", "hint", "Per-subject diagnostics. \"Points lost\" is how much of the general"
      + " average this subject costs: (pass mark − rating) × weight ÷ 100. The biggest number is where the"
      + " revision time goes."));
    card.appendChild(w);

    var r = el("p");
    r.appendChild(el("span", "bigindex", v.readiness.index));
    r.appendChild(document.createTextNode(" readiness index (0–100) — not a pass probability"));
    card.appendChild(r);
    card.appendChild(el("p", "formula", v.readiness.formula));

    if (v.findings.length) card.appendChild(findingList(v.findings));
    card.appendChild(actualRow(s));
    card.appendChild(deleteRow(s));
    return card;
  }

  /* A retake paper: only the retaken subjects, each against the retake pass mark; no average, no index. */
  function retakeCard(card, s, v) {
    card.querySelector("h4").appendChild(chip("retake of deferred subjects", ""));
    card.appendChild(el("p", "", v.band));
    var rules = el("ol", "ruleset");
    v.rules.forEach(function (r) { rules.appendChild(el("li", "", r)); });
    card.appendChild(el("p", "hint", "The rule applied, and where it came from:"));
    card.appendChild(rules);
    var t = el("table", "board matrix");
    t.appendChild(row(["Subject", "Rating %", "Points short of the retake mark", ""], true));
    v.lines.forEach(function (l) {
      var tr = row([l.code + " · " + (l.name || ""), "", "", l.belowFloor ? chip("below the retake mark", "red") : ""]);
      tr.replaceChild(numCell(l.rating), tr.children[1]);
      tr.replaceChild(numCell(l.shortfall), tr.children[2]);
      if (l.belowFloor) tr.className = "bad";
      t.appendChild(tr);
    });
    var w = el("div", "tablewrap"); w.tabIndex = 0; w.appendChild(t);
    card.appendChild(w);
    if (v.findings.length) card.appendChild(findingList(v.findings));
    card.appendChild(actualRow(s));
    card.appendChild(deleteRow(s));
    return card;
  }

  function findingList(findings) {
    var ul = el("ul", "findings");
    findings.forEach(function (f) {
      var li = el("li", f.severity === "BLOCKER" ? "bad" : "warn");
      li.appendChild(el("strong", "", f.severity === "BLOCKER" ? "blocker" : "check"));
      li.appendChild(document.createTextNode(f.message));
      ul.appendChild(li);
    });
    return ul;
  }

  function actualRow(s) {
    var box = el("div", "row");
    var sel = document.createElement("select");
    sel.setAttribute("aria-label", "Real PRC result for sitting " + s.id);
    ACTUALS.forEach(function (a) { var o = el("option", "", a[1]); o.value = a[0]; sel.appendChild(o); });
    sel.value = s.actual;
    var date = document.createElement("input");
    date.type = "date"; date.value = s.actualOn || "";
    date.setAttribute("aria-label", "Date of the PRC result");
    var note = input(s.actualNote, "Note");
    note.setAttribute("aria-label", "Note on the PRC result");
    box.appendChild(el("span", "hint", "Real PRC result:"));
    box.appendChild(sel); box.appendChild(date); box.appendChild(note);
    box.appendChild(button("Save result", function () {
      api("PUT", "/api/sitting" + q({ id: s.id }),
        { actual: sel.value, actualOn: date.value, actualNote: note.value })
        .then(function (v) { flash("Real result recorded.", "ok"); show(v); return loadState(); }).catch(fail);
    }));
    return box;
  }

  function deleteRow(s) {
    var box = el("div", "row");
    box.appendChild(button("Delete this sitting", function () {
      if (!window.confirm("Delete sitting " + s.id + "? A correction is normally a new sitting, so the"
        + " trend stays honest.")) return;
      api("DELETE", "/api/sitting" + q({ id: s.id }))
        .then(function (v) { flash("Sitting deleted.", "ok"); show(v); return loadState(); }).catch(fail);
    }, "danger"));
    return box;
  }

  function drawSittings() {
    var box = byId("sittings");
    clear(box);
    if (!cand.sittings.length) { box.appendChild(el("p", "hint", "No mock results recorded.")); return; }
    cand.sittings.slice().reverse().forEach(function (s) { box.appendChild(verdictCard(s)); });
  }

  /* ---------- a delivered, timed paper ---------- */

  byId("paper-form").addEventListener("submit", function (ev) {
    ev.preventDefault();
    api("POST", "/api/paper" + q({ candidate: cand.id }), { limitMinutes: Number(byId("p-minutes").value) })
      .then(function (v) {
        if (!v.started) {
          drawPaper(null);
          var box = byId("paper");
          box.appendChild(el("p", "hint", "No paper was started:"));
          box.appendChild(findingList(v.findings));
          flash("No paper could be drawn — see below.", "bad");
          return;
        }
        flash("Paper started. It closes on this machine's clock.", "ok");
        drawPaper(v);
        return loadState();
      }).catch(fail);
  });

  function loadPaper(id) {
    api("GET", "/api/paper" + q({ id: id })).then(drawPaper).catch(fail);
  }

  function stopTicker() {
    if (ticker) { window.clearInterval(ticker); ticker = null; }
  }

  function drawPaper(v) {
    paper = v;
    stopTicker();
    var box = byId("paper");
    clear(box);
    if (!v) return;

    if (v.findings && v.findings.length) box.appendChild(findingList(v.findings));
    if (v.drawFindings && v.drawFindings.length) box.appendChild(findingList(v.drawFindings));

    var bar = el("div", "timer");
    var clock = el("span", "clock", "—");
    bar.appendChild(el("span", "hint", v.submitted ? "Paper " + v.id + " closed at " + v.submittedAt
      : "Paper " + v.id + " · " + v.limitMinutes + " minutes · closes at " + v.deadline));
    if (!v.submitted) bar.appendChild(clock);
    bar.appendChild(el("span", "hint", v.answered + " of " + v.count + " answered"
      + (v.lateRefused ? " · " + v.lateRefused + " answer(s) refused after the limit" : "")));
    if (!v.submitted) {
      bar.appendChild(button("Submit paper", function () {
        if (!window.confirm("Submit this paper? Unanswered questions count as wrong.")) return;
        api("POST", "/api/paper/submit" + q({ id: v.id })).then(function (p) {
          flash("Paper submitted and scored.", "ok");
          drawPaper(p);
          return openCandidate(cand.id).then(loadState);
        }).catch(fail);
      }, "btn primary"));
      bar.appendChild(button("Discard paper", function () {
        if (!window.confirm("Discard paper " + v.id + " without scoring it?")) return;
        api("DELETE", "/api/paper" + q({ id: v.id })).then(function () {
          flash("Paper discarded.", "ok");
          drawPaper(null);
          return openCandidate(cand.id);
        }).catch(fail);
      }, "btn ghost danger"));
    }
    box.appendChild(bar);

    if (!v.submitted) {
      var left = v.remainingSeconds;
      var paint = function () {
        var m = Math.floor(left / 60), s = left % 60;
        clock.textContent = m + ":" + (s < 10 ? "0" : "") + s;
        bar.className = "timer" + (left <= 300 ? " low" : "");
        if (left <= 0) { stopTicker(); loadPaper(v.id); return; }
        left -= 1;
      };
      paint();
      ticker = window.setInterval(paint, 1000);
    }

    v.items.forEach(function (it, n) {
      var card = el("div", "qcard");
      card.appendChild(el("div", "subj", "Question " + (n + 1) + " · subject " + it.subject
        + " · from: " + (it.source || "no source recorded")));
      card.appendChild(el("p", "", it.stem));
      it.options.forEach(function (opt, k) {
        var lab = el("label");
        var radio = document.createElement("input");
        radio.type = "radio";
        radio.name = "q-" + it.id;
        radio.value = String(k);
        radio.checked = it.chosen === k;
        radio.disabled = v.submitted;
        radio.addEventListener("change", function () {
          api("POST", "/api/paper/answer" + q({ id: v.id }), { item: it.id, choice: k })
            .then(function (p) { paper = p; byId("paper").querySelector(".timer").children[2].textContent =
              p.answered + " of " + p.count + " answered"; }).catch(function (e) { fail(e); loadPaper(v.id); });
        });
        lab.appendChild(radio);
        var text = el("span", "", opt);
        if (v.submitted && k === it.answer) text.appendChild(chip("correct", "green"));
        if (v.submitted && it.chosen === k && k !== it.answer) text.appendChild(chip("chosen", "red"));
        lab.appendChild(text);
        card.appendChild(lab);
      });
      if (v.submitted && it.rationale) card.appendChild(el("p", "hint", it.rationale));
      box.appendChild(card);
    });

    if (v.submitted && v.result) {
      box.appendChild(el("h4", "", "What the paper scored"));
      box.appendChild(verdictCard(v.result));
    }
  }

  /* ---------- observed outcomes ---------- */

  byId("o-profile").addEventListener("change", drawCalibration);

  function drawCalibration() {
    var box = byId("calibration");
    clear(box);
    var id = byId("o-profile").value;
    if (!id) { box.appendChild(el("p", "hint", "No rule profiles yet.")); return; }
    api("GET", "/api/calibration" + q({ profile: id })).then(function (c) {
      clear(box);
      var warn = el("div", "note warnbox");
      warn.appendChild(el("p", "", c.note));
      box.appendChild(warn);
      var t = el("table", "board matrix");
      t.appendChild(row(["", "Passed the PRC exam", "Did not pass"], true));
      t.appendChild(row(["Mock said would pass", c.mockPassPrcPass, c.mockPassPrcFail]));
      t.appendChild(row(["Mock said would not pass", c.mockFailPrcPass, c.mockFailPrcFail]));
      var w = el("div", "tablewrap"); w.tabIndex = 0; w.appendChild(t);
      box.appendChild(w);
      box.appendChild(el("p", "hint", c.withOutcome + " sitting(s) with a recorded PRC result · "
        + c.awaitingOutcome + " still awaiting one"
        + (c.unscorable ? " · " + c.unscorable + " could not be scored and are left out" : "")));
      box.appendChild(el("p", "hint", "To calibrate a pass probability honestly you would need these pairs in"
        + " quantity — the same mock form, the same rule profile, enough candidates — then a model fitted on"
        + " part of them and checked against the rest, and refitted whenever the mock or the board's rules"
        + " change. This tool does none of that and states no probability."));
    }).catch(function (e) {
      clear(box);
      box.appendChild(findingList([{ severity: "BLOCKER", message: e.message }]));
    });
  }

  /* ---------- go ---------- */

  showTab("profiles");
  loadState().catch(fail);
})();
