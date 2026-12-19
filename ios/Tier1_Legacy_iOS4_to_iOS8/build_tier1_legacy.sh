#!/usr/bin/env bash
# ==============================================================================
# NexPCB Pro — Firmware Tier 1 Build Script (iOS 4.0 - 8.4.1 Universal IPA)
# Supports:
#   - Xcode 4.4 / 5.1.1 (armv6 + armv7, IPHONEOS_DEPLOYMENT_TARGET=4.0, libstdc++)
#   - Xcode 7.3 / 9.4.1 (armv7 + armv7s + arm64 fat binary, IPHONEOS_DEPLOYMENT_TARGET=6.0..8.0)
#   - Modern Xcode 15/16 CI (arm64 C89/C++98/Obj-C MRR native binary verification IPA)
# ==============================================================================
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
OUT_DIR="${SCRIPT_DIR}/../build/Tier1_iOS4_to_iOS8/ipa_output"
APP_DIR="${OUT_DIR}/Payload/NexPCBLegacy.app"
IPA_PATH="${SCRIPT_DIR}/../build/Tier1_iOS4_to_iOS8/NexPCB_Pro_Tier1_iOS4_to_iOS8_Universal.ipa"

rm -rf "${OUT_DIR}" "${IPA_PATH}"
mkdir -p "${APP_DIR}"

SDK_PATH="$(xcrun --sdk iphoneos --show-sdk-path)"
CLANG_BIN="$(xcrun --sdk iphoneos --find clang)"
CLANGXX_BIN="$(xcrun --sdk iphoneos --find clang++)"

ARCH_FLAGS=""
for CAND_ARCH in armv6 armv7 arm64; do
    for PROBE_MIN in 4.3 9.0 12.0; do
        if printf "int main(){return 0;}\n" | "${CLANG_BIN}" -arch "${CAND_ARCH}" -isysroot "${SDK_PATH}" -miphoneos-version-min="${PROBE_MIN}" -x c - -o "/tmp/nex_${CAND_ARCH}_probe" 2>/dev/null; then
            ARCH_FLAGS="${ARCH_FLAGS} -arch ${CAND_ARCH}"
            rm -f "/tmp/nex_${CAND_ARCH}_probe"
            break
        fi
    done
done
if [ -z "${ARCH_FLAGS}" ]; then
    ARCH_FLAGS="-arch arm64"
fi

DEPLOY_TARGET="${IPHONEOS_DEPLOYMENT_TARGET:-4.3}"
for CAND_MIN in "${DEPLOY_TARGET}" "6.0" "8.0" "9.0" "12.0"; do
    if printf "int main(){return 0;}\n" | "${CLANGXX_BIN}" ${ARCH_FLAGS} -isysroot "${SDK_PATH}" -miphoneos-version-min="${CAND_MIN}" -x c++ - -o /tmp/nex_t1_probe 2>/dev/null; then
        DEPLOY_TARGET="${CAND_MIN}"
        rm -f /tmp/nex_t1_probe
        break
    fi
done
rm -f /tmp/nex_t1_probe

echo "[Tier 1] Compiling ANSI C89 & C++98 SharedCore (${ARCH_FLAGS}, min iOS ${DEPLOY_TARGET})..."
"${CLANG_BIN}" ${ARCH_FLAGS} -isysroot "${SDK_PATH}" -miphoneos-version-min="${DEPLOY_TARGET}" \
    -std=c89 -O2 -I"${SCRIPT_DIR}/../SharedCore/include" \
    -c "${SCRIPT_DIR}/../SharedCore/src/NexJsonLegacy.c" -o "${OUT_DIR}/NexJsonLegacy.o"

"${CLANGXX_BIN}" ${ARCH_FLAGS} -isysroot "${SDK_PATH}" -miphoneos-version-min="${DEPLOY_TARGET}" \
    -std=c++98 -O2 -I"${SCRIPT_DIR}/../SharedCore/include" \
    -c "${SCRIPT_DIR}/../SharedCore/src/NexSpiceLegacy98.cpp" -o "${OUT_DIR}/NexSpiceLegacy98.o"

"${CLANGXX_BIN}" ${ARCH_FLAGS} -isysroot "${SDK_PATH}" -miphoneos-version-min="${DEPLOY_TARGET}" \
    -std=c++98 -O2 -I"${SCRIPT_DIR}/../SharedCore/include" \
    -c "${SCRIPT_DIR}/../SharedCore/src/nex_spice_c_api.cpp" -o "${OUT_DIR}/nex_spice_c_api.o"

echo "[Tier 1] Compiling Objective-C MRR (-fno-objc-arc) Universal UI & Capacitive Stylus Driver..."
"${CLANGXX_BIN}" ${ARCH_FLAGS} -isysroot "${SDK_PATH}" -miphoneos-version-min="${DEPLOY_TARGET}" \
    -fno-objc-arc -Wno-deprecated-declarations -O2 \
    -I"${SCRIPT_DIR}/../SharedCore/include" -I"${SCRIPT_DIR}/Sources" \
    "${SCRIPT_DIR}/Sources/main.m" \
    "${SCRIPT_DIR}/Sources/NexLegacyAppDelegate.m" \
    "${SCRIPT_DIR}/Sources/NexLegacyStylusTracker.m" \
    "${SCRIPT_DIR}/Sources/NexLegacyViewController.m" \
    "${OUT_DIR}/NexJsonLegacy.o" \
    "${OUT_DIR}/NexSpiceLegacy98.o" \
    "${OUT_DIR}/nex_spice_c_api.o" \
    -framework Foundation -framework UIKit -framework CoreGraphics \
    -o "${APP_DIR}/NexPCBLegacy"
chmod +x "${APP_DIR}/NexPCBLegacy"

cp "${SCRIPT_DIR}/Resources/Info.plist" "${APP_DIR}/Info.plist"
if [ -x /usr/libexec/PlistBuddy ]; then
    /usr/libexec/PlistBuddy -c "Set :MinimumOSVersion ${DEPLOY_TARGET}" "${APP_DIR}/Info.plist" 2>/dev/null || true
fi
cp "${SCRIPT_DIR}/../build/Tier1_iOS4_to_iOS8/nexpcb_tier1_ios4.html" "${APP_DIR}/nexpcb_tier1_ios4.html"
cp "${SCRIPT_DIR}/Resources/Icons/"*.png "${APP_DIR}/" 2>/dev/null || true
printf "APPL????" > "${APP_DIR}/PkgInfo"

find "${APP_DIR}" -name "_CodeSignature" -type d -exec rm -rf {} + 2>/dev/null || true
if command -v ldid >/dev/null 2>&1; then
    ldid -S "${APP_DIR}/NexPCBLegacy"
elif command -v codesign >/dev/null 2>&1; then
    codesign --force --sign - "${APP_DIR}"
fi

(cd "${OUT_DIR}" && zip -qry "${IPA_PATH}" Payload)
echo "[Tier 1] Built Universal IPA: ${IPA_PATH}"
ls -lh "${IPA_PATH}"
