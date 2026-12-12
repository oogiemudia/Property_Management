"""Forever Home 1.1: the link with Golden Nest, checked in a headless phone-sized browser with the phone app mocked.
Run: python3 tests/link_check.py [shots_dir]"""
import json, sys, os
from playwright.sync_api import sync_playwright
HERE = os.path.dirname(os.path.abspath(__file__))
PAGE = "file://" + os.path.join(HERE, "..", "web", "app.html")
SHOTS = sys.argv[1] if len(sys.argv) > 1 else "/tmp/fh-link-shots"
os.makedirs(SHOTS, exist_ok=True)
NEST = {"ok": True, "peer": "Golden Nest", "data": {"kind": "golden-nest", "v": 1, "at": 0, "from": "Golden Nest", "app": "1.3.0", "page": "1.11.0",
  "home": {"price": 150000, "depositPct": 5, "deposit": 7500, "costs": 2400, "need": 9900, "have": 1250.5, "lisa": 1250.5, "savings": 0, "left": 8649.5, "monthlyNeeded": 300, "planMonthly": 150, "reaches": None, "status": "Behind", "keysBy": "2028-06"},
  "plan": {"lisa": 100, "savings": 50, "months": 12}, "lisa": {"value": 1000, "bonusToCome": 250.5, "paidThisYear": 600, "yearGoal": 4000},
  "savings": {"house": 0, "emergency": 0, "emergencyTarget": 300},
  "cards": {"owed": 1800, "monthly": 150.5, "debtFree": "May 2028", "list": [{"name": "A credit card", "bal": 1800, "apr": 24.9, "bnpl": False, "clears": "2028-05"}]},
  "car": {"monthly": 300.25, "left": 24, "last": "2028-12"}, "readiness": {"done": 2, "total": 11, "list": [{"title": "Card use 60% of your limits", "ok": False}, {"title": "No account heading below zero", "ok": True}]}}}
MOCK = """
window.__ev=[]; window.__out=[]; window.__in=%s; window.__in.data.at = Date.now() - 2*3600e3; window.__open=0;
window.HomeApp={platform:()=>"android 14 (API 34)",version:()=>"1.1.0",versionCode:()=>2,poll:()=>{const a=JSON.stringify(window.__ev);window.__ev=[];return a;},
 loadMirror:()=>null,saveMirror:()=>true,peekOutbox:()=>"[]",outboxPush:()=>true,ackOutbox:()=>true,setReminders:()=>{},notificationsAllowed:()=>true,
 updateState:()=>JSON.stringify({version:"1.1.0",code:2,status:"Up to date",allowed:true}),log:()=>"",claudeBarShown:()=>false,offlineVersion:()=>"",copy:()=>true,finish:()=>{},
 %s};
""" % (json.dumps(NEST), "linkPut:j=>{window.__out.push(JSON.parse(j));return true;},linkGet:()=>JSON.stringify(window.__in),linkPeerVersion:()=>'1.3.0',linkOpen:()=>{window.__open++;return true;}")
results = []
def ok(name, cond, detail=""):
    results.append(cond); print(("PASS " if cond else "FAIL ") + name + (("  — " + str(detail)[:250]) if detail else ""))
with sync_playwright() as p:
    b = p.chromium.launch()
    ctx = b.new_context(viewport={"width": 393, "height": 852}, device_scale_factor=2)
    pg = ctx.new_page(); pg.add_init_script(MOCK); errors = []
    pg.on("pageerror", lambda e: errors.append(str(e)))
    pg.goto(PAGE + "#money"); pg.wait_for_timeout(2600)
    txt = pg.inner_text("#main")
    ok("N1 Money shows Golden Nest's figures", "From Golden Nest" in txt and "£1,251" in txt and "May 2028" in txt and "£300.25" in txt, txt[:200].replace("\n", " "))
    ok("N2 savings, saving, car and card boxes come from Golden Nest", pg.is_disabled("#mSaved") and pg.input_value("#mSaved") == "1250.5" and pg.input_value("#mLisa") == "100" and pg.input_value("#mOther") == "150.5")
    ok("N3 the deposit and incomes stay yours to type", not pg.is_disabled("#mDep") and not pg.is_disabled("#mInc1"))
    pg.locator(".card", has_text="From Golden Nest").first.screenshot(path=SHOTS + "/money-from-golden-nest.png")
    pg.wait_for_timeout(1500)
    out = pg.evaluate("window.__out")
    last = out[-1] if out else {}
    ok("H1 the house hunt goes to Golden Nest", last.get("kind") == "forever-home" and last["brief"]["maxPrice"] == 300000 and last["target"]["cash"] > 0 and last["journey"]["total"] == 10, json.dumps(last)[:250])
    pg.evaluate("location.hash='home'"); pg.wait_for_timeout(400)
    ok("N4 Home's ready-by date says it uses Golden Nest", "From Golden Nest" in pg.inner_text("#main"))
    pg.evaluate("location.hash='journey'"); pg.wait_for_timeout(400)
    ok("N5 the first journey step shows Golden Nest's readiness", "Golden Nest: 2 of 11 ready" in pg.inner_text("#main") and "Card use 60%" in pg.inner_text("#main"))
    # turn it off: the typed figures come back
    pg.evaluate("location.hash='money'"); pg.wait_for_timeout(400)
    pg.click("#mLinked"); pg.wait_for_timeout(400)
    ok("N6 switched off: your own figures again", not pg.is_disabled("#mSaved") and pg.input_value("#mSaved") == "0")
    pg.click("#mLinked"); pg.wait_for_timeout(300)
    # a home added, then an offer: Golden Nest is told
    pg.evaluate("""() => { location.hash = 'money'; }""")
    pg.click("[data-act=opennest]"); pg.wait_for_timeout(100)
    ok("N7 Open Golden Nest", pg.evaluate("window.__open") == 1)
    # statuses
    for why, want in [("old", "needs updating"), ("untrusted", "isn't signed"), ("empty", "Open Golden Nest once")]:
        pg.evaluate("w => { window.__in = {ok:false, why:w, peer:'Golden Nest'}; }", why)
        pg.evaluate("location.hash='settings'"); pg.wait_for_timeout(300)
        pg.click("[data-act=nestcheck]"); pg.wait_for_timeout(400)
        ok(f"N8 Settings says why it isn't linked ({why})", want in pg.inner_text("#main"))
    pg.evaluate("location.hash='settings'"); pg.wait_for_timeout(300)
    pg.locator(".card", has_text="Golden Nest").last.screenshot(path=SHOTS + "/settings-golden-nest.png")
    ok("N9 no page errors", not errors, errors)
    ctx.close()
    # Safe Keeping, the document vault: its summary shows on the journey, and Forever Home says when the pack is needed
    SAFE = {"ok": True, "peer": "Safe Keeping", "data": {"kind": "safe-keeping", "v": 2, "at": 0, "from": "Safe Keeping",
      "pack": {"ready": 4, "total": 6, "missing": ["Bank statements (3 months)", "Proof of deposit"], "applyFrom": "2027-02-01"},
      "reside": {"until": "2032-01-31", "monthsLeft": 61}, "car": None, "renewals": [], "pay": {"payslip": "2026-11-28"}, "due": 0}}
    ctx = b.new_context(viewport={"width": 393, "height": 852}, device_scale_factor=2)
    pg = ctx.new_page(); pg.add_init_script(MOCK.replace("linkOpen:", "linkGetFrom:k=>k==='app.safekeeping'?JSON.stringify(window.__sk):JSON.stringify(window.__in),linkOpenApp:k=>{window.__skopen=k;return true;},linkOpen:")
      + "window.__sk=%s; window.__sk.data.at=Date.now()-3600e3;" % json.dumps(SAFE)); errors = []
    pg.on("pageerror", lambda e: errors.append(str(e)))
    pg.goto(PAGE + "#journey"); pg.wait_for_timeout(2600)
    txt = pg.inner_text("#main")
    ok("S1 the journey shows Safe Keeping's mortgage pack", "From Safe Keeping" in txt and "4 of 6" in txt and "Proof of deposit" in txt and "61 months" in txt, txt[:300].replace("\n", " "))
    pg.locator(".card", has_text="From Safe Keeping").first.screenshot(path=SHOTS + "/journey-from-safe-keeping.png")
    pg.click("[data-act=opensafe]"); pg.wait_for_timeout(100)
    ok("S2 Open Safe Keeping", pg.evaluate("window.__skopen") == "app.safekeeping")
    pg.evaluate("location.hash='home'"); pg.wait_for_timeout(500)
    ok("S3 Home's journey card says how ready the pack is", "Mortgage pack in Safe Keeping: 4 of 6 ready" in pg.inner_text("#main"))
    pg.wait_for_timeout(1500)
    out = pg.evaluate("window.__out"); last = out[-1] if out else {}
    ok("S4 Safe Keeping is told when the pack is needed", bool(isinstance(last.get("needs"), dict) and last["needs"].get("packBy") and last["needs"].get("stage")), json.dumps(last.get("needs")))
    pg.evaluate("() => { window.__sk = {ok:false, why:'old', peer:'Safe Keeping'}; }")
    pg.evaluate("location.hash='journey'"); pg.wait_for_timeout(300)
    ok("S5 a kept summary still shows after a failed read", "From Safe Keeping" in pg.inner_text("#main"))
    ok("S6 no page errors", not errors, errors)
    ctx.close()
    # Safe Keeping too old to link, nothing kept: the journey says to update it
    ctx = b.new_context(viewport={"width": 393, "height": 852})
    pg = ctx.new_page(); pg.add_init_script(MOCK.replace("linkOpen:", "linkGetFrom:k=>k==='app.safekeeping'?JSON.stringify({ok:false,why:'old',peer:'Safe Keeping'}):JSON.stringify(window.__in),linkOpen:")); errors = []
    pg.on("pageerror", lambda e: errors.append(str(e)))
    pg.goto(PAGE + "#journey"); pg.wait_for_timeout(2600)
    ok("S7 Safe Keeping too old: says to update it", "Safe Keeping needs updating" in pg.inner_text("#main") and not errors, errors)
    ctx.close()
    # an app from before the link (1.0.0): nothing about Golden Nest
    ctx = b.new_context(viewport={"width": 393, "height": 852})
    pg = ctx.new_page(); pg.add_init_script(MOCK.replace("linkPut:", "xlinkPut:").replace("linkGet:", "xlinkGet:")); errors = []
    pg.on("pageerror", lambda e: errors.append(str(e)))
    pg.goto(PAGE + "#money"); pg.wait_for_timeout(2000)
    ok("O1 an older app: no Golden Nest card, typed figures, no errors", "From Golden Nest" not in pg.inner_text("#main") and not pg.is_disabled("#mSaved") and not errors, errors)
    ctx.close(); b.close()
print(f"\n{sum(results)}/{len(results)} passed")
sys.exit(0 if all(results) else 1)
