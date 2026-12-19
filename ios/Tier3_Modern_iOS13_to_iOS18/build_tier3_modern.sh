#!/usr/bin/env bash
# ==============================================================================
# NexPCB Pro — Firmware Tier 3 Build Script (iOS / iPadOS 13.0 - 18.0+ Universal IPA)
# Compiles C++17 223-Part SpiceEngine + Swift 5.9 Universal UI + Apple Pencil Pro Engine
# Produces Ad-Hoc Signed Sideload-Ready IPA (AltStore / Sideloadly / TrollStore / Apple Configurator)
# ==============================================================================
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
OUT_DIR="${SCRIPT_DIR}/../build/Tier3_iOS13_to_iOS18/ipa_output"
APP_DIR="${OUT_DIR}/Payload/NexPCBPro.app"
IPA_PATH="${SCRIPT_DIR}/../build/Tier3_iOS13_to_iOS18/NexPCB_Pro_Tier3_iOS13_to_iOS18_Universal.ipa"
AND_CPP="${SCRIPT_DIR}/../../android_app/app/src/main/cpp"

rm -rf "${OUT_DIR}" "${IPA_PATH}"
mkdir -p "${APP_DIR}"

SDK_PATH="$(xcrun --sdk iphoneos --show-sdk-path)"
CLANGXX_BIN="$(xcrun --sdk iphoneos --find clang++)"
SWIFTC_BIN="$(xcrun --sdk iphoneos --find swiftc)"
DEPLOY_TARGET="${IPHONEOS_DEPLOYMENT_TARGET:-13.0}"

echo "[Tier 3] Compiling C++17 Canonical SpiceEngine & C-ABI Bridge (arm64, min iOS ${DEPLOY_TARGET})..."
"${CLANGXX_BIN}" -arch arm64 -isysroot "${SDK_PATH}" -miphoneos-version-min="${DEPLOY_TARGET}" \
    -std=c++17 -stdlib=libc++ -O2 \
    -I"${SCRIPT_DIR}/../SharedCore/include" -I"${AND_CPP}" \
    -c "${SCRIPT_DIR}/../SharedCore/src/nex_spice_c_api.cpp" -o "${OUT_DIR}/nex_spice_c_api.o"
"${CLANGXX_BIN}" -arch arm64 -isysroot "${SDK_PATH}" -miphoneos-version-min="${DEPLOY_TARGET}" \
    -std=c++17 -stdlib=libc++ -O2 -I"${AND_CPP}" \
    -c "${AND_CPP}/SpiceEngine.cpp" -o "${OUT_DIR}/SpiceEngine.o"
"${CLANGXX_BIN}" -arch arm64 -isysroot "${SDK_PATH}" -miphoneos-version-min="${DEPLOY_TARGET}" \
    -std=c++17 -stdlib=libc++ -O2 -I"${AND_CPP}" \
    -c "${AND_CPP}/AvrVm.cpp" -o "${OUT_DIR}/AvrVm.o"
"${CLANGXX_BIN}" -arch arm64 -isysroot "${SDK_PATH}" -miphoneos-version-min="${DEPLOY_TARGET}" \
    -std=c++17 -stdlib=libc++ -O2 -I"${AND_CPP}" \
    -c "${AND_CPP}/NgSpiceBridge.cpp" -o "${OUT_DIR}/NgSpiceBridge.o"

libtool -static -o "${OUT_DIR}/libNexSpiceCore.a" \
    "${OUT_DIR}/nex_spice_c_api.o" "${OUT_DIR}/SpiceEngine.o" "${OUT_DIR}/AvrVm.o" "${OUT_DIR}/NgSpiceBridge.o"

echo "[Tier 3] Compiling Swift Universal iPhone/iPadOS App & Apple Pencil Pro Driver..."
"${SWIFTC_BIN}" -sdk "${SDK_PATH}" -target "arm64-apple-ios${DEPLOY_TARGET}" -O \
    -module-name NexPCBPro \
    -import-objc-header "${SCRIPT_DIR}/Sources/Bridge/NexPCBPro-Bridging-Header.h" \
    "${SCRIPT_DIR}/Sources/Pencil/NexModernPencilEngine.swift" \
    "${SCRIPT_DIR}/Sources/UI/NexModernWorkspaceViewController.swift" \
    "${SCRIPT_DIR}/Sources/App/AppDelegateAndSceneDelegate.swift" \
    "${OUT_DIR}/libNexSpiceCore.a" -lc++ \
    -framework Foundation -framework UIKit -framework WebKit -framework CoreGraphics \
    -o "${APP_DIR}/NexPCBPro"
chmod +x "${APP_DIR}/NexPCBPro"

cp "${SCRIPT_DIR}/Resources/Info.plist" "${APP_DIR}/Info.plist"
cp "${SCRIPT_DIR}/../build/Tier3_iOS13_to_iOS18/nexpcb_tier3_ios13.html" "${APP_DIR}/nexpcb_tier3_ios13.html"
cp "${SCRIPT_DIR}/../Tier1_Legacy_iOS4_to_iOS8/Resources/Icons/"*.png "${APP_DIR}/" 2>/dev/null || true

if xcrun --find actool >/dev/null 2>&1 && [ -d "${SCRIPT_DIR}/Resources/Assets.xcassets" ]; then
    echo "[Tier 3] Compiling Assets.xcassets into Assets.car..."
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
echo "[Tier 3] Built Universal IPA: ${IPA_PATH}"
ls -lh "${IPA_PATH}"
