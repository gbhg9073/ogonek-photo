#!/bin/bash
# Сборка в WSL2 (дистрибутив AndroidEmu): копия проекта на диске Linux, там же Gradle и Android SDK.
# wsl -d AndroidEmu -u root -- bash /mnt/c/Users/asrock/Documents/PhotoSweep/android/tools.sh assembleDebug
set -e
SRC=/mnt/c/Users/asrock/Documents/PhotoSweep/android/
DST=/root/ogonek/
mkdir -p $DST
rsync -a --delete --exclude build --exclude .gradle --exclude local.properties --exclude .kotlin $SRC $DST
cd $DST
export ANDROID_HOME=/opt/android
export PATH=$PATH:/opt/android/platform-tools
echo "sdk.dir=/opt/android" > local.properties

chmod +x gradlew
./gradlew --console=plain "$@"
