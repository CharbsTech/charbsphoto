# CharbsPhoto setup and development guide

An independent launcher activity for the landscape 1280×800 Uhale. It supports Android Home selection without system privileges, Google components or changes to com.zeasn.frame.

## Design

A Java activity owns playback, touch controls and configuration. A dedicated scanner streams folder entries and publishes batches while a second worker reads and decodes images. Playback can begin before scanning finishes. A 45-second inactivity check cancels stalled scans. Partial scans retain playable entries and refresh after five minutes. A shuffled deck combines server/share/folder sources. An app-private temporary file permits EXIF and bounds inspection without holding compressed originals in memory. Two views crossfade. No permanent photo library is copied. Network failures trigger retries while Android manages Wi-Fi association.

Use a NAS account restricted to read-only on each photo share. Use a trusted LAN and SMB2 enabled on the NAS. Configure jcifs-ng for SMB202 through SMB210 and require signing. SMB1 is disabled. This does not encrypt photo traffic. Keep credentials out of URLs and logs. AndroidKeyStore AES-GCM protects the saved password. One account serves all configured folders. A local atomic JSON file stores unique server/share and share-relative paths independently of credentials. Document picker import merges entries. Export writes only to a user-selected document. Shared automatic NAS writes are outside this MVP.

## Default Home and recovery

Press Home or run `adb shell input keyevent 3` after installation. If prompted, choose CharbsPhoto and **Always**. Android can now open the slideshow directly before the delayed receiver runs. The manufacturer logo and Android boot animation are independent of Home. Opening the activity records the current boot ID and cancels the fallback alarm.

To restore Uhale, first uncheck **Start at boot** in CharbsPhoto and save. Open **Settings → Android Home app** in CharbsPhoto or use the command below. Select the radio button beside Uhale and press Home. If Android asks again, select Uhale and **Always**. The Wi-Fi settings shortcut in CharbsPhoto also works without the OEM launcher.

    adb shell am start -a android.settings.HOME_SETTINGS
    adb shell input keyevent 3

Check the saved choice with `adb shell dumpsys package preferred-xml`. If the app is inaccessible, open Android Home settings through ADB and disable the fallback receiver as described below. Restore Uhale before uninstalling.

### Delayed fallback

BOOT_COMPLETED schedules a one-shot elapsed-time alarm after 45 seconds to leave the OEM launcher time to finish. The user must open the installed app once. On the tested 102KZ, BackgroundManagerService explicitly filtered that broadcast. The app also listens for Android USER_PRESENT during the first five minutes, compares the Linux boot ID with the last observed ID and schedules just one launch at 55 seconds of uptime or five seconds after USER_PRESENT, whichever is later. Opening the app manually cancels any pending alarm. This gives Uhale time to finish. No polling service is used. Turn off Start at boot in Settings to disable both receiver paths. Home selection is independent. Other firmware may behave differently.

## Build on Apple Silicon

Use a JDK 25 shell with java, javac, keytool and unzip on PATH. From this directory run

    bash scripts/setup-sdk.sh
    ./gradlew assembleDebug

Gradle resolves Java libraries and drives the SDK tools directly. javac uses the API 23 boot classpath. Keep the generated .tools/debug.jks private and retain it for upgrades.

## Install and operate

With USB debugging authorized and one device attached, run

    adb devices -l
    adb shell getprop ro.build.version.sdk
    adb shell getprop ro.product.cpu.abi
    adb install -r build/CharbsPhoto.apk
    adb shell am start -W -n photo.charbs/.Main

Enter the NAS IP or DNS name, share name, username and password. Browse or type a relative folder. Select **Add folder** for each source, then **Save and play**. A blank folder includes the whole share. A blank password on subsequent saves reuses the saved password. Only configure trusted hosts. Tap the image to pause. Hide advances while paused. Restore from Settings → Hidden photos. Import expects a JSON array such as `["nas/photos/Family/Beach.jpg"]`. Keep the same host spelling and folder case. Changing IP, share, path or filename changes the identifier. Use a separate destination for exports. Android's document picker may be absent on OEM firmware.

To inspect or back up the local exclusions after the first hide on a local debug build

    adb exec-out run-as photo.charbs cat files/excluded-photos.json > excluded-photos.json

To test boot, launch once, enable Start at boot and save. Avoid force-stopping before reboot.

    adb reboot
    adb wait-for-device
    adb logcat -v time CharbsPhoto:I ActivityManager:I AndroidRuntime:E '*:S'

With CharbsPhoto selected as Home, expect a HOME launch of photo.charbs/.Main and no delayed launch. Run `bash tests/boot.sh` to reboot and sample foreground focus automatically. Check focus again after two minutes with `adb shell dumpsys window windows | grep mCurrentFocus`. To disable the fallback receiver independently of the settings screen or restore it

    adb shell pm disable-user --user 0 photo.charbs/.Boot
    adb shell pm enable photo.charbs/.Boot

Uninstalling CharbsPhoto deletes its local settings and exclusions. Leave the OEM package enabled.

## Preferred photos

Tap the photo to pause, then tap **☆ Prefer**. Tap **★ Preferred** to remove it. In Settings, enter a number in **Show a preferred photo every** and tap **Save and play**. The default of 10 gives nine regular slides followed by one preferred photo. Choose 2 to alternate, 1 for preferred only or 0 for regular only. The previous slider setting converts to the nearest whole interval.

If either pool is empty, the other fills in. A small pool will repeat more often. Failed reads, Previous and replaying already visited slides with Next do not advance the mix.

Starred IDs under currently selected folders are added even outside the 30,000-photo sample. Hidden photos stay out until restored. Unreadable photos are skipped until the next scan. Files that move or disappear cannot be matched to their old paths.

New selections favor unseen photos, then the least recently shown. The app remembers up to 60,000 distinct selections in memory across scans and saves the last 512 new slide IDs and mix position in app-private storage across restarts. Navigation keeps up to 100 slides. Clearing app data or uninstalling removes this history. Only exclusions are transferred in the JSON file.

Run `bash tests/rotation.sh` with a JDK to exercise interval selection, history, source boundaries, large libraries and refreshes without a device.

## Device integration check

With Python 3 and the SDK setup and Gradle build above, the test uses a separate app sandbox and generated images. No NAS login is required.

    python3 -m venv .tools/testenv
    .tools/testenv/bin/pip install impacket==0.13.1 Pillow
    bash package.sh test
    bash tests/run.sh
    adb uninstall photo.charbs.check

Expect instrumentation code -1 and OK results. The test needs USB reverse port 1445. The local test fixture is only for development.


## Constraints and verification

- Verified on a USB-attached 102KZ, SDK 23, armeabi-v7a. Local assembleDebug builds use a development key. Release APKs disable debugging. ADB access with run-as can read local files. Use trusted debugging hosts only.
- The Java client is jcifs-ng 2.1.10. The test server offers SMB 2.0.2. The app intentionally caps negotiation at 2.1. SMB3-only and encryption-required shares are unsupported. The installed build displayed a photo using the saved NAS settings while scanning continued. Keep signing enabled. The test server uses an isolated copy of Impacket 0.13.1 with optional padding omitted on the last response. Its default padding caused signature validation failure during session setup. Android 6 also required keeping enum reflection methods in R8.
- The integration test uses a separate package to verify AndroidKeyStore, browsing, recursive signed reads from overlapping sources, EXIF orientation 6, PNG decoding, exclusion persistence, two-second playback, pause, hide, undo, preferred toggling and interval selection and restoring playback memory. It does not exercise the system document picker or test an actual Wi-Fi outage.
- Playback uses a two-image memory cache and one temporary file. JPEG, PNG and static WebP are supported, up to 64 MiB per photo. The decoder samples to about 3.2 MP or less. Recursive scanning skips dot entries and reparse points and visits folders in randomized order, stopping at 10,000 directories or five failed directories. Reservoir sampling retains up to 30,000 paths while continuing through later entries. Background scanning may take longer on large shares. Directory entries are streamed, with folder names retained for traversal. A successful scan, including a capped scan, refreshes every 30 minutes. Ordinary photos outside the sample may enter a later scan. Active, non-hidden preferred photos remain eligible independently of the sample. Android manages Wi-Fi reconnection. Network errors retry in the app. The night schedule dims the panel and hides images, leaving touch controls available.
- For a manual acceptance check, select two folders with a shared subfolder. Test previous and next, fit and fill, clock, and an overnight dim interval. Hide a photo, restart, export exclusions, restore the photo and import twice. Confirm it stays hidden once. Temporarily disconnect the NAS and restore it. Confirm playback returns and the NAS files and timestamps remain unchanged.

### 102KZ boot test, 2026-12-27

The firmware blocked BOOT_COMPLETED and a trial persisted service. Before Android Home support, the initial build used the USER_PRESENT fallback from System UI. The event arrived at 32.22 seconds of uptime. Uhale had focus at 50.8 seconds, Fotoo at 56–82 seconds, and Android started CharbsPhoto at 85 seconds. Its window was visible at 86.69 seconds and remained focused through the final check at 123.51 seconds. This boot opened the configuration screen with no NAS configured. Existing Uhale, Fotoo and Launch on Boot settings were unchanged.

## Photo framing

Choose Settings → Default photo display → Save and play. Fit shows the complete image. Fill crops centrally to cover the screen. Smart Fit crops only landscape photos that retain more than 95% of their area. Blurred background keeps the complete photo over a dimmed, softened center crop generated on the decode worker. The existing Fit or Fill choice carries over on upgrade.

Tap to pause. Use Fill frame or Fit photo at top left to remember a local override for this photo. Use default removes that override. These choices use the same source-relative IDs as Preferred, stay local, and never change originals.

### Starting without Fotoo

Launch on Boot was opening Fotoo twice. To keep both installed with their data intact but stop them from starting automatically, use

    adb shell am force-stop news.androidtv.launchonboot
    adb shell am force-stop com.bo.fotoo

Opening an app again clears its stopped state. Opening Launch on Boot can reactivate its previous Fotoo configuration. CharbsPhoto can serve as Home independently of these apps.


### Home launcher test

After selecting CharbsPhoto as Home on the 102KZ, Android launched the app directly. It had focus by 26 seconds of uptime. The initial network request failed while Wi-Fi was starting. The retry displayed a photo and the scan reached the 30,000-photo cap with zero reported issues. No Uhale activity appeared in the reboot log.

## Release process

Use a trusted local checkout. Set the version name and increment the version code in AndroidManifest.xml for each update. The maintainer keeps the PKCS12 signing key and password outside version control at .tools/release.p12 and .tools/release.pass. Keep encrypted backups of both. To create your own signing identity for a fork, use a new checkout, ensure those files do not exist and run these commands once.

    umask 077
    openssl rand -hex 32 > .tools/release.pass
    keytool -genkeypair -keystore .tools/release.p12 -storetype PKCS12 -storepass:file .tools/release.pass -alias release -keyalg RSA -keysize 3072 -validity 15000 -dname CN=MyFrame

Build with `./gradlew assembleRelease`. Publish build/CharbsPhoto-release.apk, build/SHA256SUMS and the exact [jcifs-ng source archive](https://repo.maven.apache.org/maven2/eu/agno3/jcifs/jcifs-ng/2.1.10/jcifs-ng-2.1.10-sources.jar) with the matching tag. See [third-party notices](../NOTICE.md). GitHub Actions builds debug artifacts and the device test APK. Sign public releases locally.

Installing a build with a different signing key over the same package will fail. Switch Home back to the stock launcher before removing any build. Export exclusions first. Uninstalling clears local settings, login, display preferences and preferred photos.
