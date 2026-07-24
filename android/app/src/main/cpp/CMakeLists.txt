# CMakeLists.txt - Cross-compile Rust core for Android NDK
#
# Builds libkiana_core.so from the Rust crate using cargo-ndk
# The resulting .so files are placed in jniLibs/<abi>/

cmake_minimum_required(VERSION 3.22.1)
project(kiana_core C)

# We don't actually compile C code here - this CMakeLists exists to
# integrate the Rust build with Gradle's externalNativeBuild system.
# The actual Rust compilation is handled by a custom Gradle task
# that invokes cargo-ndk.

# Dummy target to satisfy CMake requirement
add_custom_target(kiana_core ALL
    COMMAND ${CMAKE_COMMAND} -E echo "Rust core is built via cargo-ndk Gradle task"
    COMMENT "Kiana Rust Core - built externally via cargo-ndk"
)
