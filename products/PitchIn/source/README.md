# Trip splitter Android app

A small WebView wrapper around `../app/` (the web app). It runs fully offline.

Build on Ubuntu without the Google SDK:

    sudo apt install aapt dalvik-exchange zipalign apksigner android-sdk-platform-23
    ./build.sh

`build.sh` needs `release.keystore`, which is kept out of git. Sign updates with the same key so they install over the old app.
