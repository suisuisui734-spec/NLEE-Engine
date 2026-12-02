#include "nlee/execution_profile.h"
#include <cstdlib>
#include <iostream>
namespace { void expect(bool ok, const char* message) { if (!ok) { std::cerr << "FAILED: " << message << '\n'; std::exit(EXIT_FAILURE); } } }
int main() {
  using namespace nlee;
  expect(validate_profile(ExecutionProfile{}).valid, "default profile valid");
  ExecutionProfile balanced; balanced.cpu_policy = CpuPolicy::Balanced; balanced.target_fps = 60;
  expect(validate_profile(balanced).valid, "balanced profile valid");
  ExecutionProfile invalid; invalid.target_fps = 75;
  expect(!validate_profile(invalid).valid, "unsupported FPS rejected");
  std::cout << "All NLEE core tests passed\n";
  return EXIT_SUCCESS;
}
