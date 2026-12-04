# Bot and Android versions live in separate files, build number from git short commit hash

bot_version := `cat VERSION-BOT`
android_version := `cat VERSION-ANDROID`
app_build := `git rev-parse --short HEAD 2>/dev/null || echo unknown`
bot_dev_version := bot_version + "-" + app_build
image := "tinyops/multiverse-bot"
android_keystore := env_var_or_default("ANDROID_KEYSTORE_PATH", env_var("HOME") + "/.android-signing/multiverse-release.jks")
android_key_alias := env_var_or_default("ANDROID_KEY_ALIAS", "multiverse")
android_keychain_service := "ru.tinyops.android.multiverse.signing"

default:
    @just --list

bump-deps:
    go get -u ./...
    go mod tidy

########################################
# LINT & TEST
########################################

lint: lint-backend lint-android

lint-backend:
    golangci-lint run ./...

# Ktlint and detekt only need a JDK. The Android SDK unlocks :app tasks too.
lint-android:
    #!/usr/bin/env bash
    set -euo pipefail

    tasks=(ktlintCheck detekt)
    sdk="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}"
    if [[ -n "$sdk" && -d "$sdk" ]] || [[ -f android/local.properties ]]; then
        tasks+=(lintDebug)
    else
        echo "Android SDK not found, running ktlint and detekt only"
    fi

    cd android && ./gradlew --max-workers=2 "${tasks[@]}"

test name="./...":
    go test -v -race {{ name }}

build: lint test
    go build -ldflags="-X main.Version={{ bot_version }} -X main.Build={{ app_build }}" -o bin/multiverse-bot ./cmd/bot

########################################
# ANDROID
########################################

test-android:
    cd android && ./gradlew --max-workers=2 testDebugUnitTest :core:domain:test :core:usecase:test

build-android:
    cd android && ./gradlew --max-workers=2 assembleDebug

# Install the debug build on the single device connected over USB
deploy-android: build-android
    #!/usr/bin/env bash
    set -euo pipefail

    adb=""
    for sdk in "${ANDROID_HOME:-}" "${ANDROID_SDK_ROOT:-}"; do
        if [[ -n "$sdk" && -x "$sdk/platform-tools/adb" ]]; then
            adb="$sdk/platform-tools/adb"
            break
        fi
    done
    if [[ -z "$adb" ]]; then
        adb="$(command -v adb || true)"
    fi
    if [[ -z "$adb" ]]; then
        echo "adb not found, set ANDROID_HOME or add platform-tools to PATH" >&2
        exit 1
    fi

    devices=()
    while read -r serial state; do
        if [[ "$state" == "device" ]]; then
            devices+=("$serial")
        fi
    done < <("$adb" devices | tail -n +2)

    if (( ${#devices[@]} == 0 )); then
        echo "no device connected over USB" >&2
        "$adb" devices >&2
        exit 1
    fi
    if (( ${#devices[@]} > 1 )); then
        echo "multiple devices connected, refusing to install:" >&2
        printf '  %s\n' "${devices[@]}" >&2
        echo "disconnect all but one device and retry" >&2
        exit 1
    fi

    apk="android/app/build/outputs/apk/debug/app-universal-debug.apk"
    if [[ ! -f "$apk" ]]; then
        echo "missing $apk, run just build-android first" >&2
        exit 1
    fi

    "$adb" -s "${devices[0]}" install -r "$apk"
    # Precompile debug APK ahead-of-time so ART does not stutter in interpreter/JIT mode on launch.
    "$adb" -s "${devices[0]}" shell cmd package compile -m speed -f ru.tinyops.android.multiverse

# Save Android keystore and key passwords into macOS Keychain (run once)
store-android-signing:
    #!/usr/bin/env bash
    set -euo pipefail

    if [[ ! -f "{{ android_keystore }}" ]]; then
        echo "Keystore not found at {{ android_keystore }}" >&2
        exit 1
    fi

    read -rsp "Keystore password: " store_pass
    echo ""
    read -rsp "Key password: " key_pass
    echo ""

    security add-generic-password -U -a "${USER}-store" -s "{{ android_keychain_service }}" -w "$store_pass"
    security add-generic-password -U -a "${USER}-key" -s "{{ android_keychain_service }}" -w "$key_pass"
    unset store_pass key_pass
    echo "Saved signing passwords to macOS Keychain."

# Build signed release APK using credentials from macOS Keychain
release-android: lint-android test-android
    #!/usr/bin/env bash
    set -euo pipefail

    if [[ ! -f "{{ android_keystore }}" ]]; then
        echo "Missing keystore at {{ android_keystore }}" >&2
        exit 1
    fi

    osascript -e 'display dialog "Confirm signed release APK build for {{ android_version }} ({{ app_build }})?" with title "Android Release Signing" buttons {"Cancel", "Sign"} default button "Sign"' >/dev/null

    export ANDROID_KEYSTORE_PATH="{{ android_keystore }}"
    export ANDROID_KEY_ALIAS="{{ android_key_alias }}"
    export ANDROID_KEYSTORE_PASSWORD
    export ANDROID_KEY_PASSWORD
    ANDROID_KEYSTORE_PASSWORD="$(security find-generic-password -a "${USER}-store" -s "{{ android_keychain_service }}" -w)"
    ANDROID_KEY_PASSWORD="$(security find-generic-password -a "${USER}-key" -s "{{ android_keychain_service }}" -w)"

    trap 'unset ANDROID_KEYSTORE_PASSWORD ANDROID_KEY_PASSWORD' EXIT

    cd android && ./gradlew --max-workers=2 assembleRelease

########################################
# DEV
########################################

run:
    go run ./cmd/bot

start-dev-image:
    docker compose -f docker-compose.yml up -d --build --force-recreate

stop-dev-image:
    docker compose down

########################################
# RELEASE
########################################

build-release-image: lint test
    docker build --progress=plain --platform=linux/amd64 \
        --build-arg VERSION={{ bot_version }} \
        --build-arg BUILD={{ app_build }} \
        -t {{ image }}:{{ bot_version }} -t {{ image }}:latest .

release: build-release-image
    docker push {{ image }}:{{ bot_version }}
    docker push {{ image }}:latest

# Run the {BOT VERSION} image on the server (compose must use ${IMAGE_TAG:-latest})
deploy:
    ssh kaiman 'cd /opt/multiverse-bot && export IMAGE_TAG={{ bot_version }} && docker compose pull && docker compose down && docker compose up -d'

########################################
# DEV RELEASE
########################################

# Build and push {BOT VERSION}-{GIT SHORT HASH} image without touching latest
release-dev: lint test
    docker build --progress=plain --platform=linux/amd64 \
        --build-arg VERSION={{ bot_dev_version }} \
        --build-arg BUILD={{ app_build }} \
        -t {{ image }}:{{ bot_dev_version }} .
    docker push {{ image }}:{{ bot_dev_version }}

# The dev image is amd64-only, so the pull pins the platform to work on arm64 hosts.
# Point latest at the {BOT VERSION}-{GIT SHORT HASH} image and run it on the server
deploy-dev:
    docker pull --platform=linux/amd64 {{ image }}:{{ bot_dev_version }}
    docker tag {{ image }}:{{ bot_dev_version }} {{ image }}:latest
    docker push {{ image }}:latest
    ssh kaiman 'cd /opt/multiverse-bot && export IMAGE_TAG={{ bot_dev_version }} && docker compose pull && docker compose down && docker compose up -d'
