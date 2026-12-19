// swift-tools-version: 5.9
import PackageDescription

let package = Package(
    name: "NexPCBProCore",
    platforms: [
        .iOS(.v13),
        .macCatalyst(.v14)
    ],
    products: [
        .library(name: "NexSpiceCoreC", targets: ["NexSpiceCoreC"])
    ],
    targets: [
        .target(
            name: "NexSpiceCoreC",
            path: "..",
            sources: [
                "SharedCore/src/nex_spice_c_api.cpp",
                "SharedCore/src/NexJsonLegacy.c",
                "../android_app/app/src/main/cpp/SpiceEngine.cpp",
                "../android_app/app/src/main/cpp/AvrVm.cpp",
                "../android_app/app/src/main/cpp/NgSpiceBridge.cpp"
            ],
            publicHeadersPath: "SharedCore/include",
            cxxSettings: [
                .headerSearchPath("../android_app/app/src/main/cpp"),
                .unsafeFlags(["-std=c++17", "-O2"])
            ]
        )
    ],
    cxxLanguageStandard: .cxx17
)
