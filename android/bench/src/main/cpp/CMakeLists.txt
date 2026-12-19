cmake_minimum_required(VERSION 3.22.1)
project(muninnbench LANGUAGES C CXX)

add_library(muninnbench SHARED load_check.cpp driver.cpp renderer.cpp device.cpp pass_target.cpp frame_passes.cpp renderer_jni.cpp)
# Vulkan structs start as {sType}, leaving the other fields zeroed on purpose.
target_compile_options(muninnbench PRIVATE -Wall -Wextra -Werror -Wno-missing-field-initializers)
target_link_libraries(muninnbench android log dl)

# The shaders compile at build time with the NDK's glslc into C arrays the renderer includes.
file(GLOB GLSLC_CANDIDATES "${ANDROID_NDK}/shader-tools/*/glslc")
if(NOT GLSLC_CANDIDATES)
    message(FATAL_ERROR "glslc isn't in ${ANDROID_NDK}/shader-tools")
endif()
list(GET GLSLC_CANDIDATES 0 GLSLC)
set(SHADER_SOURCES ${CMAKE_CURRENT_SOURCE_DIR}/../shaders)
set(SHADER_OUTPUT ${CMAKE_CURRENT_BINARY_DIR}/shaders)
set(SHADERS gbuffer.vert gbuffer.frag fullscreen.vert depth.vert lighting.frag particles.vert particles.frag
    bloom_down.frag bloom_up.frag tonemap.frag ui.vert ui.frag post.frag)
foreach(shader ${SHADERS})
    set(output ${SHADER_OUTPUT}/${shader}.inc)
    add_custom_command(
        OUTPUT ${output}
        COMMAND ${CMAKE_COMMAND} -E make_directory ${SHADER_OUTPUT}
        COMMAND ${GLSLC} --target-env=vulkan1.1 -O -mfmt=c -o ${output} ${SHADER_SOURCES}/${shader}
        DEPENDS ${SHADER_SOURCES}/${shader} ${SHADER_SOURCES}/frame.glsl
        VERBATIM)
    list(APPEND SHADER_OUTPUTS ${output})
endforeach()
add_custom_target(muninnshaders DEPENDS ${SHADER_OUTPUTS})
add_dependencies(muninnbench muninnshaders)
target_include_directories(muninnbench PRIVATE ${SHADER_OUTPUT})

# Custom drivers are Adreno builds for arm64; other ABIs (the x86_64 emulator) use the stock
# driver only.
if(ANDROID_ABI STREQUAL "arm64-v8a")
    add_subdirectory(${ADRENOTOOLS_DIR} adrenotools)
    target_link_libraries(muninnbench adrenotools)
    target_compile_definitions(muninnbench PRIVATE MUNINN_ADRENOTOOLS)
endif()
