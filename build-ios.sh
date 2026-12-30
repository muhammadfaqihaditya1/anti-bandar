#!/usr/bin/env bash
set -e
cd ~/anti-bandar
~/gradle-tmp/gradle-8.9/bin/gradle clean assembleDebug --no-daemon
cp -f app/build/outputs/apk/debug/app-debug.apk ~/storage/downloads/anti-bandar-debug.apk
echo "DONE -> ~/storage/downloads/anti-bandar-debug.apk"
