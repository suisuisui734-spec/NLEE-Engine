#include "nlee/runtime_catalog.h"

#include <cstdlib>
#include <iostream>
#include <string>
#include <vector>
#include <utility>

namespace {
void expect(bool ok, const char* message) {
  if (!ok) {
    std::cerr << "FAILED: " << message << '\\n';
    std::exit(EXIT_FAILURE);
  }
}
nlee::RuntimePackage pkg(std::string id, std::string version = "1.0.0",
                         std::string abi = "any") {
  return {std::move(id), std::move(version), std::move(abi),
          std::string(64, 'a'), {}};
}
}

int main() {
  using namespace nlee;
  expect(validate_runtime_package(pkg("wine")).valid, "valid Wine metadata accepted");
  expect(validate_runtime_package(pkg("box64", "0.4.4", "arm64-v8a")).valid,
         "audited Box64 accepted");
  expect(!validate_runtime_package(pkg("box64", "0.4.5")).valid,
         "unaudited Box64 rejected");
  expect(!validate_runtime_package(pkg("../box64")).valid,
         "unknown component/path rejected");
  auto bad_hash = pkg("wine");
  bad_hash.sha256 = "not-a-digest";
  expect(!validate_runtime_package(bad_hash).valid, "bad digest rejected");
  auto bad_version = pkg("wine", "../../payload");
  expect(!validate_runtime_package(bad_version).valid, "unsafe version rejected");

  auto box64 = pkg("box64", "0.4.4", "arm64-v8a");
  auto wine = pkg("wine", "10.10", "any");
  wine.dependencies = {"glibc"};
  auto glibc = pkg("glibc", "2.39", "arm64-v8a");
  expect(validate_runtime_set({box64, wine, glibc}, "arm64-v8a").valid,
         "complete runtime set accepted");
  expect(!validate_runtime_set({box64, wine}, "arm64-v8a").valid,
         "missing dependency rejected");
  expect(!validate_runtime_set({box64, box64}, "arm64-v8a").valid,
         "duplicate component rejected");
  expect(!validate_runtime_set({pkg("wine", "10.10", "x86_64")}, "arm64-v8a").valid,
         "wrong ABI rejected");
  expect(!validate_runtime_set({pkg("wine")}, "x86_64").valid,
         "unsupported target ABI rejected");

  std::cout << "All runtime catalog tests passed\\n";
  return EXIT_SUCCESS;
}
