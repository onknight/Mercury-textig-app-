# How to install Mercury on your Android phone

Installing Mercury takes about 10 minutes and four steps. Android will warn you several times
along the way, and every warning is expected.

Mercury isn't on the Play Store yet, so you install it from a file (an APK). Because it reads and
sends your texts, Android treats it with extra caution. Only install a Mercury APK from this
repo's [Releases](../../../releases) page or straight from the developer.

The menu names below are from a OnePlus phone. On other phones they may differ slightly, and the
search bar at the top of Settings finds them quickly.

## Step 1: Download the file and allow the install

1. Download the latest `Mercury-x.x.apk` from [Releases](../../../releases) and open it.
2. If Android says your browser or Files app **isn't allowed to install unknown apps**, tap
   **Settings**.
3. Turn on **Allow from this source**, then tap back.
4. Tap **Install**.

## Step 2: Get past Google Play Protect

Play Protect scans every app installed from outside the Play Store, and it may show one of two
screens.

**A warning ("Unsafe app blocked" or "Scan app")**

1. Tap **More details** (or the small arrow).
2. Tap **Install anyway**.

**A hard block with only a "Got it" button**

Google blocks apps that ask for SMS access when they come from a browser, messaging app or Files
app. To get past it, pause Play Protect for a minute:

1. Open the **Play Store**, tap your profile picture, then **Play Protect**.
2. Tap the gear icon and turn off **Scan apps with Play Protect**.
3. Go back to the Mercury file and install it.
4. **Turn Scan apps with Play Protect back on right away.** Mercury stays installed.

## Step 3: Allow restricted settings

Android blocks SMS access for any app installed from a file. You'll see a box saying **"App was
denied access"** or **"Restricted setting"**. This is Android's rule, not a problem with Mercury.
To clear it, do this once:

1. Open Mercury once and tap through its first screens. When the SMS permission is refused, tap
   **OK**. The unlock option only appears after this first refusal.
2. Go to **Settings > Apps > App management > Mercury**.
3. Tap the **three dots** in the top-right corner.
4. Tap **Allow restricted settings**, and confirm with your PIN or fingerprint.

## Step 4: Give permissions and make Mercury your texting app

1. On the same Mercury screen, tap **Permissions > SMS > Allow**.
2. Open Mercury again. When it asks **"Set Mercury as your default SMS app?"**, tap **Set as
   default**. Without this, Mercury can send texts but won't receive them.
3. Allow the other requests as they come up:
    - **Contacts**, to show names and photos on the tiles
    - **Microphone**, to dictate texts by voice
    - **Notifications**, to alert you to new texts

If you missed the default-app question, go to **Settings > Apps > Default apps > SMS app** and
pick Mercury. Your existing texts stay where they are, and Mercury shows them too.

## Updating, reinstalling and fixing problems

- **Updating:** install the new APK over the old one. Your tiles, colours and settings stay. You
  may see the Play Protect warning from Step 2 again.
- **Reinstalling after an uninstall:** repeat Steps 2 to 4. Uninstalling clears the
  restricted-settings permission.
- **"App not installed" or "conflicts with an existing package":** the new file was built on a
  different computer from the old one. Uninstall Mercury, then install the new file.
- **Texts send but nothing comes in:** Mercury isn't the default SMS app. See Step 4.
- **Picture messages won't send or download:** turn on mobile data. Wi-Fi alone usually can't
  carry picture messages.
- **"Allow restricted settings" is missing from the three-dot menu:** open Mercury and try the SMS
  permission once more so Android refuses it, then look again.
