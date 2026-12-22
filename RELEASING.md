# Releasing

Pushing a tag `v<versionName>` builds a signed APK and attaches it, with its SHA-256, to a
GitHub release.

## One-time setup: the signing key

Android only installs an update over the app if it is signed with the same key. The copies
installed by hand so far use this PC's debug keystore
(`%USERPROFILE%\.android\debug.keystore`, password `android`, alias `androiddebugkey`).

- **Keep using it** to update the installed app and keep its settings. Back the file up: if it is
  lost, the app has to be uninstalled once.
- **Or make your own key** (safer, but uninstall the app once):
  `keytool -genkeypair -v -keystore liquidfiles.jks -alias liquidfiles -keyalg RSA -keysize 4096 -validity 10000`

Never commit a keystore. Add four repository secrets (PowerShell; the last three ask for the value):

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("$env:USERPROFILE\.android\debug.keystore")) | gh secret set KEYSTORE_BASE64 -R OWNER/LiquidFiles
gh secret set KEYSTORE_PASSWORD -R OWNER/LiquidFiles
gh secret set KEY_ALIAS -R OWNER/LiquidFiles
gh secret set KEY_PASSWORD -R OWNER/LiquidFiles
```

Always pass `-R`: this clone also knows the upstream repository.

## Each release

1. In `app/build.gradle`, raise `versionCode` (never reuse or lower it) and set `versionName`.
2. Commit and push.
3. `git tag v<versionName>` then `git push origin v<versionName>`.

## Downloading

The repository is private, so sign in to GitHub on the phone and open the repository's Releases
page, or on a PC: `gh release download v<versionName> -R OWNER/LiquidFiles`. Check the file with
`Get-FileHash <apk>` against the `.sha256` file.

## Before tagging

- Install on the phone and the tablet.
- Copy a path, try drag-select in list and grid, copy and move a test file.
