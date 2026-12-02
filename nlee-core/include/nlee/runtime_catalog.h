#pragma once

#include <string>
#include <vector>

namespace nlee {

struct RuntimePackage {
  std::string component_id;
  std::string version;
  std::string abi;
  std::string sha256;
  std::vector<std::string> dependencies;
};

struct RuntimeValidationResult {
  bool valid{false};
  std::string reason;
};

// Validates metadata only. It does not install, extract, or activate packages.
RuntimeValidationResult validate_runtime_package(const RuntimePackage& package);
RuntimeValidationResult validate_runtime_set(
    const std::vector<RuntimePackage>& packages,
    const std::string& target_abi);

}  // namespace nlee
