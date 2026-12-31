#!/usr/bin/env bash
# Stage the signed pair from Gradle. Never publish unsigned or mismatched builds.
set -euo pipefail
cd "$(dirname "$0")/.."
tools="${ANDROID_HOME:?Set ANDROID_HOME}/build-tools/37.0.0"
output=${1:-dist}
mkdir -p "$output"
stage=$(mktemp -d "$output/.verify-XXXXXXXX")
version=
signer=
for module in phone wear; do
    source_apk="$module/build/outputs/apk/release/$module-release.apk"
    mapping="$module/build/outputs/mapping/release/mapping.txt"
    grep -q '^# compiler: R8' "$mapping" || { echo "Missing R8 mapping for $module" >&2; exit 1; }
    info=$("$tools/aapt2" dump badging "$source_apk")
    if [[ $info == *application-debuggable* ]]; then
        echo "Refusing to package a debuggable APK" >&2
        exit 1
    fi
    identity=$(sed -n "s/^package: name='xyz[.]draumaz[.]workout' versionCode='\([0-9]*\)' versionName='\([0-9.]*\)'.*/\2+\1/p" <<<"$info")
    if [[ -z $identity || ( -n $version && $identity != "$version" ) ]]; then
        echo "Unexpected application ID or mismatched versions" >&2
        exit 1
    fi
    capability=pacepip_phone
    if [[ $module == wear ]]; then capability=pacepip_watch; fi
    resources=$("$tools/aapt2" dump resources "$source_apk")
    if [[ $resources != *"array/android_wear_capabilities"* || $resources != *"$capability"* ]]; then
        echo "Missing Wear OS capability in $module" >&2
        exit 1
    fi
    version=$identity
    name=pacepip
    if [[ $module == wear ]]; then name=pacepip-wear; fi
    apk="$stage/$name-v${version%+*}.apk"
    cp "$source_apk" "$apk"
    "$tools/zipalign" -c -P 16 4 "$apk"
    digest=$("$tools/apksigner" verify --print-certs "$apk" | sed -n 's/.*certificate SHA-256 digest: //p')
    if [[ -z $digest || ( -n $signer && $digest != "$signer" ) ]]; then
        echo "Missing or mismatched signing certificate" >&2
        exit 1
    fi
    signer=$digest
    echo "$module signer SHA-256 $signer"
done
(cd "$stage" && sha256sum *.apk > SHA256SUMS && sha256sum --check SHA256SUMS)
mv "$stage"/*.apk "$stage/SHA256SUMS" "$output/"
rmdir "$stage"
echo "Packaged $version in $output/"
