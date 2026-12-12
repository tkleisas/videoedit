cmake_minimum_required(VERSION 3.22)
project(videoedit_native_tests LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)

enable_testing()

add_executable(timebase_test timebase_test.cpp)
target_include_directories(
    timebase_test PRIVATE
    "${CMAKE_CURRENT_SOURCE_DIR}/../../main/cpp")
add_test(NAME timebase COMMAND timebase_test)

add_executable(seek_policy_test seek_policy_test.cpp)
target_include_directories(
    seek_policy_test PRIVATE
    "${CMAKE_CURRENT_SOURCE_DIR}/../../main/cpp")
add_test(NAME seek_policy COMMAND seek_policy_test)

add_executable(export_timeline_test export_timeline_test.cpp)
target_include_directories(
    export_timeline_test PRIVATE
    "${CMAKE_CURRENT_SOURCE_DIR}/../../main/cpp")
add_test(NAME export_timeline COMMAND export_timeline_test)
