# Publishing a release

Every release needs to be signed with **the same key**. Android only installs an update over an
older version when both were signed with the same key. If the key changes, people have to
uninstall Mercury first, which also clears their tiles.

## One-time: create your signing key

1. In Android Studio, choose **Build > Generate Signed App Bundle or APK > APK > Next**.
2. Under Key store path, click **Create new…**. Save it **outside this repo folder**, for example
   `Documents\Keys\onknight-mercury.jks`.
3. Pick a password and fill in the name fields. Set Validity to 25+ years.
4. **Back up the .jks file and both passwords** in Vaultwarden or a similar password manager. If
   you lose them, you can never publish an update that installs over an existing one.

The `.gitignore` already keeps `.jks` and `.keystore` files out of Git.

## Each release

1. In `app/build.gradle`, raise `versionCode` by 1 and set `versionName` (e.g. `"1.3"`).
2. Add the changes to `CHANGELOG.md`.
3. Choose **Build > Generate Signed App Bundle or APK > APK**, pick your key, choose **release**,
   and click **Create**. The APK is saved in `app/release/`.
4. Rename it to `Mercury-1.3.apk`.
5. On GitHub, go to **Releases > Draft a new release**. Create the tag `v1.3`, paste that
   version's changelog entry, attach the APK, and click **Publish release**.

People who already have Mercury can then install the new APK over the old one.
