cmake_minimum_required(VERSION 3.22.1)

project("nexpcb_spice_engine")

add_library(
    nexpcb_spice_engine
    SHARED
    native-lib.cpp
    SpiceEngine.cpp
    NgSpiceBridge.cpp
    AvrVm.cpp
)

# Google Play 2025/2026 mandatory 16 KB memory page alignment for Android 15+ (API 35/36) devices
target_link_options(
    nexpcb_spice_engine
    PRIVATE
    "-Wl,-z,max-page-size=16384"
)

find_library(
    log-lib
    log
)

target_link_libraries(
    nexpcb_spice_engine
    ${log-lib}
    dl
)
