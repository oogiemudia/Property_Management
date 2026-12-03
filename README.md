# Forever Home

A house-hunting companion for one family buying a large freehold home in Greater Manchester or Lancashire.
It is built in the same way as DG20 Care: a live Claude artifact page wrapped in a small Android app.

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
| Homes | Every checked home with a fit score weighted by what matters to you both, your ratings, a viewing checklist, notes, and a side-by-side comparison |
| Money | Cash needed (deposit, costs, stamp duty), ready-by date with the LISA bonus, mortgage payment and a +2% stress test, income multiple |
| Journey | The ten steps from mortgage-ready to keys, with what each costs |
| Family | The brief, councils with ONS prices, a room planner using the government's bedroom standard and school stages, and "What matters", compared in pairs, for each spouse |

**Rules it keeps:** it never reads Rightmove, Zoopla or OnTheMarket pages (their terms forbid it); listings only come in when you share or paste them. Claude may use only the listing's words. It never makes offers, signs anything or moves money.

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
AJ=/usr/lib/android-sdk/platforms/android-23/android.jar; mkdir -p out && javac -cp android/test/lib/org-json.jar:$AJ -d out $(find android/src -name '*.java') android/test/UpdateTest.java && java -cp out:android/test/lib/org-json.jar:$AJ app.foreverhome.UpdateTest
```

## Sources behind the figures

- Stamp duty rates: [GOV.UK](https://www.gov.uk/stamp-duty-land-tax/residential-property-rates)
- Lifetime ISA: [GOV.UK](https://www.gov.uk/lifetime-isa)
- Bedroom standard: [Housing statistics and English Housing Survey glossary](https://www.gov.uk/guidance/housing-statistics-and-england-housing-survey-glossary)
- Material information Parts A to C: [National Trading Standards guidance](https://www.nationaltradingstandards.uk/news/full-material-information-guidance-published/)
- Council prices: [ONS House Price Index](https://www.ons.gov.uk/economy/inflationandpriceindices/bulletins/housepriceindex/latest), September 2026
