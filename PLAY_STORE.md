# Publishing VelaShelf on Google Play

## The two editions

| | Google Play | Sideload (GitHub, Desktop) |
|---|---|---|
| Package name | `com.philtarimo.velashelf` | `com.example.velashelf` |
| Build | `./gradlew :app:bundlePlayRelease` | `./gradlew :app:assembleSideloadRelease -PoneApk` |
| Output | `app/build/outputs/bundle/playRelease/app-play-release.aab` | `app/build/outputs/apk/sideload/release/` |
| Software Update, Install an App from Your Phone | Off, and no install permission | On |

On one TV, the two editions are separate apps. Moving from the sideloaded copy to Play means:
1. Save the setup in Settings › Save & Restore.
2. Install VelaShelf from Play.
3. Restore the setup.
4. Uninstall the sideloaded copy.

Once Play is the only channel, delete the `setup/` module and the `include(":setup")` line in `settings.gradle.kts`.

## Signing

The bundle is signed with the release key from `local.properties`. In Play Console, choose **Play App Signing**. Play then keeps its own app signing key, and your key becomes the **upload key**. Keep it safe: every future upload must be signed with it.

## Play Console checklist

1. **Create the app.** Name: VelaShelf. Free. App, not game.
2. **Advanced settings › Form factors:** add **Android TV**. Play reviews the TV build separately against Google's TV app quality guidelines. VelaShelf already has a banner, works with a D-pad and doesn't require a touchscreen.
3. **Privacy policy:** `https://github.com/philtarimo/VelaShelf/blob/main/PRIVACY.md`. The file has to be pushed first.
4. **App access:** everything works without signing in.
5. **Ads:** no ads.
6. **Content rating:** fill in the questionnaire. Expect Everyone or PEGI 3. Mention that users can add their own streams.
7. **Target audience:** 13+ is the simplest choice. Choosing under-13 brings in the Families policy.
8. **Data safety:**
   - Data collected: none. Weather requests to MET Norway carry only the chosen city's coordinates, and a city search sends only the name typed (to the TV's own place lookup or OpenStreetMap).
   - Purchases: Premium is bought through Google Play Billing. Google handles the payment; VelaShelf only checks whether Premium was bought.
   - Data shared: none.
   - Data encrypted in transit: yes, all HTTPS.
   - Deletion: there's no account; uninstalling deletes everything.
9. **Sensitive permissions and APIs:**
   - **QUERY_ALL_PACKAGES:** use case "Device search / launcher". VelaShelf is a home screen, so it has to list every installed app.
   - **Accessibility API:** declare that VelaShelf is **not** an accessibility tool. Use the same purpose as the in-app explanation: it notices when the TV's own home screen opens and opens VelaShelf instead, and it runs remote shortcuts the user sets up. Play requires a short video of the explanation and of turning the service on. Record it on a TV or the emulator: Settings › Start-up & Access › Accessibility Service › Agree › turn on VelaShelf.
10. **Store listing:**
    - Short description (80 characters at most).
    - Full description.
    - App icon: 512 × 512.
    - Feature graphic: 1024 × 500.
    - TV banner: 1280 × 720.
    - At least one TV screenshot, at 1920 × 1080.
11. **Testing:** upload the `.aab` to **Internal testing** first. Install it from Play on the Sony and check it.
12. **Production.** A new personal developer account must first run a closed test with 12 testers for 14 days before it can publish to production.

## Things a reviewer may question

- **Disable Stock Home Screen** (Device Access) switches off Google TV's home app. It's optional and asks for confirmation. If Play objects, hide it in the Play edition, the same way `BuildConfig.SIDELOAD` hides other features.
- **Your Own Streams** only plays what the user adds, after showing a notice. Keep the listing free of any channel names or logos you don't own.
