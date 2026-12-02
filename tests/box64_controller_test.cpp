#include "nlee/box64_controller.h"
#include <cstdlib>
#include <iostream>
#include <string>
#include <vector>
namespace {
void expect(bool ok, const char* message) {
  if (!ok) { std::cerr << "FAILED: " << message << '\n'; std::exit(EXIT_FAILURE); }
}
}
int main() {
  using namespace nlee;
  expect(std::string(target_box64_version()) == "0.4.4","Box64 version pinned");
  expect(validate_box64_runtime_version("0.4.4").valid,"matching runtime accepted");
  expect(!validate_box64_runtime_version("0.4.3").valid,"older runtime rejected");
  expect(!validate_box64_runtime_version("0.4.5").valid,"newer runtime rejected");
  expect(!validate_box64_runtime_version("").valid,"unknown runtime rejected");
  expect(std::string(target_winlator_app_commit()).size() == 40,"Winlator commit recorded");
  for (const auto policy : {CpuPolicy::Conservative,CpuPolicy::Balanced,CpuPolicy::Performance}) {
    ExecutionProfile profile; profile.cpu_policy = policy;
    const auto options = make_box64_options(profile);
    expect(options.size() == 11,"profile emits 11 known settings");
    expect(validate_box64_options(options).valid,"generated profile validates");
    expect(!serialize_box64_options(options).empty(),"profile serializes");
  }
  expect(!validate_box64_options({{"BOX64_UNKNOWN_FLAG","1"}}).valid,"unknown option rejected");
  expect(!validate_box64_options({{"BOX64_DYNAREC_FORWARD","333"}}).valid,"invalid value rejected");
  expect(!validate_box64_options({{"BOX64_DYNAREC_FASTNAN","0"},{"BOX64_DYNAREC_FASTNAN","1"}}).valid,"duplicate option rejected");
  ExecutionProfile invalid; invalid.target_fps = 75;
  expect(make_box64_options(invalid).empty(),"invalid profile produces no options");
  std::cout << "All Box64 controller tests passed\n";
  return EXIT_SUCCESS;
}
