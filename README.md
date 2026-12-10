# JodoCash Android app 2.0

A native Android app for https://jodocash.com with a bottom tab bar.

## What the app does

- **Five tabs at the bottom: Deals, Stores, Post, Coupons and Account.** Each tab remembers its own page and scroll position, so switching tabs feels instant.
  - Tap the active tab again to jump to the top, or back to that tab's start page.
  - Tapping a website link to another section, such as "Coupons" in the site menu, switches to that tab.
- **Inside the app the website's own bottom bar is hidden,** so there are no double menus.
- **Google and Facebook sign-in buttons are hidden inside the app.** Google blocks its sign-in inside apps that show websites like this one, and Facebook's login has the same problem. Email and password sign-in works normally.
- **"Get deal" opens the store's own app** (Amazon, Flipkart, Myntra and so on) if it's installed, otherwise the phone's browser. Affiliate tracking is unchanged.
- **Splash screen,** a yellow loading bar, pull down to refresh, and an offline screen with "Try again".
- **Back button:** goes back within the tab, then to the Deals tab, then asks "Press back again to exit".
- **Photo upload** on Post a Deal works.
- **Share buttons** open Android's share sheet (WhatsApp, Telegram and so on).
- **jodocash.com links** tapped on the phone, for example in WhatsApp, open in the right tab of the app.
- **Modern Android support:** full-screen layout, light and dark system bars, and the keyboard pushes the page up.
- Requires Android 8.0 or newer. Targets Android 15 (API 35).

App ID: `com.jodocash.app`. This is a fresh app with its own new signing key. If an older JodoCash test app is on a phone, uninstall it first.

## Build the app on GitHub (free, no Android Studio needed)

### 1. Put the project on GitHub
1. Sign in at github.com, click **+ → New repository**, name it `jodocash-app`, choose **Private**, then click **Create repository**.
2. On the new repository page, click **uploading an existing file**.
3. Open the `1-upload-to-github` folder. Drag **everything inside it** into the upload box, including the hidden `.github` folder.
   - On Windows, turn on **View → Show → Hidden items** to see it.
   - On Mac, press **Cmd + Shift + .** in Finder.
4. Click **Commit changes**.

### 2. Add the signing key (once)
Go to **Settings → Secrets and variables → Actions → New repository secret** and add these four secrets. The values are in `SIGNING-KEY-INFO.txt` in the `2-signing-key-KEEP-PRIVATE` folder. Never upload that folder itself.

| Secret name | Value |
|---|---|
| `ANDROID_KEYSTORE_BASE64` | the whole contents of `keystore-base64.txt` |
| `ANDROID_KEYSTORE_PASSWORD` | the password in `SIGNING-KEY-INFO.txt` |
| `ANDROID_KEY_ALIAS` | `jodocash` |
| `ANDROID_KEY_PASSWORD` | the same password |


### 3. Build
1. Open the **Actions** tab. If GitHub asks, click **I understand my workflows, go ahead and enable them**.
2. Click **Build JodoCash Android app → Run workflow → Run workflow**.
3. After about 5 minutes the run shows a green tick. Click it, and under **Artifacts** download **JodoCash-Android-v2.0.N**. It contains:
   - `JodoCash-v2.0.N.apk`: install this on phones.
   - `JodoCash-v2.0.N-playstore.aab`: upload this to Google Play.

A new build also starts automatically whenever you change a file in the repository.

If the build shows a red cross, open the failed step, copy the last 30 lines of the log and send them to Claude.

### 4. Update the website (once)
In WordPress, go to **Appearance → Customize → JodoCash → Android App** and replace the **SHA-256 fingerprint** with the one in `SIGNING-KEY-INFO.txt`, then click **Publish**. This makes jodocash.com links open in the app.

### 5. Install on a phone
Send the `.apk` to your phone (WhatsApp to yourself, Google Drive or USB) and tap it. Allow **Install unknown apps** for that app when Android asks.

## Google Play
1. Play Console → **Create app → JodoCash**.
2. Upload the `-playstore.aab` under **Release → Production**.
3. Use `store/play-store-icon-512.png` as the app icon.
4. Privacy policy: https://jodocash.com/privacy/
5. After the first upload, go to **Play Console → Setup → App integrity** and copy the **App signing key certificate SHA-256**. In WordPress, go to **Customize → JodoCash → Android App** and add it on a new line. This keeps jodocash.com links opening in the app for Play installs.

Google Play raises the required Android version (target API) every year. If Play asks for a newer target than 35, ask Claude to update `compileSdk` and `targetSdk`.

## Changing things
- **Tabs and their pages:** `MainActivity.kt` → `tabDefs`. Tab names are in `res/values/strings.xml` and icons in `res/drawable/ic_tab_*.xml`.
- **What the app hides on the website:** `MainActivity.kt` → `APP_JS`.
- **Website address:** `app/build.gradle.kts` → `BASE_URL`.
- **Colours:** `res/values/colors.xml`.

The app adds `JodoCashApp/<version>` to its browser identity and adds the class `in-app` to the page, so the website can tell when it's running inside the app.

## Not included yet
- **Push notifications** for hot deals. These need a free Firebase project and a sender on the website.
- **Google sign-in inside the app.** This needs a small website change: sign in through a secure browser tab, then hand the login back to the app.
