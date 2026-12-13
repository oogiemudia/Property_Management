"""Forever Home 1.6: a job a document already does isn't asked again; the linked apps say plainly whether they work.
The phone is mocked as in his real set-up on 13 Dec 2026 (Forever Home app old or new; Safe Keeping holding a credit report).
Run: python3 tests/evidence_check.py [shots_dir]"""
import json, sys, os, datetime
from playwright.sync_api import sync_playwright
HERE = os.path.dirname(os.path.abspath(__file__))
PAGE = "file://" + os.path.join(HERE, "..", "web", "app.html")
SHOTS = sys.argv[1] if len(sys.argv) > 1 else "/tmp/fh-evidence-shots"
os.makedirs(SHOTS, exist_ok=True)
today = datetime.date.today()
d = lambda n: (today + datetime.timedelta(days=n)).isoformat()
TASKS = [{"id": "t1", "title": "Check your credit file (Experian, Equifax, TransUnion)", "every": "q", "due": d(85)},
         {"id": "t2", "title": "Book a mortgage broker for an agreement in principle", "every": "", "due": d(53)},
         {"id": "t3", "title": "Save this month's home money", "every": "m", "due": d(-6)}]
SAFE = {"ok": True, "peer": "Safe Keeping", "data": {"kind": "safe-keeping", "v": 3, "app": "1.5.0", "page": "1.6.1+2026-12-13", "docs": 9, "at": 0,
  "pack": {"ready": 4, "total": 6, "missing": []}, "verify": [
    {"ref": "c1", "kind": "creditreport", "title": "Experian credit report", "issuer": "Experian", "date": d(-8), "findings": [{"level": "green", "text": "No missed payments in the last 6 years"}, {"level": "amber", "text": "An old address is still linked to you"}]},
    {"ref": "p1", "kind": "payslip", "title": "Payslip", "date": d(-12), "pay": {"payDate": d(-12), "net": 1500}}]}}
def mock(version, safe, nest_app="1.3.1"):
    return """
window.__ev=[]; window.__outbox=[]; window.__rem=null; window.__asked=[];
window.__mirror0 = %s;

window.HomeApp={platform:()=>"android 14 (API 34)",version:()=>"%s",versionCode:()=>5,poll:()=>{const a=JSON.stringify(window.__ev);window.__ev=[];return a;},
 loadMirror:()=>JSON.stringify(window.__mirror0),saveMirror:j=>{window.__mirror=j;return true;},peekOutbox:()=>"[]",outboxPush:j=>{window.__outbox.push(JSON.parse(j));return true;},ackOutbox:()=>true,
 setReminders:j=>{window.__rem=JSON.parse(j);},notificationsAllowed:()=>true,updateCheck:()=>{window.__checked=1;return true;},
 updateState:()=>JSON.stringify({version:"%s",code:5,status:"Up to date",allowed:true}),log:()=>"",claudeBarShown:()=>false,offlineVersion:()=>"",copy:()=>true,finish:()=>{},openUrl:()=>true,
 linkGet:()=>JSON.stringify({ok:true,data:{kind:"golden-nest",app:"%s",page:"1.12.0",home:{},readiness:{done:1,total:2}}}),linkPut:()=>true,linkPeerVersion:()=>"%s",linkOpen:()=>true
 %s};
window.__docs = {"fh/tasks": {list: %s}}; window.__sets = [];
const __subs = {};
const __snap = p => ({exists: !!window.__docs[p], data: () => JSON.parse(JSON.stringify(window.__docs[p]))});
const __db = {doc: p => ({onSnapshot: (cb, fail) => { (__subs[p] = __subs[p] || []).push(cb); setTimeout(() => cb(__snap(p)), 10); return () => {}; },
    set: async d => { window.__docs[p] = JSON.parse(JSON.stringify(d)); window.__sets.push({path: p, data: d}); (__subs[p] || []).forEach(cb => setTimeout(() => cb(__snap(p)), 0)); }, delete: async () => { delete window.__docs[p]; }}),
  collection: c => ({onSnapshot: (cb) => { setTimeout(() => cb({docs: []}), 10); return () => {}; }})};
window.claude = {use: async n => n === 'db' ? __db : n === 'sample' ? Object.assign(async (p, o) => { window.__asked.push(p); return {text: JSON.stringify(window.__reading)}; }, {limits: async () => ({images: {maxCount: 4}})}) : null};
""" % (json.dumps({"state": None, "tasks": TASKS, "homes": [], "at": 1}), version, version, nest_app, nest_app,
       (",linkGetFrom:k=>JSON.stringify(window.__sk),linkOpenApp:k=>{window.__opened=k;return true;},skOutBegin:j=>JSON.parse(j).id,skOutPart:()=>true,skOutEnd:()=>true,skOutList:()=>'[]'" if safe else ""), json.dumps(TASKS))
results = []
def ok(name, cond, detail=""):
    results.append(bool(cond)); print(("PASS " if cond else "FAIL ") + name + (("  — " + str(detail)[:260]) if detail else ""))
with sync_playwright() as p:
    b = p.chromium.launch()
    # 1. as his phone may be now: Forever Home's app too old to link (1.1.1), Golden Nest 1.3.1
    ctx = b.new_context(viewport={"width": 393, "height": 852}, device_scale_factor=2)
    pg = ctx.new_page(); pg.add_init_script(mock("1.1.1", False)); errors = []
    pg.on("pageerror", lambda e: errors.append(str(e)))
    pg.goto(PAGE + "#tasks"); pg.wait_for_timeout(2600)
    h = pg.inner_text("#appsHealth") if pg.locator("#appsHealth").count() else ""
    ok("A1 an old Forever Home app is named, with what it needs", "Phone app 1.1.1" in h and "needs 1.3.0" in h and "Check for the update" in h, h.replace("\n", " "))
    ok("A2 Golden Nest 1.3.1 is named, with where to update it", "phone app 1.3.1" in h and "More › Updates" in h)
    pg.locator("#appsHealth").screenshot(path=SHOTS + "/linked-apps-old-phone-app.png")
    pg.click("[data-health=checkupd]"); pg.wait_for_timeout(200)
    ok("A3 Check for the update asks the app to look now", pg.evaluate("window.__checked") == 1)
    ok("A4 without the link the credit job still shows as a job (nothing to go on)", pg.locator(".card.job", has_text="credit file").count() == 1 and "Done by your documents" not in pg.inner_text("#main"))
    ok("A5 no page errors", not errors, errors)
    ctx.close()
    # 2. updated phone apps; Safe Keeping holds his credit report
    ctx = b.new_context(viewport={"width": 393, "height": 852}, device_scale_factor=2)
    pg = ctx.new_page(); pg.add_init_script(mock("1.3.0", True, "1.4.0") + "window.__sk=%s; window.__sk.data.at=Date.now();" % json.dumps(SAFE)); errors = []
    pg.on("pageerror", lambda e: errors.append(str(e)))
    pg.goto(PAGE + "#tasks"); pg.wait_for_timeout(2800)
    main = pg.inner_text("#main")
    ok("B1 the linked apps all work: nothing to sort shows on Jobs", pg.locator("#appsHealth").count() == 0, main[:200])
    cov = pg.locator(".card.job", has_text="credit file")
    ct = cov.inner_text()
    ok("B2 the credit job is done by the report in Safe Keeping, with its date", "Done by your documents" in main and "Done by your credit report" in ct and "Experian credit report (Experian)" in ct and "in Safe Keeping" in ct, ct.replace("\n", " "))
    ok("B3 it shows what the report found", "No missed payments in the last 6 years" in ct and "An old address is still linked to you" in ct)
    ok("B4 it's not among the jobs to do", pg.locator(".list").first.locator(".card.job", has_text="credit file").count() == 0 or main.index("Done by your documents") < main.index("credit file"))
    pg.wait_for_timeout(600)
    tl = pg.evaluate("window.__docs['fh/tasks'].list")
    t1 = next((t for t in tl if t["id"] == "t1"), {})
    ok("B5 saved in Claude: what did the job, and it stays off until the later of its date and the report turning 3 months old", t1.get("due") == max(d(85), d(83)) and (t1.get("doneBy") or {}).get("kind") == "creditreport", json.dumps(t1))
    rem = pg.evaluate("window.__rem") or {}
    cr = [i for i in rem.get("items", []) if "credit" in json.dumps(i).lower()]
    ok("B6 no reminder for it before then", all(i.get("from", "") >= d(83) for i in cr), json.dumps(cr)[:200])
    cov.screenshot(path=SHOTS + "/credit-job-done-by-report.png")
    hl = [o for o in pg.evaluate("window.__sets") if o.get("path") == "fh/health"]
    hr = hl[-1]["data"] if hl else {}
    ok("B7 the status record says what this phone sees (versions, kinds, dates; no titles or figures)", hr.get("app") == "1.3.0" and hr["safe"]["ok"] and hr["safe"]["app"] == "1.5.0" and hr["safe"]["kinds"].get("creditreport") == 1 and hr["safe"]["newestCreditReport"] == d(-8) and "Experian" not in json.dumps(hr) and "1500" not in json.dumps(hr) and any(c["job"] == "credit" for c in hr["coveredJobs"]), json.dumps(hr)[:300])
    # Settings shows every app, all working
    pg.evaluate("location.hash='settings'"); pg.wait_for_timeout(400)
    sh = pg.inner_text("#appsHealth")
    ok("B8 Settings lists each linked app and says All working", "All working" in sh and "Linked, phone app 1.5.0" in sh and "Golden Nest" in sh, sh.replace("\n", " "))
    pg.locator("#appsHealth").screenshot(path=SHOTS + "/linked-apps-all-working.png")
    # 3. the broker job: upload the agreement in principle from the job itself
    pg.evaluate("location.hash='tasks'"); pg.wait_for_timeout(300)
    br = pg.locator(".card.job", has_text="broker")
    br.locator("summary").click(); pg.wait_for_timeout(150)
    pg.evaluate("() => { window.__reading = {kind: 'payslip', title: 'Payslip', date: '%s', payslip: {payDate: '%s', net: 100}}; }" % (d(-3), d(-3)))
    br.locator("input[data-jobdoc]").set_input_files(files=[{"name": "x.png", "mimeType": "image/png", "buffer": b"\x89PNG" + bytes(2000)}])
    pg.wait_for_function("!/Working/.test(document.querySelector('#main').innerText)", timeout=15000); pg.wait_for_timeout(300)
    ok("C1 the wrong document: says so and the job stays open", "not the agreement in principle this job needs" in pg.inner_text("#main") and pg.locator(".card.job", has_text="broker").count() == 1)
    pg.evaluate("() => { window.__reading = {kind: 'aip', title: 'Agreement in principle', issuer: 'A Bank', date: '%s', expires: '%s'}; }" % (d(-1), d(89)))
    br = pg.locator(".card.job", has_text="broker"); br.locator("summary").click() if not br.locator("details[open]").count() else None; pg.wait_for_timeout(150)
    br.locator("input[data-jobdoc]").set_input_files(files=[{"name": "aip.png", "mimeType": "image/png", "buffer": b"\x89PNG" + bytes(2000)}])
    pg.wait_for_timeout(2500)
    ok("C2 the agreement in principle ticks the broker job off", pg.locator(".list .card.job", has_text="broker").count() == 0, pg.inner_text("#main")[:300].replace("\n", " "))
    pg.wait_for_timeout(600)
    t2 = next((t for t in pg.evaluate("window.__docs['fh/tasks'].list") if t["id"] == "t2"), {})
    ok("C3 saved as done, by the document", t2.get("done") is True and (t2.get("doneBy") or {}).get("kind") == "aip", json.dumps(t2))
    ok("C4 no page errors", not errors, errors)
    ctx.close()
    # 4. Safe Keeping too old to collect documents
    ctx = b.new_context(viewport={"width": 393, "height": 852})
    sk_old = json.loads(json.dumps(SAFE)); sk_old["data"]["app"] = "1.3.1"
    pg = ctx.new_page(); pg.add_init_script(mock("1.3.0", True, "1.4.0") + "window.__sk=%s; window.__sk.data.at=Date.now();" % json.dumps(sk_old)); errors = []
    pg.goto(PAGE + "#tasks"); pg.wait_for_timeout(2600)
    h = pg.inner_text("#appsHealth") if pg.locator("#appsHealth").count() else ""
    ok("D1 an old Safe Keeping app is named, with where to update it", "phone app 1.3.1" in h and "Safe Keeping › Settings › Updates" in h, h.replace("\n", " "))
    ctx.close(); b.close()
print(f"\n{sum(results)}/{len(results)} passed")
sys.exit(0 if all(results) else 1)
