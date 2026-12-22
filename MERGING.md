# Taking a new Material Files release

This app is a fork of [zhanghai/MaterialFiles](https://github.com/zhanghai/MaterialFiles). New
upstream work is merged, not copied, so it stays possible to update for as long as our changes to
shared files stay small.

## Steps

One-time setup:

    git remote add upstream https://github.com/zhanghai/MaterialFiles.git

Each update:

    git fetch upstream
    git switch -c update/upstream main
    git merge upstream/master
    ./gradlew clean assembleRelease testDebugUnitTest lintVitalRelease

Use a clean build: an incremental one has packaged a deleted layout before. Try the app on a phone
and a tablet, then merge `update/upstream` into `main`.

## Expected conflicts

- **Firebase / Crashlytics.** We removed them; nothing leaves the device. Keep our side:
  delete `app/google-services.json` and `nonfree/*Initializer.kt` again, and keep our
  `app/AppInitializers.kt`.
- **Anything else** is in a file we have edited. Keep upstream's fix and re-apply our change on top.

To see what would conflict without touching the working tree:

    git merge-tree --write-tree --name-only main upstream/master

A clean merge is not proof that it works: always build and test.

## Keeping future merges easy

- Put new features in new files. Our own packages are `adaptive`, `folderstyle`, `home`,
  `openwith`, `preview`, `selection` and `trash`.
- In an upstream file, add a call into our code instead of writing the feature there.
- Do not reformat, rename or move upstream files.
- New strings, dimensions and styles go in our own resource files (`res/values/lf_*.xml`,
  `shell.xml`), not in upstream's.
