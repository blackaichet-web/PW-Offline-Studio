cmake_minimum_required(VERSION 3.22.1)
project(pw_mnn LANGUAGES CXX)

add_library(MNN SHARED IMPORTED)
set_target_properties(MNN PROPERTIES IMPORTED_LOCATION
    "${CMAKE_CURRENT_SOURCE_DIR}/../jniLibs/arm64-v8a/libMNN.so")

add_library(pw_mnn SHARED native_diffusion.cpp)
target_compile_features(pw_mnn PRIVATE cxx_std_17)
target_compile_options(pw_mnn PRIVATE -fexceptions -frtti)
target_include_directories(pw_mnn PRIVATE
    "${CMAKE_CURRENT_SOURCE_DIR}/mnn/include"
    "${CMAKE_CURRENT_SOURCE_DIR}/mnn/diffusion")
target_link_options(pw_mnn PRIVATE "-Wl,-z,max-page-size=16384")
find_library(log-lib log)
find_library(android-lib android)
find_library(dl-lib dl)
target_link_libraries(pw_mnn PRIVATE MNN ${log-lib} ${android-lib} ${dl-lib})
