cmake_minimum_required(VERSION 3.22.1)
project(muninnbench LANGUAGES C CXX)

add_library(muninnbench SHARED load_check.cpp driver.cpp renderer.cpp device.cpp pass_target.cpp frame_passes.cpp shaders.cpp pipeline_bank.cpp draw_recorder.cpp geometry.cpp submission.cpp renderer_jni.cpp)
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

# Shaders shaped like a Switch shader translator's, for the Peanuts profile: each template at seven
# sizes, from about 20 to 140 KB of SPIR-V. Each copy of the arithmetic block adds about 1 KB.
# They compile without -O, as a translator's output reaches the driver unoptimised.
set(TRANSLATED_SIZES 20 30 45 65 90 115 140)
set(TRANSLATED_BLOCKS 15 25 40 59 84 108 133)
set(TRANSLATED_TEMPLATES translated.vert translated.frag translated_depth.frag)
set(TRANSLATED_STAGES Vertex Fragment DepthFragment)
set(TRANSLATED_PARTS ${SHADER_SOURCES}/translated_block.glsl ${SHADER_SOURCES}/translated_bindings.glsl
    ${SHADER_SOURCES}/translated_alpha.glsl ${SHADER_SOURCES}/frame.glsl)
set(TRANSLATED_SOURCES ${CMAKE_CURRENT_BINARY_DIR}/translated)
set_property(DIRECTORY APPEND PROPERTY CMAKE_CONFIGURE_DEPENDS ${SHADER_SOURCES}/translated_block.glsl)
file(READ ${SHADER_SOURCES}/translated_block.glsl TRANSLATED_BLOCK)
set(TRANSLATED_ARRAYS "")
set(TRANSLATED_TABLE "")
foreach(template stage IN ZIP_LISTS TRANSLATED_TEMPLATES TRANSLATED_STAGES)
    set_property(DIRECTORY APPEND PROPERTY CMAKE_CONFIGURE_DEPENDS ${SHADER_SOURCES}/${template})
    file(READ ${SHADER_SOURCES}/${template} TEMPLATE_TEXT)
    string(REPLACE "." "_" name ${template})
    foreach(size blocks IN ZIP_LISTS TRANSLATED_SIZES TRANSLATED_BLOCKS)
        string(REPEAT "${TRANSLATED_BLOCK}" ${blocks} body)
        string(REPLACE "BLOCKS\n" "${body}" text "${TEMPLATE_TEXT}")
        set(source ${TRANSLATED_SOURCES}/${size}_${template})
        # Written only when it changes, so a configure doesn't recompile it.
        file(CONFIGURE OUTPUT ${source} CONTENT "${text}" @ONLY)
        set(output ${SHADER_OUTPUT}/${size}_${template}.inc)
        add_custom_command(
            OUTPUT ${output}
            COMMAND ${CMAKE_COMMAND} -E make_directory ${SHADER_OUTPUT}
            COMMAND ${GLSLC} --target-env=vulkan1.1 -mfmt=c -I${SHADER_SOURCES} -o ${output} ${source}
            DEPENDS ${source} ${TRANSLATED_PARTS}
            VERBATIM)
        list(APPEND SHADER_OUTPUTS ${output})
        string(APPEND TRANSLATED_ARRAYS "const uint32_t k_${name}_${size}[] =\n#include \"${size}_${template}.inc\"\n    ;\n")
        string(APPEND TRANSLATED_TABLE "    {Stage::${stage}, ${size}, k_${name}_${size}, sizeof k_${name}_${size} / 4},\n")
    endforeach()
endforeach()
file(CONFIGURE OUTPUT ${SHADER_OUTPUT}/translated_modules.inc
     CONTENT "${TRANSLATED_ARRAYS}const TranslatedSource kTranslatedSources[] = {\n${TRANSLATED_TABLE}};\n" @ONLY)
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
