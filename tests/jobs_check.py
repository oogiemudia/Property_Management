"""Forever Home 1.5: every job and journey step says how to do it, with a button to the place it's done.
Run: python3 tests/jobs_check.py [shots_dir]"""
import json, sys, os
from playwright.sync_api import sync_playwright
HERE = os.path.dirname(os.path.abspath(__file__))
PAGE = "file://" + os.path.join(HERE, "..", "web", "app.html")
SHOTS = sys.argv[1] if len(sys.argv) > 1 else "/tmp/fh-jobs-shots"
os.makedirs(SHOTS, exist_ok=True)
MOCK = """
window.__ev=[]; window.__opened=[]; window.__apps=[]; window.__asked=[];
window.HomeApp={platform:()=>"android 14 (API 34)",version:()=>"1.3.0",versionCode:()=>5,poll:()=>{const a=JSON.stringify(window.__ev);window.__ev=[];return a;},
 loadMirror:()=>null,saveMirror:j=>{window.__mirror=j;return true;},peekOutbox:()=>"[]",outboxPush:()=>true,ackOutbox:()=>true,setReminders:()=>{},notificationsAllowed:()=>true,
 updateState:()=>JSON.stringify({version:"1.3.0",code:5,status:"Up to date",allowed:true}),log:()=>"",claudeBarShown:()=>false,offlineVersion:()=>"",copy:()=>true,finish:()=>{},
 openUrl:u=>{window.__opened.push(u);return true;},linkOpenApp:k=>{window.__apps.push(k);return true;},linkGet:()=>JSON.stringify({ok:false,why:'missing'}),linkPut:()=>true};
window.claude = {use: async n => n === 'sample' ? Object.assign(async (p, o) => { window.__asked.push(p); return {text: JSON.stringify(window.__how)}; }, {limits: async () => ({images: {maxCount: 4}})}) : null};
window.__how = {why: "So the council knows you live there.", steps: ["Go to GOV.UK and search “register to vote”.", "Fill in your name, address and National Insurance number.", "<img src=x onerror=window.__pwned=1>"], where: "GOV.UK"};
"""
results = []
def ok(name, cond, detail=""):
    results.append(bool(cond)); print(("PASS " if cond else "FAIL ") + name + (("  — " + str(detail)[:250]) if detail else ""))
with sync_playwright() as p:
    b = p.chromium.launch()
    ctx = b.new_context(viewport={"width": 393, "height": 852}, device_scale_factor=2)
    pg = ctx.new_page(); pg.add_init_script(MOCK); errors = []
    pg.on("pageerror", lambda e: errors.append(str(e)))
    pg.goto(PAGE + "#tasks"); pg.wait_for_timeout(2400)
    pg.click("[data-act=suggest]"); pg.wait_for_timeout(400)
    jobs = pg.locator(".card.job")
    n = jobs.count()
    ok("J1 every starter job has a How to do it", n == 6 and pg.locator(".card.job details.how summary", has_text="How to do it").count() == 6, n)
    alert = pg.locator(".card.job", has_text="Rightmove, Zoopla and OnTheMarket")
    alert.locator("summary").click(); pg.wait_for_timeout(200)
    t = alert.inner_text()
    ok("J2 the alerts job says what to tap on each portal", "Create alert" in t and "Instantly" in t and "Save your search and alert" in t and "Done when:" in t, t[:300].replace("\n", " "))
    alert.screenshot(path=SHOTS + "/job-alerts-how.png")
    alert.locator("[data-go=find]").click(); pg.wait_for_timeout(400)
    ok("J3 “Set up alerts now” opens Find homes", "Let the portals search for you" in pg.inner_text("#main"))
    pg.evaluate("location.hash='tasks'"); pg.wait_for_timeout(300)
    credit = pg.locator(".card.job", has_text="credit file")
    credit.locator("summary").click(); pg.wait_for_timeout(150)
    credit.locator("[data-url]", has_text="ClearScore").click(); pg.wait_for_timeout(100)
    ok("J4 the credit job's links open the real services", pg.evaluate("window.__opened")[-1] == "https://www.clearscore.com/" and credit.locator("[data-url]").count() == 4)
    broker = pg.locator(".card.job", has_text="broker")
    broker.locator("summary").click(); pg.wait_for_timeout(150)
    broker.locator("[data-openapp=safekeeping]").click(); pg.wait_for_timeout(100)
    ok("J5 the broker job opens Safe Keeping for the documents", pg.evaluate("window.__apps")[-1] == "app.safekeeping" and "FCA register" in broker.inner_text())
    ok("J6 an open guide stays open when the screen redraws", (pg.evaluate("location.hash='home'"), pg.wait_for_timeout(200), pg.evaluate("location.hash='tasks'"), pg.wait_for_timeout(300), pg.locator(".card.job", has_text="broker").locator("details[open]").count() == 1)[-1])
    # a job he writes himself: Claude writes the steps
    pg.fill("#tTitle", "Register to vote at our address"); pg.click("[data-act=addtask]"); pg.wait_for_timeout(300)
    mine = pg.locator(".card.job", has_text="Register to vote at our address")
    mine.locator("summary").click(); pg.wait_for_timeout(150)
    ok("J7 a job he added offers Ask Claude how", mine.locator("[data-howask]").count() == 1 and "How do I do this?" in mine.inner_text())
    mine.locator("[data-howask]").click(); pg.wait_for_timeout(900)
    mine = pg.locator(".card.job", has_text="Register to vote at our address")
    mt = mine.inner_text()
    ok("J8 Claude's steps show on the job, as text", "Fill in your name" in mt and "Where: GOV.UK" in mt and pg.evaluate("window.__pwned || 0") == 0 and "Register to vote at our address" in pg.evaluate("window.__asked[0]"), mt[:300].replace("\n", " "))
    mine.screenshot(path=SHOTS + "/job-own-claude-steps.png")
    pg.wait_for_timeout(1700)
    ok("J9 the steps are kept on the job", pg.evaluate("JSON.parse(window.__mirror).tasks.find(t => t.title === 'Register to vote at our address').how.steps.length") == 3)
    # Home lists due jobs with the same guide
    pg.evaluate("location.hash='home'"); pg.wait_for_timeout(300)
    ok("J10 due jobs on Home have How to do it too", pg.locator("#main .card.job details.how").count() >= 1)
    # the journey: the current step is open with its steps
    pg.evaluate("location.hash='journey'"); pg.wait_for_timeout(400)
    now = pg.locator(".step.now")
    ok("J11 the current journey step shows how, open", now.locator("details.how[open]").count() == 1 and now.locator("ol.howsteps li").count() >= 4, now.inner_text()[:200].replace("\n", " "))
    now.screenshot(path=SHOTS + "/journey-step-how.png")
    ok("J12 every journey step has How to do it", pg.locator(".step details.how").count() == 10)
    ok("J13 no page errors", not errors, errors)
    ctx.close(); b.close()
print(f"\n{sum(results)}/{len(results)} passed")
sys.exit(0 if all(results) else 1)
