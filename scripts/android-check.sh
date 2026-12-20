#!/usr/bin/env bash
# Gate local do Android: replica o job "android (APK)" do CI antes do push.
# Uso: scripts/android-check.sh
# Toolchain esperado (fora do repo): $MP_ANDROID_TOOLCHAIN ou
# ~/workspace/android-toolchain com jdk/, gradle-9.3.1/, sdk/, gradle-home/.
# Sem isso, usa java/gradle do PATH e ANDROID_HOME do ambiente.
set -euo pipefail
cd "$(dirname "$0")/../apps/android-native"
TC="${MP_ANDROID_TOOLCHAIN:-$HOME/workspace/android-toolchain}"
if [ -x "$TC/jdk/bin/java" ]; then export JAVA_HOME="$TC/jdk"; fi
if [ -d "$TC/sdk" ]; then export ANDROID_HOME="$TC/sdk" ANDROID_SDK_ROOT="$TC/sdk"; fi
if [ -d "$TC/gradle-home" ]; then export GRADLE_USER_HOME="$TC/gradle-home"; fi
GRADLE="${MP_GRADLE:-$TC/gradle-9.3.1/bin/gradle}"
[ -x "$GRADLE" ] || GRADLE=gradle
# preferIPv4Stack: neste ambiente o loopback IPv6 do Java quebra a conversa
# cliente<->daemon do Gradle (broken pipe); IPv4 resolve.
export GRADLE_OPTS="-Djava.net.preferIPv4Stack=true ${GRADLE_OPTS:-}"
echo "sdk.dir=${ANDROID_HOME:-}" > local.properties
"$GRADLE" :app:testDebugUnitTest :app:assembleRelease --no-daemon \
  -Dorg.gradle.jvmargs="-Xmx2g -Dfile.encoding=UTF-8 -Djava.net.preferIPv4Stack=true"
