# Gambling Lock

Blocks gambling sites and locks itself on (cannot be uninstalled, reset, or
bypassed) for 1 month, 6 months, 1 year or 5 years. Android 10+.

## What it does while locked
- Local DNS filter (VPN) blocks every domain in app/src/main/assets/blocklist.txt
- Always-on VPN you cannot switch off; you cannot add other VPNs or change Private DNS
- Cannot be uninstalled, force-stopped, or have its data cleared
- Settings factory reset, safe mode, network reset, USB debugging (release build) are disabled
- Date/time is forced automatic so you cannot skip ahead to run out the clock
- Chrome's own encrypted DNS is turned off so it cannot sidestep the filter
- Survives reboots; unlocks itself ONLY after the date you picked

## Limits (be honest with yourself)
- A factory reset from the phone's recovery menu (power + volume buttons) still wipes everything.
  Hand your phone-reset know-how to nobody, and consider giving a trusted person your
  Google account password.
- Other browsers with built-in encrypted DNS (Firefox, Brave) may bypass the DNS filter.
  Uninstall them or only use Chrome.
- Only gambling domains in blocklist.txt are blocked. Add more before building.
- It protects this phone only. Self-exclude with betting operators too.

## Build
1. Install Android Studio. File > Open > this folder. Let it sync.
2. Edit app/src/main/assets/blocklist.txt if you want more sites.
3. TEST FIRST with the debug build (Run button, phone plugged in with USB debugging on).
   Debug build shows a "TEST: 5 minutes" button.
4. When happy: Build > Select Build Variant > release, then
   Build > Build Bundle(s)/APK(s) > Build APK(s). The APK is in app/build/outputs/apk/release/.

## Make it Device Owner (required, one time)
Android only allows this on a phone with no accounts, so:
1. Settings > Accounts: remove Google account and any other accounts (you can re-add them afterwards).
2. Turn on Developer options > USB debugging. On Xiaomi also enable "USB debugging (Security settings)".
3. Install the APK (`adb install app-release.apk`), do NOT open it yet.
4. Run on your computer:
   adb shell dpm set-device-owner com.gamblinglock/.AdminReceiver
   It should say "Success".
5. Open Gambling Lock, choose your time, type LOCK, confirm. Re-add your accounts.

## Test unlock
Use the 5-minute test (debug build) once. After it expires the app releases itself.
To remove the debug app afterwards: adb uninstall com.gamblinglock
