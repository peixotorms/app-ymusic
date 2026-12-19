cmake_minimum_required(VERSION 3.20)
project(mseffmpegjni C)

set(CMAKE_C_STANDARD 11)
if(NOT CMAKE_BUILD_TYPE)
  set(CMAKE_BUILD_TYPE Release)
endif()

# This fork builds the MSE host for Android only (the desktop JVM library was removed).
if(NOT ANDROID)
  message(FATAL_ERROR "mseffmpegjni is built for Android only: configure with the NDK toolchain file")
endif()

if(NOT DEFINED FFMPEG_ROOT)
  message(FATAL_ERROR "FFMPEG_ROOT must be ffmpeg-build out/<slug> (include/ + shared lib/)")
endif()

# The ffmpeg CLI and this JNI must load the same libav DSOs. A prefix that only has
# libavformat.a would silently static-link a second copy into libmseffmpegjni.
set(_avformat_shared "")
foreach(_n libavformat.so libavformat.dylib avformat.dll libavformat.dll)
  foreach(_d ${FFMPEG_ROOT}/lib ${FFMPEG_ROOT}/bin ${FFMPEG_ROOT})
    if(EXISTS "${_d}/${_n}")
      set(_avformat_shared "${_d}/${_n}")
    endif()
  endforeach()
endforeach()
# ffmpeg on Windows ships the shared libs with a version-in-name: `avformat-63.dll` (no `lib`
# prefix), not `avformat.dll`. Match the pattern instead of a fixed set of names.
if(NOT _avformat_shared)
  foreach(_d ${FFMPEG_ROOT}/bin ${FFMPEG_ROOT}/lib ${FFMPEG_ROOT})
    file(GLOB _av_dlls "${_d}/avformat-*.dll" "${_d}/libavformat-*.dll")
    if(_av_dlls)
      list(GET _av_dlls 0 _avformat_shared)
      break()
    endif()
  endforeach()
endif()
if(NOT _avformat_shared)
  message(FATAL_ERROR
    "FFMPEG_ROOT=${FFMPEG_ROOT} has no shared libavformat (.so/.dylib/.dll). "
    "Rebuild ffmpeg-build with --enable-shared (scripts/build-android.sh / build-desktop.sh). "
    "Do not static-link libav into mseffmpegjni.")
endif()

if(NOT DEFINED PRODUCTION)
  set(PRODUCTION 0)
endif()

set(MSE_SOURCES mse_ffmpeg.c mse_host.c mse_caps.c mse_vt.c mse_host_jni.c audio_fx.c audio_fx_jni.c
  vpresent.c vpresent_cpu.c vpipe.c)
add_library(mseffmpegjni SHARED ${MSE_SOURCES})
target_compile_definitions(mseffmpegjni PRIVATE PRODUCTION=${PRODUCTION})
target_include_directories(mseffmpegjni PRIVATE
  ${CMAKE_CURRENT_SOURCE_DIR}/../../quickjs/native
  ${FFMPEG_ROOT}/include)
target_link_directories(mseffmpegjni PRIVATE ${FFMPEG_ROOT}/lib)
# Same shared libav the packed ffmpeg CLI loads. LAME/shine/dav1d/vpx are inside libavcodec.
target_link_libraries(mseffmpegjni PRIVATE avformat avcodec swscale swresample avutil)
target_compile_options(mseffmpegjni PRIVATE -O2 -Wall -Wextra)
# Only the JNIEXPORT entry points stay visible; unreferenced sections are dropped at link.
target_compile_options(mseffmpegjni PRIVATE -fvisibility=hidden -ffunction-sections -fdata-sections)
target_link_options(mseffmpegjni PRIVATE "-Wl,--gc-sections")

find_library(log-lib log)
target_link_libraries(mseffmpegjni PRIVATE android ${log-lib} mediandk m z atomic)
# -Bsymbolic: ffmpeg aarch64 asm uses ADRP against globals; lld only accepts that
# in a DSO when those symbols cannot bind externally (ffmpeg SHFLAGS does the same).
target_link_options(mseffmpegjni PRIVATE
  "-Wl,-Bsymbolic"
  "-Wl,-z,max-page-size=16384"
  "-Wl,-rpath,\$ORIGIN")
