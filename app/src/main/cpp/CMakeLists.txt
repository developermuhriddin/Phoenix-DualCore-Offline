cmake_minimum_required(VERSION 3.22.1)
project(phoenix_llama)

set(CMAKE_CXX_STANDARD 17)

set(LLAMA_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../../../../external/llama.cpp")
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)

if(EXISTS "${LLAMA_DIR}/CMakeLists.txt")
    add_subdirectory("${LLAMA_DIR}" llama_build)
endif()

add_library(phoenix_llama SHARED phoenix_llama.cpp)

target_include_directories(phoenix_llama PRIVATE
    "${LLAMA_DIR}"
    "${LLAMA_DIR}/include"
    "${LLAMA_DIR}/ggml/include"
)

if(TARGET llama)
    target_link_libraries(phoenix_llama PRIVATE llama log android)
else()
    target_link_libraries(phoenix_llama PRIVATE log android)
endif()
