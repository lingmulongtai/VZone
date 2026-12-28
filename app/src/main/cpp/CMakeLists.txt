cmake_minimum_required(VERSION 3.22.1)
project(vzone_native LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

find_package(oboe REQUIRED CONFIG)

add_library(
    vzone_native
    SHARED
    board_layout.cpp
    physics_world.cpp
    medal_world.cpp
    audio_engine.cpp
    vzone_jni.cpp
)

target_include_directories(vzone_native PRIVATE ${CMAKE_CURRENT_SOURCE_DIR})

target_link_libraries(
    vzone_native
    PRIVATE
    oboe::oboe
    log
)
