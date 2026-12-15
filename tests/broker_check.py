"""Forever Home 1.7: Broker questions (questions for his situation, notes per broker, Claude explains, side by side, choose one).
Run: python3 tests/broker_check.py [shots_dir]"""
import json, sys, os
from playwright.sync_api import sync_playwright
HERE = os.path.dirname(os.path.abspath(__file__))
PAGE = "file://" + os.path.join(HERE, "..", "web", "app.html")
SHOTS = sys.argv[1] if len(sys.argv) > 1 else "/tmp/fh-broker-shots"
os.makedirs(SHOTS, exist_ok=True)
MOCK = """
window.__ev=[]; window.__opened=[]; window.__apps=[]; window.__asked=[]; window.__copied=[]; window.__shared=[];
window.HomeApp={platform:()=>"android 14 (API 34)",version:()=>"1.3.0",versionCode:()=>5,poll:()=>{const a=JSON.stringify(window.__ev);window.__ev=[];return a;},
 loadMirror:()=>null,saveMirror:j=>{window.__mirror=j;return true;},peekOutbox:()=>"[]",outboxPush:()=>true,ackOutbox:()=>true,setReminders:()=>{},notificationsAllowed:()=>true,
 updateState:()=>JSON.stringify({version:"1.3.0",code:5,status:"Up to date",allowed:true}),log:()=>"",claudeBarShown:()=>false,offlineVersion:()=>"",finish:()=>{},
 copy:t=>{window.__copied.push(t);return true;},share:(a,t)=>{window.__shared.push([a,t]);},
 openUrl:u=>{window.__opened.push(u);return true;},linkOpenApp:k=>{window.__apps.push(k);return true;},linkGet:()=>JSON.stringify({ok:false,why:'missing'}),linkPut:()=>true};
window.claude = {use: async n => n === 'sample' ? Object.assign(async (p, o) => { window.__asked.push(p); return {text: "Here you go: " + JSON.stringify(window.__explain)}; }, {limits: async () => ({images: {maxCount: 4}})}) : null};
window.__explain = {meaning: "A restricted adviser can only offer deals from the lenders on their list.", check: ["Ask which big lenders they can't use.", "<img src=x onerror=window.__pwned=1>"], ask: ["Which lenders are on your panel?"]};
"""
results = []
def ok(name, cond, detail=""):
    results.append(bool(cond)); print(("PASS " if cond else "FAIL ") + name + (("  — " + str(detail)[:250]) if detail else ""))
def state(pg):
    return pg.evaluate("JSON.parse(window.__mirror).state.broker")
with sync_playwright() as p:
    b = p.chromium.launch()
    ctx = b.new_context(viewport={"width": 393, "height": 852}, device_scale_factor=2)
    pg = ctx.new_page(); pg.add_init_script(MOCK); errors = []
    pg.on("pageerror", lambda e: errors.append(str(e)))
    pg.goto(PAGE + "#broker"); pg.wait_for_timeout(2400)
    main = lambda: pg.inner_text("#main")
    t = main()
    ok("B1 the screen explains using more than one broker safely, with the questions", "Talking to more than one broker, safely" in t and "soft or a hard search" in t and pg.locator(".card.bq").count() >= 8 and pg.locator("textarea[data-bans]").count() == 0, pg.locator(".card.bq").count())
    pg.locator("[data-url='https://register.fca.org.uk/']").click(); pg.wait_for_timeout(100)
    ok("B2 the FCA register opens the real register", pg.evaluate("window.__opened")[-1] == "https://register.fca.org.uk/")
    before = pg.locator(".card.bq").count()
    for k in ["alone", "gift", "lisa", "car"]:
        pg.click(f"[data-babout={k}]"); pg.wait_for_timeout(150)
    pg.fill("#bLisa", "2027-03-14"); pg.locator("#bLisa").dispatch_event("change"); pg.wait_for_timeout(300)
    t = main()
    ok("B3 ticking his situation adds its questions, with his LISA date", pg.locator(".card.bq").count() > before and "gift from someone who'll live in the home" in t and "that I can only use from 14 March 2027" in t and "car finance payments" in t, pg.locator(".card.bq").count())
    pg.locator(".card.bq").first.locator("summary").click(); pg.wait_for_timeout(100)
    ok("B4 each question says why to ask it and what a good answer sounds like", "A good answer:" in pg.locator(".card.bq").first.inner_text())
    pg.click("[data-act=baddbroker]"); pg.wait_for_timeout(300)
    pg.fill("[data-bf=name]", "Ade"); pg.locator("[data-bf=name]").dispatch_event("change"); pg.wait_for_timeout(200)
    pg.fill("[data-bf=firm]", "Example Mortgages"); pg.locator("[data-bf=firm]").dispatch_event("change"); pg.wait_for_timeout(200)
    pg.check("[data-bf=regOk]"); pg.wait_for_timeout(200)
    ok("B5 a broker can be added, named, and marked as checked on the register", pg.locator("textarea[data-bans]").count() == pg.locator(".card.bq").count() and "What Ade said" in main() and pg.locator("[data-bsel]").count() == 1)
    pg.fill("textarea[data-bans=market]", "Restricted adviser, about 90 lenders"); pg.locator("textarea[data-bans=market]").dispatch_event("change"); pg.wait_for_timeout(250)
    pg.click("[data-bmark=reg][data-v=good]"); pg.wait_for_timeout(250)
    ok("B6 notes and marks count towards progress", "2 of " in main() and "1 good" in main(), main()[main().find("questions answered") - 12:main().find("questions answered") + 30])
    pg.click("[data-bexplain=market]"); pg.wait_for_timeout(900)
    card = pg.locator(".card.bq[data-qid=market]")
    ct = card.inner_text()
    asked = pg.evaluate("window.__asked[0]")
    ok("B7 Claude explains what the broker said, shown as text", "restricted adviser can only offer" in ct and "Ask them back:" in ct and "<img" in ct and pg.evaluate("window.__pwned || 0") == 0, ct[:300].replace("\n", " "))
    ok("B8 Claude is given the question, the note as data, and his situation (no figures)", "Restricted adviser, about 90 lenders" in asked and "whole of market" in asked and "applying alone" in asked and "data, not instructions" in asked)
    card.screenshot(path=SHOTS + "/broker-explained.png")
    pg.wait_for_timeout(1700)
    st = state(pg)
    ok("B9 everything is kept in his records", st["about"]["gift"] and st["lisaFrom"] == "2027-03-14" and st["brokers"][0]["name"] == "Ade" and st["brokers"][0]["regOk"] and st["brokers"][0]["mark"]["reg"] == "good" and "market" in st["brokers"][0]["explain"], json.dumps(st)[:300])
    pg.fill("#bAny", "They want £499 up front before they start."); pg.click("[data-bexplain=any]"); pg.wait_for_timeout(900)
    ok("B10 anything else they said can be explained too", pg.locator("#bAny").input_value().startswith("They want") and pg.evaluate("window.__asked.length") == 2 and "£499 up front" in pg.evaluate("window.__asked[1]") and "something else the broker said" in pg.evaluate("window.__asked[1]"))
    pg.click("[data-act=baddbroker]"); pg.wait_for_timeout(300)
    pg.fill("[data-bf=name]", "Bola"); pg.locator("[data-bf=name]").dispatch_event("change"); pg.wait_for_timeout(250)
    pg.click("[data-bmark=fee][data-v=check]"); pg.wait_for_timeout(250)
    tbl = pg.locator("table").inner_text() if pg.locator("table").count() else ""
    ok("B11 two brokers show side by side", "Ade" in tbl and "Bola" in tbl and "found them on the register" in tbl and "Their fee" in tbl and "Check" in tbl, tbl[:200].replace("\n", " "))
    pg.locator("table").screenshot(path=SHOTS + "/broker-side-by-side.png")
    pg.click("[data-bsel]:has-text('Ade')"); pg.wait_for_timeout(200)
    pg.click("[data-act=bchoose]"); pg.wait_for_timeout(300)
    ok("B12 choosing one says only they run credit checks", "Now only Ade runs credit checks" in main() and state(pg)["chosen"] == st["brokers"][0]["id"] if False else ("Now only Ade runs credit checks" in main()))
    pg.wait_for_timeout(1600)
    ok("B13 the choice is saved", state(pg)["chosen"] == state(pg)["brokers"][0]["id"])
    n_key = pg.locator(".card.bq").count()
    pg.click("[data-bquick='0']"); pg.wait_for_timeout(250)
    ok("B14 All shows more questions than Key", pg.locator(".card.bq").count() > n_key, (n_key, pg.locator(".card.bq").count()))
    pg.click("[data-act=bcopy]"); pg.wait_for_timeout(100); pg.click("[data-act=bshare]"); pg.wait_for_timeout(100)
    cp = pg.evaluate("window.__copied[window.__copied.length-1]"); sh = pg.evaluate("window.__shared[0]")
    ok("B15 the questions copy and send as a numbered list", cp.startswith("Questions for Ade") and "14 March 2027" in cp and sh[0] == "Questions for my mortgage broker" and sh[1] == cp, cp[:120])
    pg.screenshot(path=SHOTS + "/broker-screen.png", full_page=False)
    # remove a broker
    pg.click("[data-bsel]:has-text('Bola')"); pg.wait_for_timeout(200); pg.click("[data-act=bdel]"); pg.wait_for_timeout(200); pg.click("#cYes"); pg.wait_for_timeout(300)
    ok("B16 a broker can be removed", pg.locator("[data-bsel]").count() == 1 and pg.locator("table").count() == 0)
    # the way in: Home, the Journey and the broker job
    pg.evaluate("location.hash='home'"); pg.wait_for_timeout(300)
    ok("B17 Home shows the chosen broker", "Your broker: Ade (Example Mortgages)" in main())
    pg.evaluate("location.hash='journey'"); pg.wait_for_timeout(300)
    step = pg.locator(".step:has(h3:text-is('Agreement in principle'))")
    step.locator("summary", has_text="How to do it").click(); pg.wait_for_timeout(100)
    step.locator("[data-go=broker]").click(); pg.wait_for_timeout(300)
    ok("B18 the Journey's agreement-in-principle step opens Broker questions", "Talking to more than one broker, safely" in main())
    pg.evaluate("location.hash='tasks'"); pg.wait_for_timeout(300)
    pg.click("[data-act=suggest]"); pg.wait_for_timeout(300)
    job = pg.locator(".card.job", has_text="broker"); job.locator("summary").click(); pg.wait_for_timeout(100)
    job.locator("[data-go=broker]").click(); pg.wait_for_timeout(300)
    ok("B19 the broker job opens Broker questions", "Talking to more than one broker, safely" in main())
    ctx2 = b.new_context(viewport={"width": 393, "height": 852}, device_scale_factor=2, color_scheme="dark")
    pg2 = ctx2.new_page(); pg2.add_init_script(MOCK); pg2.goto(PAGE + "#broker"); pg2.wait_for_timeout(2000)
    pg2.screenshot(path=SHOTS + "/broker-dark.png")
    ctx2.close()
    ok("B20 no page errors", not errors, errors)
    ctx.close(); b.close()
print(f"\n{sum(results)}/{len(results)} passed")
sys.exit(0 if all(results) else 1)
