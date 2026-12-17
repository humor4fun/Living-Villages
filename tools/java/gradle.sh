#!/usr/bin/env bash
set -euo pipefail
root_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
if [[ -z "${JAVA_HOME:-}" && -d "$root_dir/.build-cache/toolchains" ]]; then
    for candidate in "$root_dir"/.build-cache/toolchains/jdk-21*; do
        if [[ -x "$candidate/bin/java" ]]; then export JAVA_HOME="$candidate"; break; fi
    done
fi
export GRADLE_USER_HOME="${GRADLE_USER_HOME:-$root_dir/.build-cache/gradle}"
root_dir="${LV_NATIVE_PROJECT:-$root_dir}"
cd "$root_dir/java"
if [[ -n "${LV_NATIVE_GRADLE:-}" ]]; then
    exec bash "$LV_NATIVE_GRADLE" "$@"
elif [[ -f "$root_dir/.build-cache/toolchains/gradle-8.12.1/bin/gradle" ]]; then
    exec bash "$root_dir/.build-cache/toolchains/gradle-8.12.1/bin/gradle" "$@"
elif [[ -f ./gradlew ]]; then
    exec bash ./gradlew "$@"
else
    echo "Run the Gradle 8.12.1 wrapper with a Java 21 JDK. See docs/JAVA_EDITION.md." >&2
    exit 1
fi
