cmake_minimum_required(VERSION 3.22.1)
if(DEFINED ENV{CI} OR DEFINED ENV{USE_CCACHE})
    find_program(CCACHE_PROGRAM ccache)
    if(CCACHE_PROGRAM)
        set(CMAKE_C_COMPILER_LAUNCHER "${CCACHE_PROGRAM}")
        set(CMAKE_CXX_COMPILER_LAUNCHER "${CCACHE_PROGRAM}")
    endif()
endif()
project(melofy_audio LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)

# Support 16 KB page sizes on Android 15+ (e.g. Galaxy S25 series)
# Android 15+ devices may run 16 KB memory-page kernels. Shared libraries
# that are only 4 KB ELF-aligned trigger loader compatibility warnings (or
# fail outright) on such devices. Directory-wide so the bundled soxr shared
# library inherits the same alignment.
add_link_options("-Wl,-z,max-page-size=16384")

find_package(oboe REQUIRED CONFIG)

# libsoxr 0.1.3 is pinned for reproducible HQ sinc resampling. It is built as
# a separate LGPL shared library rather than statically folded into the app.
include(FetchContent)
FetchContent_Declare(
    soxr_source
    URL https://github.com/chirlu/soxr/archive/refs/tags/0.1.3.tar.gz
    URL_HASH SHA256=db6ca1b1e8405c6ef92f8294fc123d910abf0a114003b3f0f13fa57a95fd62d0
)
FetchContent_GetProperties(soxr_source)
if(NOT soxr_source_POPULATED)
    FetchContent_Populate(soxr_source)
    # soxr 0.1.3's CMakeLists passes `EXISTS ${PROJECT_SOURCE_DIR}/lsr-tests`
    # unquoted to cmake_dependent_option. CMake splits that path on spaces for
    # projects under e.g. "D:/Android App/..." and configure fails. Drop the
    # EXISTS clause; soxr's LSR tests are never built by the app.
    file(READ "${soxr_source_SOURCE_DIR}/CMakeLists.txt" _soxr_cmake)
    string(REPLACE "UNIX;NOT CMAKE_CROSSCOMPILING;EXISTS \${PROJECT_SOURCE_DIR}/lsr-tests;WITH_LSR_BINDINGS" "UNIX;NOT CMAKE_CROSSCOMPILING;WITH_LSR_BINDINGS" _soxr_cmake "${_soxr_cmake}")
    file(WRITE "${soxr_source_SOURCE_DIR}/CMakeLists.txt" "${_soxr_cmake}")
    list(APPEND CMAKE_MODULE_PATH "${soxr_source_SOURCE_DIR}/cmake/Modules")
    set(BUILD_TESTS OFF CACHE BOOL "" FORCE)
    set(BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
    set(BUILD_LSR_TESTS OFF CACHE BOOL "" FORCE)
    set(WITH_LSR_BINDINGS OFF CACHE BOOL "" FORCE)
    set(WITH_OPENMP OFF CACHE BOOL "" FORCE)
    set(WITH_CR32S OFF CACHE BOOL "" FORCE)
    set(WITH_CR64S OFF CACHE BOOL "" FORCE)
    set(WITH_PFFFT OFF CACHE BOOL "" FORCE)
    set(BUILD_SHARED_LIBS ON CACHE BOOL "" FORCE)
    add_subdirectory("${soxr_source_SOURCE_DIR}" "${soxr_source_BINARY_DIR}" EXCLUDE_FROM_ALL)
    # Android APKs need an unversioned DT_SONAME/file name for reliable
    # packaging and namespace loading of transitive native dependencies.
    set_target_properties(soxr PROPERTIES VERSION "" SOVERSION "")
endif()

add_library(
    melofy_audio
    SHARED
    AudioEngine.cpp
    DirectOutputBridge.cpp
    DirectOutputStream.cpp
    QualcommDirectBridge.cpp
    DspProcessor.cpp
    ParametricEq.cpp
    ParametricEqBridge.cpp
    NativeBridge.cpp
    SecretsBridge.cpp
    dsd/DsdDecimator.cpp
    dsd/DsdJniBridge.cpp
)

target_include_directories(
    melofy_audio
    PRIVATE
    "${CMAKE_CURRENT_SOURCE_DIR}"
    "${soxr_source_SOURCE_DIR}/src"
)

target_compile_options(
    melofy_audio
    PRIVATE
    # Debug builds had no -O flag, so the DSP ran at -O0. Keep symbols but
    # optimize the audio path; release already uses RelWithDebInfo (-O2).
    $<$<CONFIG:Debug>:-O2>
    -Wall
    -Wextra
    -Wpedantic
    -Wconversion
    -Wshadow
)

target_link_libraries(
    melofy_audio
    PRIVATE
    oboe::oboe
    soxr
    android
    log
)
