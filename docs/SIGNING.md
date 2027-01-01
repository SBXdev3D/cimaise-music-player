# Signing key guide

Android only installs an update signed with the same key as the app already on the phone. Until now, the releases of Cimaise were debug builds. This guide creates the real key, builds the signed app and moves your phone to it.

You need a computer with a recent [Android Studio](https://developer.android.com/studio) and this project, and your phone. You do steps 1 to 3 only once.

**Never put the key or its password in the repository, an issue, a chat or an e-mail.**

## 1. Get the latest code

- [ ] Open the project in Android Studio, switch to the `main` branch, then choose **Git > Pull**.

If the project is not on the computer yet, choose **File > New > Project from Version Control** and enter `https://github.com/SBXdev3D/cimaise-music-player.git`.

## 2. Create the key

- [ ] Choose **Build > Generate Signed App Bundle or APK**, then **APK**, then **Next**.
- [ ] Under **Key store path**, click **Create new** and fill in:

| Field | Value |
| --- | --- |
| Key store path | A file named `cimaise.jks`, in a private folder **outside** the project |
| Password | A long new one, the same for the key store and the key |
| Alias | `cimaise` |
| Validity | 30 years |
| First and last name | `SBXDev`. Anyone who has the app can see it. The other fields can stay empty |

- [ ] Click **OK**, and leave the window open for step 4.

## 3. Keep the key safe

- [ ] Copy `cimaise.jks` to a second place, such as a USB stick kept at home.
- [ ] Save the password in a password manager.

If you lose either one, people who installed the app from GitHub can't be given updates any more: they would have to remove it and install it again.

## 4. Build the signed app

- [ ] Click **Next**, choose **release**, then **Create**.
- [ ] When Android Studio says that it is done, click **locate** to find the APK.
- [ ] Rename it with its version, such as `cimaise-0.17.0.apk`. The version is `cimaise.version` in `gradle.properties`.

## 5. Move your phone to the signed app

The signed app installs next to the current one, with nothing in it. Do this in order:

- [ ] In the **current** app: **Settings > Save a backup**.
- [ ] Copy the signed APK to the phone, install it, open it and allow access to your music.
- [ ] In the **new** app: **Settings > Restore a backup**, and choose the file.
- [ ] Check your listening history, favourite tracks and saved playlists.
- [ ] Only then, uninstall the old app.
- [ ] If you use them, turn on the automatic backup and add the widget again.

Both apps look the same. To tell them apart, the new one has no listening history until you restore the backup.

## 6. Publish it

- [ ] On GitHub, open **Releases** and edit the release of the same version.
- [ ] Remove its old APK, attach the signed one, and save.

To check the signature, run this with the `apksigner` of the Android SDK (in `build-tools`). The name after `CN=` must be the one from step 2, not `Android Debug`:

```sh
apksigner verify --print-certs cimaise-0.17.0.apk
```

## For each later version

1. Pull `main`.
2. Choose **Build > Generate Signed App Bundle or APK > APK**, and the same `cimaise.jks`.
3. Create a release with the tag `v` and the version, on `main`, and attach the APK.

The app then updates in place and keeps its data. The version must be higher than the last one.

## Without Android Studio

On a Mac or Linux, with JDK 17 or later and the Android SDK (`ANDROID_HOME` set), create the key once. It asks for the password:

```sh
keytool -genkeypair -keystore ~/cimaise.jks -alias cimaise -keyalg RSA -keysize 4096 -validity 10950
```

Then, in the folder of the project, build with it:

```sh
printf 'Password: '; read -rs CIMAISE_KEYSTORE_PASSWORD; echo
export CIMAISE_KEYSTORE_PASSWORD CIMAISE_KEYSTORE="$HOME/cimaise.jks" CIMAISE_KEY_ALIAS=cimaise
./gradlew assembleRelease    # app/build/outputs/apk/release/app-release.apk
```

## Let GitHub sign

GitHub makes a release after each merge to `main`. Without the key, it is a debug build with a key of its own, different each time, which cannot be installed over the version on your phone. With these secrets, each release updates the one before.

1. Get the key as text, in the folder that holds it:
   - Windows, in PowerShell: `[Convert]::ToBase64String([IO.File]::ReadAllBytes("$PWD\cimaise.jks")) | Set-Clipboard`. It is then ready to paste
   - Mac: `base64 -i cimaise.jks | pbcopy`. It is then ready to paste
   - Linux: `base64 -w0 cimaise.jks`
2. In the repository, under **Settings > Secrets and variables > Actions**, add three secrets: `CIMAISE_KEYSTORE_BASE64` (that text), `CIMAISE_KEYSTORE_PASSWORD` and `CIMAISE_KEY_ALIAS` (`cimaise`).
3. Delete the text from anywhere else you put it.
