cmake_minimum_required(VERSION 3.22.1)
project("leaffocus_native")

add_library(
        leaffocus_native
        SHARED
        EdgeGuidedFilter.cpp)

find_library(log-lib log)

target_link_libraries(
        leaffocus_native
        ${log-lib})
