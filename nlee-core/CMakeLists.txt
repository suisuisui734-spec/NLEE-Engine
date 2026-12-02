add_library(nlee_core STATIC
  src/execution_profile.cpp
  src/box64_controller.cpp
  src/runtime_catalog.cpp
  src/runtime_inventory.cpp
  src/runtime_archive_policy.cpp
)
target_include_directories(nlee_core PUBLIC ${CMAKE_CURRENT_SOURCE_DIR}/include)
target_compile_features(nlee_core PUBLIC cxx_std_17)
if(MSVC)
  target_compile_options(nlee_core PRIVATE /W4 /WX)
else()
  target_compile_options(nlee_core PRIVATE -Wall -Wextra -Wpedantic -Werror)
endif()
add_executable(nlee_core_tests ../tests/execution_profile_test.cpp)
target_link_libraries(nlee_core_tests PRIVATE nlee_core)
add_test(NAME nlee_core_tests COMMAND nlee_core_tests)
add_executable(nlee_box64_tests ../tests/box64_controller_test.cpp)
target_link_libraries(nlee_box64_tests PRIVATE nlee_core)
add_test(NAME nlee_box64_tests COMMAND nlee_box64_tests)
add_executable(nlee_runtime_catalog_tests ../tests/runtime_catalog_test.cpp)
target_link_libraries(nlee_runtime_catalog_tests PRIVATE nlee_core)
add_test(NAME nlee_runtime_catalog_tests COMMAND nlee_runtime_catalog_tests)
add_executable(nlee_runtime_inventory_tests ../tests/runtime_inventory_test.cpp)
target_link_libraries(nlee_runtime_inventory_tests PRIVATE nlee_core)
add_test(NAME nlee_runtime_inventory_tests COMMAND nlee_runtime_inventory_tests)
add_executable(nlee_runtime_archive_policy_tests ../tests/runtime_archive_policy_test.cpp)
target_link_libraries(nlee_runtime_archive_policy_tests PRIVATE nlee_core)
add_test(NAME nlee_runtime_archive_policy_tests COMMAND nlee_runtime_archive_policy_tests)
