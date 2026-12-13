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

add_executable(frame_selection_test frame_selection_test.cpp)
target_include_directories(
    frame_selection_test PRIVATE
    "${CMAKE_CURRENT_SOURCE_DIR}/../../main/cpp")
add_test(NAME frame_selection COMMAND frame_selection_test)

add_executable(source_request_test source_request_test.cpp)
target_include_directories(
    source_request_test PRIVATE
    "${CMAKE_CURRENT_SOURCE_DIR}/../../main/cpp")
add_test(NAME source_request COMMAND source_request_test)

add_executable(texture_rotation_test texture_rotation_test.cpp)
target_include_directories(
    texture_rotation_test PRIVATE
    "${CMAKE_CURRENT_SOURCE_DIR}/../../main/cpp")
add_test(NAME texture_rotation COMMAND texture_rotation_test)

add_executable(export_timeline_test export_timeline_test.cpp)
target_include_directories(
    export_timeline_test PRIVATE
    "${CMAKE_CURRENT_SOURCE_DIR}/../../main/cpp")
add_test(NAME export_timeline COMMAND export_timeline_test)

add_executable(layer_transform_test layer_transform_test.cpp)
target_include_directories(
    layer_transform_test PRIVATE
    "${CMAKE_CURRENT_SOURCE_DIR}/../../main/cpp")
add_test(NAME layer_transform COMMAND layer_transform_test)
