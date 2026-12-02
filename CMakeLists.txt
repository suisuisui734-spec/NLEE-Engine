cmake_minimum_required(VERSION 3.16)
project(NLEEEngine VERSION 0.3.0 LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)

enable_testing()
add_subdirectory(nlee-core)

if(ANDROID)
  if(NOT ANDROID_ABI STREQUAL "arm64-v8a")
    message(FATAL_ERROR "NLEE JNI currently supports arm64-v8a only")
  endif()

  add_library(nlee_jni SHARED
    android-bridge/src/main/cpp/nlee_jni.cpp
  )
  target_include_directories(nlee_jni PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}/nlee-core/include
  )
  target_link_libraries(nlee_jni PRIVATE nlee_core)
  target_compile_features(nlee_jni PRIVATE cxx_std_17)
  if(MSVC)
    target_compile_options(nlee_jni PRIVATE /W4 /WX)
  else()
    target_compile_options(nlee_jni PRIVATE -Wall -Wextra -Wpedantic -Werror)
  endif()
endif()
