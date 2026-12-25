# Cubora on the phone

What the codes and invitations of the launcher's phone control open. How it is used and why it is safe: [docs/LAUNCHER.md](../docs/LAUNCHER.md#phone-control).

- `web/`: a small page without a server of its own. It is on GitHub Pages (`.github/workflows/phone-page.yml`) and can be added to the home screen. It keeps the keys, finds the launcher (`find.js`) and shows the launcher's own page in a sandbox (`frame.html`), so it always fits the version of the launcher.
- `android/`: the same page as an Android app, without any library.
- `build.js`: puts `web/` together with what it takes from the launcher.

Try the page: `npm ci --prefix launcher && node phone-app/build.js site/phone && npx http-server site`. Build the app: `node phone-app/build.js phone-app/android/app/src/main/assets`, then `gradle assembleRelease` in `android/`; without a key of yours the APK is unsigned. To try everything over the internet: `node launcher/tools/try-remote.js`.
