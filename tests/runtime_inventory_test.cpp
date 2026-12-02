#include "nlee/runtime_inventory.h"

#include <cstdlib>
#include <iostream>
#include <string>
#include <utility>
#include <vector>

namespace {
void expect(bool ok, const char* message) {
  if (!ok) {
    std::cerr << "FAILED: " << message << '\n';
    std::exit(EXIT_FAILURE);
  }
}

nlee::RuntimePackage package(std::string id, std::string version = "1.0.0",
                              std::string abi = "any") {
  return {std::move(id), std::move(version), std::move(abi),
          std::string(64, 'b'), {}};
}
}  // namespace

int main() {
  using namespace nlee;
  auto box64 = package("box64", "0.4.4", "arm64-v8a");
  auto wine = package("wine", "11.0");
  wine.dependencies = {"glibc"};
  auto glibc = package("glibc", "2.39", "arm64-v8a");
  auto dxvk = package("dxvk", "2.5");
  auto invalid = package("unknown-runtime");

  const auto records = evaluate_runtime_inventory({
      {box64, true, true},
      {wine, true, false},
      {glibc, true, false},
      {dxvk, false, false},
      {invalid, true, false}}, "arm64-v8a");

  expect(records.size() == 5, "one inventory record per item");
  expect(records[0].status == RuntimeInventoryStatus::Selected,
         "selected runtime identified");
  expect(records[1].status == RuntimeInventoryStatus::Installed,
         "compatible installed runtime identified");
  expect(records[3].status == RuntimeInventoryStatus::Available,
         "not installed runtime identified");
  expect(records[4].status == RuntimeInventoryStatus::Invalid,
         "invalid metadata identified");

  auto missing_dependency = wine;
  missing_dependency.dependencies = {"dxvk"};
  const auto missing = evaluate_runtime_inventory({
      {missing_dependency, true, false}}, "arm64-v8a");
  expect(missing[0].status == RuntimeInventoryStatus::Incompatible,
         "missing dependency identified");

  const auto wrong_abi = evaluate_runtime_inventory({
      {package("wine", "11.0", "x86_64"), true, false}}, "arm64-v8a");
  expect(wrong_abi[0].status == RuntimeInventoryStatus::Invalid,
         "unsupported package ABI rejected by metadata validator");

  expect(std::string(runtime_inventory_status_name(
             RuntimeInventoryStatus::Selected)) == "selected",
         "stable status name exposed");
  std::cout << "All runtime inventory tests passed\n";
  return EXIT_SUCCESS;
}
