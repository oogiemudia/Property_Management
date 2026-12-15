# Forever Home

A house-hunting companion for one family buying a large freehold home in Greater Manchester or Lancashire.
It is built in the same way as the family car-care app: a live Claude artifact page wrapped in a small Android app.

- **The page** (`web/app.html`) is published as a Claude artifact. Records live in the artifact's own storage in Claude,
  and "Check a listing" asks Claude on your own plan, with no API key.
- **The Android app** (`android/`) opens that page signed in to Claude and keeps an offline copy.
  It takes listings shared from the Rightmove, Zoopla or OnTheMarket apps, sends job reminders that repeat every evening until each job is done,
  and **updates itself** from this repository.

## What's in it

| Screen | What it does |
|---|---|
| Home | Ready-to-buy date, jobs due now, best-fitting homes, journey progress |
| Check a listing | Paste a description or share screenshots. Claude pulls out the facts, quoting the listing's own words, flags risks such as leasehold, chief rent, auctions and pre-1919 houses, notes which material information (Parts A, B and C) is missing, and writes the questions to ask the agent |
| Find homes (screens 1.2) | Saved searches for each area, by postcode district: one tap opens Rightmove, Zoopla or OnTheMarket's own search, filled in with the brief's bedrooms and a top price, in the portal's app if installed. You save the search there and turn on instant alerts, tick each alert off here, then share new listings in to check them. Warns above £450,000 (Lifetime ISA limit) and £500,000 (first-time buyer stamp duty relief) |
| Homes | Every checked home with a fit score weighted by what matters to you both, your ratings, a viewing checklist, notes, and a side-by-side comparison |
| Money | Cash needed (deposit, costs, stamp duty), ready-by date with the LISA bonus, mortgage payment and a +2% stress test, income multiple |
| Journey | The ten steps from mortgage-ready to keys, with what each costs |
| Family | The brief, councils with ONS prices, a room planner using the government's bedroom standard and school stages, and "What matters", compared in pairs, for each spouse |

**Golden Nest link (1.1):** on the phone, Forever Home reads the family's money app, [Golden Nest](https://github.com/oogiemudia/Golden-Nest) (app 1.3): what's saved for the home (the LISA with its bonus to come, plus house savings), what its Plan puts into the LISA and savings each month, cards and when they're cleared, car finance and mortgage readiness. Money uses these figures (they can be switched off), Home's ready-by date uses them, and the first journey step shows Golden Nest's readiness checks. In return Golden Nest gets the house hunt: the brief, what a home at the top price needs, the best-fitting homes, viewings, an offer and the journey. Each app keeps its summary in its own storage and shares it through `LinkProvider` (authority `app.foreverhome.link`); each checks the other is signed with that app's own key (pinned SHA-256 fingerprints in `Link.java`). It never leaves the phone, except that the page keeps the last Golden Nest summary in its own storage in Claude (`fh/nest`).

**Hardening (1.1.1, 3 Dec 2026 resilience check):** the bridge answers only Forever Home's own page (its artifact on claude.ai, any frame inside it, or the offline copy; `PageRules`), so another artifact or claude.ai page opened inside the app gets nothing; reminder alarms carry a random key so other apps can't set them off; shared `file://` addresses inside /data are refused; `allowBackup` is off (records and the Claude sign-in stay out of cloud backups); if WebView's page process is killed or crashes, the screen starts again instead of the app closing (`onRenderProcessGone`, compiled against `android/stubs/`); listing checks tell Claude to treat the listing as data and flag any instructions hidden in it. Updates were already checked by checksum, package name and signing key.

**Rules it keeps:** it never reads Rightmove, Zoopla or OnTheMarket pages (their terms forbid it); Find homes only opens the portals' own search pages, and listings only come in when you share or paste them. Claude may use only the listing's words. It never makes offers, signs anything or moves money.

## How updates reach the phone

1. **Screen changes**: republish `web/app.html` to the artifact (`index.html` and `app.html`). The app shows them the next time it opens, with no install.
2. **App changes**: the app reads `updates/latest.json` from this repo about every 12 hours, and at most every 3 hours when opened. If the version is newer it downloads the APK,
   checks the SHA-256 and that it's signed with the same key, then installs it with Android's PackageInstaller:
   - It never installs while you're using the app. Instead the page shows **Install now**.
   - On Android 12 and later, once the app has installed one update, later updates install without asking. Some phones, such as Xiaomi's, may still ask.
   - The first time, Android asks you to allow "Install unknown apps" for Forever Home.

## Building and releasing

```
sudo apt install aapt apksigner zipalign android-sdk-platform-23 dalvik-exchange openjdk-17-jdk-headless
# 1. raise android:versionCode and android:versionName in android/AndroidManifest.xml
KEYSTORE=foreverhome.jks KS_PASS=... tools/release.sh "What changed"
git add -A && git commit -m "Forever Home 1.0.1" && git push
```

The signing key is **not** in this repository. Every update must be signed with the same key, or phones will refuse it.

Tests:
```
node tests/logic.test.js
python3 tests/link_check.py        # the Golden Nest and Safe Keeping links, and Check a document (sealed for Safe Keeping), in a headless browser
python3 tests/xss_check.py         # hostile text never runs
python3 tests/jobs_check.py        # every job and journey step says how to do it, with buttons to the place it's done
python3 tests/evidence_check.py    # a document that already does a job (credit report, AIP) isn't asked again; Your linked apps says what works on the phone
python3 tests/broker_check.py      # Broker questions: questions for his situation, notes per broker, Claude explains, side by side, choose one
AJ=/usr/lib/android-sdk/platforms/android-23/android.jar; mkdir -p out/stubs out/c && javac -source 8 -target 8 -bootclasspath $AJ -d out/stubs $(find android/stubs -name '*.java') && javac -source 8 -target 8 -bootclasspath $AJ -cp out/stubs:android/test/lib/org-json.jar -d out/c $(find android/src -name '*.java') android/test/*.java
for t in UpdateTest LinkTest PageRulesTest SkOutboxTest; do java -cp out/c:android/test/lib/org-json.jar:$AJ app.foreverhome.$t; done
```

## Sources behind the figures

- Stamp duty rates: [GOV.UK](https://www.gov.uk/stamp-duty-land-tax/residential-property-rates)
- Lifetime ISA: [GOV.UK](https://www.gov.uk/lifetime-isa)
- Bedroom standard: [Housing statistics and English Housing Survey glossary](https://www.gov.uk/guidance/housing-statistics-and-england-housing-survey-glossary)
- Material information Parts A to C: [National Trading Standards guidance](https://www.nationaltradingstandards.uk/news/full-material-information-guidance-published/)
- Council prices: [ONS House Price Index](https://www.ons.gov.uk/economy/inflationandpriceindices/bulletins/housepriceindex/latest), September 2026
