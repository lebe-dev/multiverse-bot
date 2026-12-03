# Version from VERSION file, build number from git short commit hash

app_version := `cat VERSION`
app_build := `git rev-parse --short HEAD 2>/dev/null || echo unknown`
dev_version := app_version + "-" + app_build
image := "tinyops/multiverse-bot"

default:
    @just --list

bump-deps:
    go get -u ./...
    go mod tidy

########################################
# LINT & TEST
########################################

lint:
    golangci-lint run ./...

test name="./...":
    go test -v -race {{ name }}

build: lint test
    go build -ldflags="-X main.Version={{ app_version }} -X main.Build={{ app_build }}" -o bin/multiverse-bot ./cmd/bot

########################################
# ANDROID
########################################

lint-android:
    cd android && ./gradlew --max-workers=2 ktlintCheck detekt lintDebug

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
        --build-arg VERSION={{ app_version }} \
        --build-arg BUILD={{ app_build }} \
        -t {{ image }}:{{ app_version }} -t {{ image }}:latest .

release: build-release-image
    docker push {{ image }}:{{ app_version }}
    docker push {{ image }}:latest

# Run the {VERSION} image on the server (compose must use ${IMAGE_TAG:-latest})
deploy:
    ssh kaiman 'cd /opt/multiverse-bot && export IMAGE_TAG={{ app_version }} && docker compose pull && docker compose down && docker compose up -d'

########################################
# DEV RELEASE
########################################

# Build and push {VERSION}-{GIT SHORT HASH} image without touching latest
release-dev: lint test
    docker build --progress=plain --platform=linux/amd64 \
        --build-arg VERSION={{ dev_version }} \
        --build-arg BUILD={{ app_build }} \
        -t {{ image }}:{{ dev_version }} .
    docker push {{ image }}:{{ dev_version }}

# The dev image is amd64-only, so the pull pins the platform to work on arm64 hosts.
# Point latest at the {VERSION}-{GIT SHORT HASH} image and run it on the server
deploy-dev:
    docker pull --platform=linux/amd64 {{ image }}:{{ dev_version }}
    docker tag {{ image }}:{{ dev_version }} {{ image }}:latest
    docker push {{ image }}:latest
    ssh kaiman 'cd /opt/multiverse-bot && export IMAGE_TAG={{ dev_version }} && docker compose pull && docker compose down && docker compose up -d'
