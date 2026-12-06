# Job Alert (personal)

Android app that checks freejobalert.com every ~30 min and notifies you about
"Today Updates" (new jobs) and "Closing Soon" (new entry, 1 day left, last day),
with Apply / Notification buttons.

## Get the APK (no Android Studio needed)
1. Create a free GitHub account and a new **private** repo.
2. Upload everything in this folder (keep `.github/workflows/build.yml`).
3. Repo > Actions > "Build APK" > wait ~5 min (or click "Run workflow").
4. Open the finished run > Artifacts > download `job-alert-apk`, unzip, copy `app-debug.apk` to your phone and install (allow "install unknown apps").
5. Open the app once, allow notifications, and turn off battery optimisation for it
   (Settings > Apps > Job Alert > Battery > Unrestricted) so background checks keep running.
