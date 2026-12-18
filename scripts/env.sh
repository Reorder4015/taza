# Source this before running Gradle by hand:  source scripts/env.sh
_root="$(cd "$(dirname "${BASH_SOURCE[0]:-${(%):-%x}}")/.." && pwd)"
[ -d "$_root/.toolchain/jdk" ] && export JAVA_HOME="$_root/.toolchain/jdk/Contents/Home"
[ -d "$_root/.toolchain" ] && export GRADLE_USER_HOME="$_root/.toolchain/gradle-home"
export ANDROID_HOME="${ANDROID_HOME:-/opt/homebrew/share/android-commandlinetools}"
