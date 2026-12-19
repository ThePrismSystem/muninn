cmake_minimum_required(VERSION 3.22.1)
project(muninnbench LANGUAGES C CXX)

add_library(muninnbench SHARED load_check.cpp)
# Vulkan structs start as {sType}, leaving the other fields zeroed on purpose.
target_compile_options(muninnbench PRIVATE -Wall -Wextra -Werror -Wno-missing-field-initializers)
target_link_libraries(muninnbench android log dl)

# Custom drivers are Adreno builds for arm64; other ABIs (the x86_64 emulator) check the stock
# driver only.
if(ANDROID_ABI STREQUAL "arm64-v8a")
    add_subdirectory(${ADRENOTOOLS_DIR} adrenotools)
    target_link_libraries(muninnbench adrenotools)
    target_compile_definitions(muninnbench PRIVATE MUNINN_ADRENOTOOLS)
endif()
