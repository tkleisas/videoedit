cmake_minimum_required(VERSION 3.22.1)

project(videoedit_engine LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)

add_library(videoedit_engine SHARED
    jni.cpp
    Engine.cpp
    EglCore.cpp
    GlCompositor.cpp
    VideoSource.cpp
    ExportSession.cpp)

target_link_libraries(videoedit_engine PRIVATE
    android
    log
    EGL
    GLESv3
    mediandk
    jnigraphics)

# Android 15+ devices can use 16 KB pages.
target_link_options(videoedit_engine PRIVATE
    "-Wl,-z,max-page-size=16384"
    "-Wl,-z,common-page-size=16384")
