// Checks the page's pure logic (between LOGIC-START and LOGIC-END in web/app.html). Run: node tests/logic.test.js
const fs = require("fs"), path = require("path");
const src = fs.readFileSync(path.join(__dirname, "..", "web", "app.html"), "utf8");
const a = src.indexOf("/* =============================================================== LOGIC-START");
const b = src.indexOf("/* =============================================================== LOGIC-END */");
if (a < 0 || b < 0) throw new Error("logic markers not found");
const L = new Function(src.slice(a, b) + "\nreturn L;")();
let pass = 0, fail = 0;
const ok = (c, what) => { if (c) pass++; else { fail++; console.log("FAIL:", what); } };
const near = (x, y, d = 0.5) => Math.abs(x - y) <= d;

// Stamp duty (GOV.UK, from 1 April 2025)
ok(L.stampDuty(250000, true) === 0, "FTB £250k: none");
ok(L.stampDuty(300000, true) === 0, "FTB £300k: none");
ok(L.stampDuty(400000, true) === 5000, "FTB £400k: £5,000");
ok(L.stampDuty(500000, true) === 10000, "FTB £500k: £10,000");
ok(L.stampDuty(500001, true) === L.stampDuty(500001, false), "FTB over £500k: no relief");
ok(L.stampDuty(300000, false) === 5000, "standard £300k: £5,000 (2,500 + 2,500)");
ok(L.stampDuty(510000, false) === 15500, "standard £510k: £15,500");
ok(L.stampDuty(0) === 0 && L.stampDuty(-5) === 0, "no price: none");

// Mortgage payment
ok(near(L.payment(200000, 5, 25), 1169.18, 0.05), "£200k 5% 25y ≈ £1,169.18: " + L.payment(200000, 5, 25));
ok(near(L.payment(120000, 0, 10), 1000, 0.001), "0% rate: straight split");
ok(L.payment(0, 5, 25) === 0, "no loan: nothing");

// Affordability
const m = {depositPct: 5, costs: {legal: 1200, survey: 900, moving: 300}, income1: 40000, income2: 25000, joint: true, rate: 5, term: 30};
const af = L.afford(m, 280000);
ok(af.deposit === 14000 && af.costs === 2400 && af.sdlt === 0 && af.cash === 16400 && af.loan === 266000, "afford £280k basics");
ok(near(af.multiple, 266000 / 65000, 1e-9), "income multiple uses both incomes when joint");
ok(L.afford({...m, joint: false}, 280000).income === 40000, "single income when not joint");
ok(af.lisaOk && !L.afford(m, 460000).lisaOk, "LISA £450k limit");
ok(af.stress > af.monthly, "stress payment is higher");

// Ready-by
const d0 = new Date(2026, 11, 1);
const rb = L.readyBy(10000, 1000, 500, 0, d0);
ok(rb && rb.months === 18 && rb.ym === "2028-06", "9,000 at £500/m: 18 months → June 2028: " + JSON.stringify(rb && {m: rb.months, ym: rb.ym}));
const rbl = L.readyBy(10000, 0, 0, 400, d0);
ok(rbl && rbl.months === 21, "LISA £400/m: bonus only on the first £333.33/m: " + (rbl && rbl.months));
ok(L.readyBy(5000, 6000, 0, 0, d0).months === 0, "already enough: now");
ok(L.readyBy(5000, 0, 0, 0, d0) === null, "saving nothing: never");

// School stage on 31 August
ok(L.school({y: 2020, m: 9}, 2025) === "Reception", "born Sep 2020: Reception from Sep 2025");
ok(L.school({y: 2021, m: 8}, 2025) === "Reception", "born Aug 2021: Reception from Sep 2025");
ok(L.school({y: 2021, m: 9}, 2025) === "Pre-school", "born Sep 2021: not yet");
ok(L.school({y: 2015, m: 3}, 2026) === "Secondary · Year 7", "born Mar 2015: Year 7 in Sep 2026");
ok(L.school({y: 2009, m: 1}, 2026) === "Sixth form / college", "17: sixth form");
ok(L.school({y: 2030, m: 1}, 2026) === "Not born yet", "future child");

// Bedroom standard
const kids = [{y: 2014, sex: "f"}, {y: 2016, sex: "f"}, {y: 2018, sex: "m"}, {y: 2021, sex: "m"}];
ok(L.bedrooms(kids, 0, 2026) === 3, "2026: girls 12+10 share, boys 8+5 share → couple + 2 = 3: " + L.bedrooms(kids, 0, 2026));
ok(L.bedrooms(kids, 1, 2026) === 4, "plus a relative → 4");
ok(L.bedrooms(kids, 0, 2029) === 3, "2029: boys 11+8 share (unpaired teen with same-sex under-10) → 3: " + L.bedrooms(kids, 0, 2029));
ok(L.bedrooms(kids, 0, 2035) === 4, "2035: oldest girl 21 has her own → 4: " + L.bedrooms(kids, 0, 2035));
ok(L.bedrooms([{y: 2016, sex: "f"}, {y: 2018, sex: "m"}], 0, 2026) === 3, "girl 10 and boy 8: teen girl alone, boy alone → 3");
ok(L.bedrooms([{y: 2020, sex: "f"}, {y: 2022, sex: "m"}], 0, 2026) === 2, "two under-10s of any sex share → 2");
const pl = L.plan({kids, relative: true, study: true}, 2027, 20);
ok(pl.length === 20 && pl[0].year === 2027 && pl[0].rooms === pl[0].bedrooms + 1, "plan adds the study");
ok(Math.max(...pl.map(p => p.rooms)) === 7, "7 rooms by 2046 if all four grown-ups stay, plus relative and study: " + Math.max(...pl.map(p => p.rooms)));
ok(Math.max(...pl.map(p => p.roomsIfLeft)) === 5, "5 rooms at the busiest time while children are under 21: " + Math.max(...pl.map(p => p.roomsIfLeft)));
ok(pl.find(p => p.year === 2046).roomsIfLeft === 3, "2046 with everyone grown up and gone: couple + relative + study = 3");

// AHP weights
const eq = L.weights({});
ok(Object.values(eq).every(w => near(w, 1 / 9, 1e-9)), "no answers: equal weights");
const w = L.weights({"price|space": 5, "price|freehold": 3});
ok(w.price > w.freehold && w.freehold > w.space, "answers order the weights");
ok(near(Object.values(w).reduce((s, x) => s + x, 0), 1, 1e-9), "weights add to 1");
ok(L.pairs().length === 36, "9 criteria → 36 pairs");
const bl = L.blend({price: .5}, {price: .1});
ok(near(bl.price, .3, 1e-9), "blend averages");

// Fit
const brief = {bedsMin: 4, bedsTarget: 5, toilets: 2, freeholdOnly: true, maxPrice: 300000};
const good = {x: {price: 240000, beds: 5, toilets: 2, tenure: "freehold"}, flags: [], r: {}};
const lease = {x: {price: 240000, beds: 5, toilets: 2, tenure: "leasehold"}, flags: [], r: {}};
const small = {x: {price: 240000, beds: 3, toilets: 1, tenure: "freehold"}, flags: [], r: {}};
const fg = L.fit(good, brief, eq), fl = L.fit(lease, brief, eq), fs3 = L.fit(small, brief, eq);
ok(fg.score > 70 && !fg.breakers.length, "good home scores well: " + fg.score);
ok(fl.score <= 25 && fl.breakers.length === 1, "leasehold capped at 25 with a breaker: " + fl.score);
ok(fs3.score <= 25 && fs3.breakers.some(x => /bedrooms/.test(x)), "too few bedrooms is a breaker");
ok(L.fit({x: {price: 330000, beds: 5, tenure: "freehold"}, flags: []}, brief, eq).parts.find(p => p.id === "price").s < 0.6, "over budget scores low on price");
ok(L.fit({x: {price: 360000, beds: 5, tenure: "freehold"}, flags: []}, brief, eq).breakers.some(x => /15%/.test(x)), "far over budget is a breaker");
ok(L.fit({x: {tenure: "unknown"}, flags: [{level: "red"}, {level: "red"}]}, brief, eq).parts.find(p => p.id === "condition").s < 0.7, "red flags lower condition");
ok(L.fit({x: {beds: 5, tenure: "freehold"}, r: {schools: 5}}, brief, eq).parts.find(p => p.id === "schools").s === 1, "5 stars = full marks");

// Repeating jobs and reminders
ok(L.nextDue("2026-12-03", "w") === "2026-12-10", "weekly");
ok(L.nextDue("2026-12-31", "m") === "2027-01-28", "monthly from the 31st lands on the 28th");
ok(L.nextDue("2026-11-15", "q") === "2027-02-15", "every 3 months");
ok(L.nextDue("2026-11-15", "") === null, "one-off");
const items = L.reminderItems([{title: "A", due: "2026-12-01"}, {title: "B", due: "2026-12-05", done: true}, {title: "C"}], [{viewing: "2026-12-10", x: {title: "Oak St"}}]);
ok(items.length === 2 && items[0].k === "task" && items[1].from === "2026-12-08" && items[1].until === "2026-12-10", "reminder items: open dated jobs + viewing 2 days ahead");
ok(L.daysBetween("2026-12-01", "2026-12-03") === 2, "days between");

// Reading Claude's answer and shared text
ok(L.json('Here you go:\n```json\n{"a":1,"b":{"c":2}}\n```')?.b?.c === 2, "JSON in a fence");
ok(L.json("no json") === null && L.json("{broken") === null, "junk → null");
ok(L.urlIn("Check out this property on Rightmove! https://www.rightmove.co.uk/properties/123456#/?channel=RES_BUY.") === "https://www.rightmove.co.uk/properties/123456#/?channel=RES_BUY", "URL pulled out, trailing dot dropped");
ok(L.onlyLink("Check out this property on Rightmove! https://www.rightmove.co.uk/properties/123"), "a bare shared link is spotted");
ok(!L.onlyLink("4 bed semi-detached house for sale. Freehold. Two bathrooms, garden, driveway, close to schools. https://x.co"), "a description with a link is not 'only a link'");
ok(L.MATERIAL.length === 20 && L.MATERIAL.filter(x => x[0] === "A").length === 3, "material information parts");
ok(L.money(1234.5) === "£1,235" && L.moneyK(162000) === "£162k" && L.num("£1,250") === 1250 && L.num("") === null, "formatting");

// Golden Nest's figures (app 1.1)
const typed = {saved: 6000, monthly: 400, lisaMonthly: 200, car: 250, other: 0, depositPct: 5, rate: 5, term: 30, costs: {legal: 1200}};
const NEST = {kind: "golden-nest", home: {have: 1250.5, price: 150000}, plan: {lisa: 100, savings: 50}, lisa: {value: 1000, bonusToCome: 250.5}, savings: {house: 0}, cards: {monthly: 150.456}, car: {monthly: 300.25}};
const lm = L.linkMoney(typed, NEST);
ok(lm.saved === 1250.5 && lm.monthly === 50 && lm.lisaMonthly === 100 && lm.car === 300.25 && lm.other === 150.46 && lm.fromNest, "Golden Nest's figures replace the typed savings, saving, car and card payments: " + JSON.stringify(lm));
ok(lm.depositPct === 5 && lm.rate === 5 && lm.costs.legal === 1200, "deposit %, rate and costs stay as typed");
ok(typed.saved === 6000 && !typed.fromNest, "the typed figures aren't changed");
ok(L.linkMoney({...typed, linked: false}, NEST).saved === 6000, "switched off: typed figures used");
ok(L.linkMoney(typed, null) === typed, "no Golden Nest: typed figures used");
ok(L.linkMoney(typed, {lisa: {value: 100, bonusToCome: 25}, savings: {house: 50}}).saved === 175, "no home goal there: LISA with bonus plus house savings");
ok(L.linkMoney(typed, {plan: {lisa: "x"}}).lisaMonthly === 200, "a broken figure is ignored");
ok(L.ago(Date.parse("2026-12-03T08:00:00Z"), Date.parse("2026-12-03T09:00:00Z")) === "1 hour ago" && L.ago(1000, 1000 + 60000) === "just now" && L.ago(0) === "", "how long ago");

// Find homes (1.2): links that open the portals' own searches, filled in from the brief
ok(L.outcode(" m43 ") === "M43" && L.outcode("sk14") === "SK14" && L.outcode("EC1A") === "EC1A", "postcode districts tidied");
ok(L.outcode("M43 7TU") === null && L.outcode("Denton") === null && L.outcode("") === null && L.outcode('<b>') === null, "anything else refused");
const sl = L.searchLinks("m43", 4, 450000);
ok(sl.rm === "https://www.rightmove.co.uk/property-for-sale/M43/houses.html?minBedrooms=4&maxPrice=450000&sortType=6&dontShow=retirement%2CsharedOwnership", "Rightmove link: " + sl.rm);
ok(sl.zp === "https://www.zoopla.co.uk/for-sale/houses/m43/?beds_min=4&price_max=450000", "Zoopla link: " + sl.zp);
ok(sl.otm === "https://www.onthemarket.com/for-sale/property/m43/?min-bedrooms=4&max-price=450000", "OnTheMarket link: " + sl.otm);
ok(!/maxPrice|price_max|max-price/.test(Object.values(L.searchLinks("M32", 5, 0)).join(" ")), "no top price: left out of every link");
ok(L.searchLinks("M32", "99", "£450,000").rm.includes("minBedrooms=10&maxPrice=450000"), "bedrooms capped, typed price read");
ok(L.searchLinks("not a code", 4, 1) === null, "bad district: no links");
ok(Object.values(sl).every(u => u.startsWith("https://")), "all https");
const ac = L.alertCount([{code: "M43"}, {code: "M32"}], {M43: {rm: "2026-12-10", zp: "2026-12-10"}, M99: {rm: "x"}});
ok(ac.total === 6 && ac.done === 2, "alerts counted per area and portal: " + JSON.stringify(ac));
ok(L.alertCount([], {}).total === 0 && L.alertCount(null, null).done === 0, "no areas: nothing to count");


// Forever Home's own check of a document (the second check, beside Safe Keeping's)
{
  const T = "2026-12-12";
  ok(L.fhCheck({kind: "payslip", pay: {payDate: "2026-11-28"}}, T, "now").ok === true, "a payslip from last month is recent enough now");
  const late = L.fhCheck({kind: "payslip", pay: {payDate: "2026-11-28"}}, T, "2027-02-01");
  ok(late.ok === false && /will be 65 days old by 1 Feb 2027/.test(late.title), "the same payslip is too old by the time the pack is needed (in 7 weeks)");
  const far = L.fhCheck({kind: "payslip", pay: {payDate: "2026-11-28"}}, T, "2028-06-01");
  ok(far.ok === true && /today/.test(far.title) && /nearer 1 Jun 2028/.test(far.why[0]), "with the pack years away: fine today, newer ones needed nearer the time");
  ok(L.fhCheck({kind: "statement", to: "2026-09-30"}, T, "").ok === false && L.fhCheck({kind: "statement", to: "2026-11-30"}, T, "").ok === true, "statements: the last month");
  ok(L.fhCheck({kind: "savings", to: "2026-10-01"}, T, "").ok === true, "a savings statement from the last 3 months shows the deposit");
  ok(L.fhCheck({kind: "passport", expires: "2027-01-31"}, T, "").ok === false && L.fhCheck({kind: "passport", expires: "2030-01-01"}, T, "2027-06-01").ok === true, "ID must stay in date until you complete");
  ok(L.fhCheck({kind: "passport"}, T, "").ok === null, "ID with no expiry read: no verdict");
  ok(L.fhCheck({kind: "aip", expires: "2027-01-10"}, T, "now").ok === true && L.fhCheck({kind: "aip", expires: "2026-12-01"}, T, "now").ok === false, "an agreement in principle must be in date");
  ok(L.fhCheck({kind: "p60"}, T, "").ok === null && L.fhCheck({kind: "evisa"}, T, "").ok === null && L.fhCheck(null, T, "").ok === null, "kinds it doesn't judge get no verdict");
  ok(L.fhCheck({kind: "payslip"}, T, "").ok === false, "a payslip with no date read can't pass");
}

// every job says how (1.5): guides by key or by an older job's title; Claude's steps for his own jobs are plain and short
{
  ok(L.guideFor({title: "Set up Rightmove, Zoopla and OnTheMarket alerts for your areas"}).key === "alerts", "an older alerts job (no key) gets its guide from its title");
  ok(L.guideFor({title: "Check your credit file (Experian, Equifax, TransUnion)"}).key === "credit" && L.guideFor({title: "Book a mortgage broker for an agreement in principle"}).key === "broker", "older jobs match by title");
  ok(L.guideFor({title: "Pay into your LISA this month"}).key === "lisa" && L.guideFor({title: "Save this month's home money"}).key === "save" && L.guideFor({title: "No BNPL and no new credit before the mortgage"}).key === "nocredit", "every starter job has a guide");
  ok(L.guideFor({title: "Phone the agent", guide: "broker"}).key === "broker" && L.guideFor({title: "Ask the broker about my security job"}).key === "broker", "a guide key wins; a job about the broker gets the broker guide");
  ok(L.guideFor({title: "Register to vote at our address"}) === null && L.guideFor({title: "Alert the neighbours"}) === null, "his own jobs get no guess (Claude can write steps)");
  ok(Object.values(L.GUIDES).every(g => g.steps.length >= 3 && g.why && g.done && (g.links || []).every(([, u]) => /^https:\/\//.test(u))), "each guide has why, 3+ steps, when it's done, and https links only");
  const h = L.cleanHow({why: "x", steps: ["a", " ", "b".repeat(400), 5, "c", "d", "e", "f", "g", "h", "i"], where: "GOV.UK"});
  ok(h.steps.length === 8 && h.steps[1].length === 300 && h.where === "GOV.UK" && L.cleanHow({steps: []}) === null && L.cleanHow(null) === null, "Claude's steps: up to 8, trimmed, none means none");
}

// a document already does a job (1.6)
{
  const T = "2026-12-13", credit = {title: "Check your credit file (Experian, Equifax, TransUnion)", every: "q", due: "2027-03-08"};
  const ev = L.jobEvidence(credit, [{kind: "creditreport", title: "Experian report", date: "2026-12-05", where: "Safe Keeping"}], T);
  ok(ev && ev.until === "2027-03-06" && ev.doc.where === "Safe Keeping", "a credit report from 5 Dec does the credit job until 6 Mar");
  ok(L.jobEvidence(credit, [{kind: "creditreport", date: "2026-08-01"}], T) === null, "a report over 3 months old doesn't");
  ok(L.jobEvidence(credit, [{kind: "creditreport", date: "2026-10-01"}, {kind: "creditreport", date: "2026-12-01"}], T).doc.date === "2026-12-01", "the newest report counts");
  ok(L.jobEvidence(credit, [{kind: "payslip", date: "2026-12-05"}], T) === null && L.jobEvidence({title: "Save this month's home money"}, [{kind: "creditreport", date: "2026-12-05"}], T) === null, "only the right document does the right job");
  const b = {title: "Book a mortgage broker for an agreement in principle", every: ""};
  ok(L.jobEvidence(b, [{kind: "aip", date: "2026-12-01", expires: "2027-02-28"}], T).until === "2027-02-28" && L.jobEvidence(b, [{kind: "aip", date: "2026-08-01", expires: "2026-11-01"}], T) === null, "an agreement in principle does the broker job while it's in date");
  ok(L.jobEvidence(credit, [{kind: "creditreport", date: "2027-01-05"}], T) === null, "a date in the future doesn't count");
  ok(L.verAtLeast("1.3.0", "1.3.0") && L.verAtLeast("1.10.0", "1.4.0") && !L.verAtLeast("1.1.1", "1.3.0") && !L.verAtLeast("", "1.3.0") && L.verAtLeast("1.5.0 (7)", "1.5.0"), "version checks");
}
// broker questions (1.7): questions fit his situation, his LISA date is filled in, progress and plain text
{
  const ids = L.BROKER_QS.map(q => q.id);
  ok(new Set(ids).size === ids.length && L.BROKER_QS.every(q => q.q && q.why && q.good && q.s && L.BROKER_GROUPS.some(([g]) => g === q.g)), "every broker question has a short label, why, a good answer and a group; ids unique");
  ok(L.BROKER_QS.every(q => !q.when || L.BROKER_ABOUT.some(([k]) => k === q.when)), "situation questions use known situations");
  const none = L.brokerQs({}, false), his = L.brokerQs({alone: true, gift: true, lisa: true, car: true, kids: true, moveon: true}, false, "2027-03-14");
  ok(!none.some(q => q.when) && his.some(q => q.id === "gift") && his.some(q => q.id === "move") && !his.some(q => q.id === "second"), "only the questions for his situation");
  const lisa = his.find(q => q.id === "lisa").q;
  ok(lisa.includes("that I can only use from 14 March 2027") && !lisa.includes("{"), "his LISA date is written into the question");
  ok(!L.brokerQs({lisa: true}, false, "").find(q => q.id === "lisa").q.includes("{") && L.BROKER_QS.find(q => q.id === "lisa").q.includes("{lisaFrom}"), "no date: no placeholder left, and the bank is unchanged");
  const quick = L.brokerQs({alone: true, gift: true, lisa: true, car: true}, true, "");
  ok(quick.every(q => q.key) && quick.length >= 10 && quick.length < his.length, "key questions for a short call: " + quick.length);
  const p = L.brokerProgress({ans: {reg: "Yes, 123456", fee: "  ", gift: "x"}, mark: {fee: "check", market: "good"}}, his);
  ok(p.asked === 4 && p.good === 1 && p.check === 1 && p.total === his.length, "progress counts notes and marks");
  const t = L.brokerText(quick, "Ade");
  ok(t.startsWith("Questions for Ade") && t.includes("ABOUT THE BROKER") && t.includes("1. Are you regulated") && t.includes("soft or a hard search") && !t.includes("{"), "copy text is numbered by group");
  const e = L.cleanExplain({meaning: "It means x", check: ["a", "", 3, "b".repeat(500)], ask: ["q1", "q2", "q3", "q4", "q5"]});
  ok(e.meaning === "It means x" && e.check.length === 3 && e.check[2].length === 240 && e.ask.length === 4 && L.cleanExplain({}) === null && L.cleanExplain(null) === null, "Claude's explanation: short, plain, none means none");
  ok(L.longDate("2027-03-14") === "14 March 2027" && L.longDate("bad") === "", "long dates");
}
// Find homes in Blackburn and Accrington (1.7.1)
{
  const l = L.searchLinks("bb2", 3, 170000);
  ok(l && l.rm === "https://www.rightmove.co.uk/property-for-sale/BB2/houses.html?minBedrooms=3&maxPrice=170000&sortType=6&dontShow=retirement%2CsharedOwnership" && l.zp.includes("/for-sale/houses/bb2/?beds_min=3&price_max=170000") && L.outcode("BB5") === "BB5", "BB2 and BB5 searches");
}
console.log(`logic: ${pass} passed, ${fail} failed`);
process.exit(fail ? 1 : 0);
