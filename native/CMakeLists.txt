cmake_minimum_required(VERSION 3.22)
project(plainrdp C)

set(DEPS "${CMAKE_CURRENT_SOURCE_DIR}/deps/${ANDROID_ABI}")
if(NOT EXISTS "${DEPS}/lib/libfreerdp3.a")
  message(FATAL_ERROR "FreeRDP isn't built for ${ANDROID_ABI}. Run native/build-deps.sh first.")
endif()

add_library(plainrdp SHARED jni.c session.c)
set_target_properties(plainrdp PROPERTIES C_STANDARD 11 C_VISIBILITY_PRESET hidden)
target_compile_options(plainrdp PRIVATE -Wall -Wextra -Wno-deprecated-declarations)
target_include_directories(plainrdp SYSTEM PRIVATE "${DEPS}/include/freerdp3" "${DEPS}/include/winpr3")

file(GLOB DEP_LIBS CONFIGURE_DEPENDS "${DEPS}/lib/*.a")
target_link_libraries(
  plainrdp PRIVATE -Wl,--start-group ${DEP_LIBS} -Wl,--end-group -Wl,--exclude-libs,ALL -Wl,--gc-sections
                   android log jnigraphics OpenSLES aaudio mediandk z dl m
)
