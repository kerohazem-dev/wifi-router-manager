# حارس الراوتر / RouterGuard

Android app (Kotlin, no third-party libraries) to manage devices on a home Wi-Fi router:
list devices, daily time limit per device, temporary sessions, block/unblock.

Router support lives in `app/src/main/java/com/kerohazem/routerguard/adapters/`.
Each router family is one class. See the in-app "maturity" label for what is verified.
Use "تصدير تشخيص الراوتر" in the app to export raw admin pages so an adapter can be tuned to an exact model.

Build: GitHub Actions workflow `Build APK` produces `app-debug.apk` as an artifact.
