#!/usr/bin/env bash
# ==============================================================================
# NexPCB Pro — Firmware Tier 2 Build Script (iOS 9.0 - 12.5.7 Universal IPA)
# Supports fat armv7 + arm64 (on Xcode 9.4.1 / 10.1) or arm64 (on Xcode 11-16)
# ==============================================================================
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
OUT_DIR="${SCRIPT_DIR}/../build/Tier2_iOS9_to_iOS12/ipa_output"
APP_DIR="${OUT_DIR}/Payload/NexPCBClassic.app"
IPA_PATH="${SCRIPT_DIR}/../build/Tier2_iOS9_to_iOS12/NexPCB_Pro_Tier2_iOS9_to_iOS12_Universal.ipa"
AND_CPP="${SCRIPT_DIR}/../../android_app/app/src/main/cpp"

rm -rf "${OUT_DIR}" "${IPA_PATH}"
mkdir -p "${APP_DIR}"

SDK_PATH="$(xcrun --sdk iphoneos --show-sdk-path)"
CLANGXX_BIN="$(xcrun --sdk iphoneos --find clang++)"

ARCH_FLAGS="-arch arm64"
if printf "int main(){return 0;}\n" | "${CLANGXX_BIN}" -arch armv7 -isysroot "${SDK_PATH}" -miphoneos-version-min=9.0 -x c++ - -o /tmp/nex_v7_probe 2>/dev/null; then
    ARCH_FLAGS="-arch armv7 -arch arm64"
fi
rm -f /tmp/nex_v7_probe

DEPLOY_TARGET="${IPHONEOS_DEPLOYMENT_TARGET:-9.0}"
# Probe lowest deployment target supported by the active Xcode SDK linker (9.0 on Xcode <=14; 12.0 on Xcode 15/16)
if ! printf "int main(){return 0;}\n" | "${CLANGXX_BIN}" -arch arm64 -isysroot "${SDK_PATH}" -miphoneos-version-min="${DEPLOY_TARGET}" -x c++ - -o /tmp/nex_min_probe 2>/dev/null; then
    DEPLOY_TARGET="12.0"
fi
rm -f /tmp/nex_min_probe

echo "[Tier 2] Compiling C++11 Canonical 223-Part SpiceEngine & Objective-C++ WKWebView/Pencil Driver (${ARCH_FLAGS}, min iOS ${DEPLOY_TARGET})..."
"${CLANGXX_BIN}" ${ARCH_FLAGS} -isysroot "${SDK_PATH}" -miphoneos-version-min="${DEPLOY_TARGET}" \
    -std=c++11 -stdlib=libc++ -fobjc-arc -Wno-deprecated-declarations -O2 \
    -I"${SCRIPT_DIR}/../SharedCore/include" -I"${AND_CPP}" -I"${SCRIPT_DIR}/Sources" \
    "${SCRIPT_DIR}/Sources/main.mm" \
    "${SCRIPT_DIR}/Sources/NexClassicPencilDriver.mm" \
    "${SCRIPT_DIR}/Sources/NexClassicViewController.mm" \
    "${SCRIPT_DIR}/../SharedCore/src/nex_spice_c_api.cpp" \
    "${AND_CPP}/SpiceEngine.cpp" \
    "${AND_CPP}/AvrVm.cpp" \
    "${AND_CPP}/NgSpiceBridge.cpp" \
    -framework Foundation -framework UIKit -framework WebKit -framework CoreGraphics \
    -o "${APP_DIR}/NexPCBClassic"
chmod +x "${APP_DIR}/NexPCBClassic"

cp "${SCRIPT_DIR}/Resources/Info.plist" "${APP_DIR}/Info.plist"
if [ -x /usr/libexec/PlistBuddy ]; then
    /usr/libexec/PlistBuddy -c "Set :MinimumOSVersion ${DEPLOY_TARGET}" "${APP_DIR}/Info.plist" 2>/dev/null || true
fi
cp "${SCRIPT_DIR}/../build/Tier2_iOS9_to_iOS12/nexpcb_tier2_ios9.html" "${APP_DIR}/nexpcb_tier2_ios9.html"
cp "${SCRIPT_DIR}/../Tier1_Legacy_iOS4_to_iOS8/Resources/Icons/"*.png "${APP_DIR}/" 2>/dev/null || true

if xcrun --find actool >/dev/null 2>&1 && [ -d "${SCRIPT_DIR}/Resources/Assets.xcassets" ]; then
    xcrun actool "${SCRIPT_DIR}/Resources/Assets.xcassets" \
        --compile "${APP_DIR}" \
        --platform iphoneos \
        --minimum-deployment-target "${DEPLOY_TARGET}" \
        --target-device iphone --target-device ipad \
        --app-icon AppIcon \
        --output-partial-info-plist "${OUT_DIR}/assetcatalog_info.plist" >/dev/null || true
    if [ -f "${OUT_DIR}/assetcatalog_info.plist" ] && [ -x /usr/libexec/PlistBuddy ]; then
        /usr/libexec/PlistBuddy -c "Merge ${OUT_DIR}/assetcatalog_info.plist" "${APP_DIR}/Info.plist" 2>/dev/null || true
    fi
fi

printf "APPL????" > "${APP_DIR}/PkgInfo"

find "${APP_DIR}" -name "_CodeSignature" -type d -exec rm -rf {} + 2>/dev/null || true
if command -v codesign >/dev/null 2>&1; then
    codesign --force --sign - "${APP_DIR}"
fi

(cd "${OUT_DIR}" && zip -qry "${IPA_PATH}" Payload)
echo "[Tier 2] Built Universal IPA: ${IPA_PATH}"
ls -lh "${IPA_PATH}"
