"""Forever Home: hostile text must never run as code. Claude's reading of a listing, the shared listing text and Golden
Nest's summary are filled with HTML and script; nothing may run and no element may be injected.
Run: python3 tests/xss_check.py"""
import json, os, sys
from playwright.sync_api import sync_playwright
HERE = os.path.dirname(os.path.abspath(__file__))
PAGE = "file://" + os.path.join(HERE, "..", "web", "app.html")
BAD = '<img src=x onerror="window.__pwned=(window.__pwned||0)+1"><script>window.__pwned=99</script>"\'><b id=inj>'
ANSWER = {"title": BAD, "address": BAD, "area": BAD, "price": 200000, "priceQualifier": BAD, "beds": 4, "toilets": 2, "type": BAD, "tenure": "freehold",
  "chiefRent": BAD, "councilTaxBand": BAD, "epc": BAD, "built": BAD, "sale": BAD, "chain": BAD, "features": [BAD, BAD], "evidence": {"price": BAD, "tenure": BAD},
  "material": {"price": True}, "flags": [{"level": "red", "text": BAD, "why": BAD}, {"level": BAD, "text": BAD}], "questions": [BAD], "photoNotes": [BAD], "summary": BAD}
NEST = {"ok": True, "data": {"kind": "golden-nest", "at": 1, "home": {"price": BAD, "need": BAD, "have": BAD, "status": BAD, "keysBy": BAD, "reaches": BAD},
  "plan": {"lisa": BAD, "savings": BAD}, "lisa": {"value": BAD, "bonusToCome": BAD}, "savings": {"house": BAD},
  "cards": {"owed": BAD, "monthly": BAD, "debtFree": BAD, "list": [{"name": BAD, "bnpl": True}]}, "car": {"monthly": BAD, "left": BAD, "last": BAD},
  "readiness": {"done": BAD, "total": BAD, "list": [{"title": BAD, "ok": False}]}}}
MOCK = """
window.__ev=[{t:'shared', data:{text:%s, subject:%s, images:[]}}];
window.HomeApp={platform:()=>"android 14",version:()=>"1.1.1",versionCode:()=>3,poll:()=>{const a=JSON.stringify(window.__ev);window.__ev=[];return a;},
 loadMirror:()=>null,saveMirror:()=>true,peekOutbox:()=>"[]",outboxPush:()=>true,ackOutbox:()=>true,setReminders:()=>{},notificationsAllowed:()=>true,
 updateState:()=>JSON.stringify({version:%s,status:%s,ready:true,readyName:%s,allowed:false}),log:()=>%s,claudeBarShown:()=>false,offlineVersion:()=>"",copy:()=>true,finish:()=>{},
 openUrl:u=>{(window.__opened=window.__opened||[]).push(u);return true;},linkPut:()=>true,linkGet:()=>JSON.stringify(%s),linkPeerVersion:()=>%s,linkOpen:()=>true};
const ANSWER=%s;
const sample = async () => ({text: JSON.stringify(ANSWER)}); sample.limits = async () => ({images:{maxCount:5}});
window.claude = {use: async n => n === 'sample' ? sample : null};
""" % tuple(json.dumps(x) for x in [BAD, BAD, BAD, BAD, BAD, BAD, NEST, BAD, ANSWER])
results = []
def ok(name, cond, detail=""):
    results.append(cond); print(("PASS " if cond else "FAIL ") + name + (("  — " + str(detail)[:200]) if detail else ""))
with sync_playwright() as p:
    b = p.chromium.launch(); pg = b.new_page(viewport={"width": 393, "height": 852}); pg.add_init_script(MOCK); errors = []
    pg.on("pageerror", lambda e: errors.append(str(e)))
    pg.goto(PAGE); pg.wait_for_timeout(2500)
    ok("shared listing text lands in the box as text", BAD in pg.input_value("#ckText"))
    pg.click("[data-act=runcheck]"); pg.wait_for_timeout(1500)
    pg.wait_for_timeout(500)
    for v in ["homes", "money", "home", "journey", "settings", "family", "tasks"]:
        pg.evaluate("v => location.hash = v", v); pg.wait_for_timeout(350)
        if v == "homes":   # the checked home opens by itself; then the list, then compare
            ok("the checked home opened", pg.locator("[data-act=back]").count() == 1)
            pg.click("[data-act=back]"); pg.wait_for_timeout(300)
    # Find homes (1.2): a hostile area name stays text, and the portal buttons open the filled-in searches
    pg.evaluate("location.hash = 'find'"); pg.wait_for_timeout(350)
    pg.fill("#pName", BAD); pg.fill("#pCode", " m43"); pg.click("[data-act=addplace]"); pg.wait_for_timeout(300)
    ok("the area was added as text (names are cut to 40 characters)", pg.locator("[data-delplace=M43]").count() == 1 and BAD[:40] in pg.inner_text("#main"))
    pg.fill("#pCode", "M43 7TU"); pg.click("[data-act=addplace]"); pg.wait_for_timeout(300)
    ok("a full postcode is refused", pg.locator("[data-delplace]").count() == 1)
    # (1.5) a portal button first shows that portal's own steps; Open goes to the search, and coming back asks "did you save it?"
    pg.click("[data-portal=rm][data-code=M43]"); pg.wait_for_timeout(150)
    ok("Rightmove's own steps show before it opens", "Create alert" in pg.inner_text("#main") and "Instantly" in pg.inner_text("#main") and BAD[:40] in pg.inner_text(".portalhow") and pg.evaluate("(window.__opened || []).length") == 0)
    pg.click("[data-portalgo=rm][data-code=M43]"); pg.wait_for_timeout(150)
    ok("coming back asks whether the alert was saved", "Did you save the Rightmove alert" in pg.inner_text("#main") and pg.evaluate("window.__pwned || 0") == 0)
    pg.click("[data-alertyes]"); pg.wait_for_timeout(200)
    ok("Yes, saved ticks it", pg.locator("[data-alert=rm][data-code=M43]").is_checked() and "Did you save" not in pg.inner_text("#main"))
    pg.click("[data-portal=otm][data-code=M43]"); pg.wait_for_timeout(150); pg.click("[data-portalgo=otm][data-code=M43]"); pg.wait_for_timeout(200)
    opened = pg.evaluate("window.__opened || []")
    ok("Rightmove and OnTheMarket searches opened", len(opened) == 2 and opened[0].startswith("https://www.rightmove.co.uk/property-for-sale/M43/houses.html?minBedrooms=4") and opened[1].startswith("https://www.onthemarket.com/for-sale/property/m43/?min-bedrooms=4"), opened)
    pg.check("[data-alert=rm][data-code=M43]"); pg.wait_for_timeout(300)
    ok("an alert can be ticked", "1 of 3 alerts saved" in pg.inner_text("#main"))
    pg.click("[data-addplace=M32]"); pg.wait_for_timeout(300)
    ok("a suggested area adds with one tap", pg.locator("[data-delplace=M32]").count() == 1 and "1 of 6 alerts saved" in pg.inner_text("#main"))
    pg.evaluate("location.hash = 'home'"); pg.wait_for_timeout(350)
    ok("Home shows the searches", "1 of 6 alerts saved" in pg.inner_text("#main"))
    pwned = pg.evaluate("window.__pwned || 0"); inj = pg.evaluate("document.querySelectorAll('#inj, img[src=x]').length")
    ok("nothing ran from Claude's answer, the shared text or Golden Nest's summary", pwned == 0, pwned)
    ok("no element was injected", inj == 0, inj)
    ok("no page errors", not errors, errors)
    b.close()
print(f"\n{sum(results)}/{len(results)} passed"); sys.exit(0 if all(results) else 1)
