MangaNest - Saikou-style AniList airing notifications (merge patch)

CONTENTS
This is a PATCH ZIP, not a full project replacement. It contains only the 10
changed/new project files needed for the airing-notification integration.

HOW TO MERGE
1. Make a backup or commit your current MangaNest project.
2. Extract this ZIP.
3. Copy the contents of MangaNest-main/ into the root of your existing
   MangaNest-main project, allowing the listed files to be replaced/added.
4. Do NOT replace your whole project with this ZIP.
5. Open the project in Android Studio and Sync Gradle.
6. Install/run the app, sign in to AniList, open the Notifications inbox,
   enable Anime notifications, and grant Android's notification permission.
7. Use Check now once to fetch the initial AniList airing schedule.

BEHAVIOUR
- Reads nextAiringEpisode.episode and nextAiringEpisode.airingAt from AniList.
- Persists schedules in an isolated SQLite database named airing_schedule.db.
- Reconciles changed timestamps and avoids repeat delivery for the same airing.
- Uses AlarmManager for the next due episode and WorkManager for refreshes.
- Restores alarms after device reboot or app package replacement.
- Keeps MangaNest's existing notification inbox, anime detail deep-link and
  manga chapter notification flow.
- First schedule fetch is queued on app launch; periodic refresh is every 3h,
  with AniList schedule refresh throttled to 6h.

IMPORTANT ANDROID REQUIREMENTS
- Android 13+ requires POST_NOTIFICATIONS permission. Grant it in the app's
  Notifications screen. Also ensure notifications are enabled for MangaNest
  in Android system settings.
- Android 12+ may require exact-alarm special access for exact timing. This
  patch falls back to setAndAllowWhileIdle when exact-alarm access is absent;
  Android may delay inexact alarms under battery/doze restrictions.
- WorkManager needs network connectivity and an authenticated AniList token.
- Force-stopping the app can prevent Android from running scheduled work until
  the app is launched again.

VALIDATION
The source files and manifest were checked for merge consistency and the XML
manifest was parsed. A full Gradle assembleDebug could not be run here because
the wrapper needs Gradle 8.14.7 from services.gradle.org, which was unreachable
in this environment. Please run :app:assembleDebug in Android Studio and test
on a physical Android device; do not treat this patch as device-verified.
