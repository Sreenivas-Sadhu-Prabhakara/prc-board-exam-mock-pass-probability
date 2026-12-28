# PRC Board-Exam Mock & Readiness Platform

A free, local tool for PRC licensure review centres. It scores mock papers the way a licensure
examination is actually passed — a **weighted general average across subjects** and a
**no-grade-below floor** — gives **per-subject diagnostics**, and delivers **timed papers**
from the centre's own question bank.

Part of [Open MSME](https://sreenivas-sadhu-prabhakara.github.io/openmsme/) — open-source tools for
micro and small businesses in India and the Philippines.
Explainer: <https://sreenivas-sadhu-prabhakara.github.io/prc-board-exam-mock-pass-probability/>

## There is no pass probability in this tool

The catalog entry this tool was built from asked for a "calibrated pass-probability". **That word
cannot be honoured honestly here, so it has not been.** Calibration means a number checked against
real outcomes, and this tool ships with no PRC outcomes to check against. Any percentage it printed
would be arithmetic wearing the costume of a statistic, and a candidate might change what they
revise — or whether they sit at all — because of it.

What it gives instead is a **readiness index**: plain arithmetic on the mock ratings you entered,
printed with its whole formula, labelled on screen as *not a probability and not calibrated*.

```
base      = min(100, weighted average / pass mark x 100)
floorGap  = sum over subjects rated below the floor of (floor - rating) x weight / 100
index     = base - floorGap, clamped to 0..100, to one decimal place
```

**What a real calibration would require** — and only your centre can build it:

1. **Paired data**: for each candidate, the mock result and the PRC outcome that followed it. The
   tool records both; that is what the "real PRC result" field on every sitting is for.
2. **Enough pairs**, from the same mock form and the same rule profile. The tool says the counts are
   far too few below thirty, and still refuses to publish a probability above thirty.
3. **A model fitted on part of the data and validated on the rest** — held-out candidates, a
   reliability curve, a Brier score — not a curve fitted to everything and admired.
4. **Re-fitting** whenever the mock form, the board's rules or the examination changes.

Until that exists the tool shows plain counts: how many candidates its mock said would pass and then
passed, and the three other cells of that table.

## What it does

- **Holds one rule profile per profession** — pass mark, no-grade-below floor, subjects and weights,
  rounding — with **the issuance each number came from** beside it, in one file.
- **Blocks structurally on unverified figures.** A profile with any unsourced figure, or that nobody
  has confirmed, stamps every verdict **DRAFT** and refuses to release it to a candidate.
- **Scores under the real rule.** Weighted general average in exact decimal arithmetic, then the
  floor check. A paper that clears the average and fails the floor would not pass, and the verdict
  names the subject and the shortfall. Where the profile holds a **retake rule** (seeded for nursing
  and criminology), the verdict also gives the next step: retake only that subject, and the mark
  needed in it.
- **Scores a retake of deferred subjects.** Tick *Retake of deferred subjects only* and rate just the
  subjects being retaken; each is judged against the profile's retake pass mark (75% nursing, 80%
  criminology as seeded), with no average and no readiness index. The CSV export marks these rows
  `retake` in its last column, `paper`.
- **Shows the rule and the numbers behind every verdict** — the rules applied with their citations,
  and per subject the rating, weight, points contributed and **points lost**
  ((pass mark − rating) × weight ÷ 100), which is where revision time is worth most.
- **Refuses rather than guesses.** No profile loaded, an incomplete profile, a subject with no
  rating, weights that do not add to 100 — each comes back as *cannot be scored*, naming what is
  missing. None of them can read as a pass.
- **Delivers timed papers** drawn subject by subject from the centre's own question bank, closed on
  the server's clock, refusing answers after the limit, counting unanswered questions as wrong.
- **Records the real PRC outcome** against a sitting, and reports the observed counts.

## Who it's for

PRC licensure review centres preparing candidates for nursing, engineering, accountancy, teaching,
criminology and other regulated professions in the Philippines — typically one or two staff with a
spreadsheet of mock scores and no way to tell a candidate what the board would have done with them.

## The named rules it implements

| Rule | How it is applied | Source |
| --- | --- | --- |
| Weighted general average | Σ (rating × weight) ÷ 100 over every subject, 4 decimal places, half-up; weights must total 100% | The profile's weights and the issuance you name for each |
| No grade below | Any subject under the floor means the paper would not pass, whatever the average; the subject is named. The tool says what follows only where the profile holds a retake rule; otherwise it says it records none | The profile's floor and its source |
| Retake of deferred subjects | With the average met and subjects below the floor: retake only those subjects, needing the profile's retake mark in each; more than the profile's limit below the floor fails the whole examination. A retake paper is scored against the retake mark alone | Nursing: **RA 9173 s. 15**, 75% in each repeated subject ([text](https://lawphil.net/statutes/repacts/ra2002/ra_9173_2002.html), read 29 Dec 2026). Criminology: **RA 11131 s. 17**, result deferred, one retake within two years, 80% needed, else all subjects are retaken; three or more failed subjects fail the whole examination ([text](https://lawphil.net/statutes/repacts/ra2018/ra_11131_2018.html), read 29 Dec 2026). RA 11131 does not define a failed subject: the seed reads it as below the 60% floor (limit 2), which is this tool's reading |
| Rounding before comparison | Rounded to the profile's places, half-up, before the comparison; default **no rounding** (strictest), both figures shown | **This tool's parameter, not a PRC rule** — no issuance it can cite states PRC's rounding practice, so it is shown as unverified until you can cite one |

### What is seeded, and what is deliberately not

The rule file (`src/main/resources/data/rule-profiles.json`, copied to `./prc-rule-profiles.json` on
first run) names five professions and fills in **almost nothing**. An authoritative-looking wrong
weight is far worse than an empty field someone must fill.

| Profile | Seeded | Attributed to |
| --- | --- | --- |
| `nursing` | General average 75%, no rating below 60%; retake rule: 75% in each repeated subject | **Republic Act No. 9173**, the Philippine Nursing Act of 2002 — transcribed from that Act; confirm against the published text and any later amendment |
| `criminology` | General average 75%, no grade below 60%; retake rule: 80% in the retaken subject, at most 2 subjects, deferral conditions | **Republic Act No. 11131**, the Philippine Criminology Profession Act of 2018 — transcribed from that Act; confirm against the published text |
| `cpa`, `let`, `civil-engineering` | Nothing but the profession's name | No citable source held by this tool — enter them from the board's own issuance |
| **Subject weights, every profession** | **Nothing, anywhere** | Take each from the board's issuance or your candidates' PRC rating slips, and name that source. `SeedProfilesTest` fails the build if a weighting is ever seeded. |

Nothing shipped is pre-confirmed and no shipped profile can score a paper.

**If you ran an earlier version**, your `./prc-rule-profiles.json` was copied before the retake rule
existed, so your nursing and criminology profiles have none and their verdicts say "records no rule
for what follows". The tool does not change your file by itself: the profile list marks each such
profile, and its editor offers **Take the shipped retake rule**. That replaces only the retake rule
and clears the profile's confirmation, so someone checks the new figures before release. No PRC resolution number,
no passing percentage beyond the two Republic Acts above, and no examination date appears anywhere
in this tool, because it cannot attribute them.

### The question bank

**This tool ships no board questions and never will.** A board-format bank must be the centre's own
content: a plausible-looking invented PRC question is worse than no question, because a candidate
would revise from it. Import your own file with `-bank`; the interface reports how many items loaded
per subject and lists every item refused, with the reason. The shipped example
(`src/main/resources/data/question-bank.example.json`) holds two questions about the file format
itself, so it cannot be mistaken for exam content. Format:

```json
{ "items": [ { "id": "NP1-001", "subject": "NP1", "stem": "...",
               "options": ["...", "..."], "answer": 0,
               "source": "your item writer / textbook reference",
               "rationale": "shown after submission" } ] }
```

`subject` must match a subject code in the rule profile, or the item is loaded but never drawn.

## Install and run

Java 21+ and Maven. No runtime dependencies — the JDK's built-in `com.sun.net.httpserver` only;
JUnit 5 is test scope.

```sh
mvn -q package
java -jar target/prc-board-exam-mock-pass-probability.jar
# options
java -jar target/prc-board-exam-mock-pass-probability.jar \
  -addr 127.0.0.1:8276 -data ~/review-centre.json \
  -rules ~/prc-rule-profiles.json -bank ~/our-question-bank.json
# tests
mvn -q test
```

Open <http://127.0.0.1:8080/>.

| Flag | Default | Meaning |
| --- | --- | --- |
| `-addr` | `127.0.0.1:8080` | Address to listen on (loopback only by default). |
| `-data` | `./prc-board-exam-mock-pass-probability-data.json` | Candidates, sittings and open papers. **Personal data.** |
| `-rules` | `./prc-rule-profiles.json` | The rule profiles. Written from the shipped seed on first run; edit it here or in the interface. |
| `-bank` | `./prc-question-bank.json` | Your question bank. Read only; the tool never writes to it. |

Layout: `src/main/java/openmsme/prc/domain` (pure rules, no I/O) ·
`src/main/java/openmsme/prc/app` (JSON, file stores, HTTP server) ·
`src/main/resources/web` (UI) · `src/main/resources/data` (the shipped rule seed and bank example) ·
`docs/` (GitHub Pages explainer).

## Personal data: who can read it

Candidate names, mock ratings and recorded PRC outcomes are personal data. They live in **one JSON
file on the machine the tool runs on**, at the `-data` path, written atomically with owner-only
permissions (`rw-------`).

**Who can read that file:** the operating-system user who runs the tool, anyone with administrator
or physical access to that machine, and anyone who can read its backups. Nobody else — there is no
account, no server, no sharing, no sync, and **no outbound network call of any kind** (no telemetry,
no update check, no third-party script or font).

No candidate name or id appears in a log line or in an exported filename: a results export is
`prc-mock-readiness-<date>.csv`, with the names inside it. Deleting a candidate removes every sitting
and open paper of theirs, so a request to be removed can be honoured. Back up by copying the file —
and treat the copy as the personal data it is.

## Scope and accuracy

- **Not PRC**, not affiliated with it, and not a guarantee of anything. It does not register anyone
  for an examination, does not publish or verify results, does not make any candidate eligible,
  certified or licensed, and **does not predict an examination outcome**.
- The pass rules it applies are the ones *you* entered, from the issuances *you* named. PRC rules
  differ by profession and change. Check yours against the current rules before relying on a verdict
  and re-confirm the profile when they change; the tool cannot tell you a rule is out of date.
- The readiness index is this tool's own arithmetic, shown in full, **not calibrated against any
  pass rate**. Do not present it to a candidate as a chance of passing.
- It writes no questions, teaches nothing, schedules nothing, bills nothing. It knows only what you
  typed in: a rating entered wrongly stays wrong.

## Licence

MIT — see [LICENSE](LICENSE).
