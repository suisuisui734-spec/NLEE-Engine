#include "nlee/runtime_catalog.h"

#include <algorithm>
#include <cctype>
#include <set>

namespace nlee {
namespace {
bool is_known_component(const std::string& id) {
  static const std::set<std::string> known{
      "box64", "wine", "glibc", "dxvk", "vkd3d", "graphics-driver"};
  return known.count(id) != 0;
}

bool is_hex_digest(const std::string& digest) {
  return digest.size() == 64 &&
      std::all_of(digest.begin(), digest.end(), [](unsigned char c) {
        return std::isxdigit(c) != 0;
      });
}

bool is_safe_version(const std::string& version) {
  if (version.empty() || version.size() > 64) return false;
  return std::all_of(version.begin(), version.end(), [](unsigned char c) {
    return std::isalnum(c) || c == '.' || c == '-' || c == '_' || c == '+';
  });
}

bool is_safe_abi(const std::string& abi) {
  return abi == "arm64-v8a" || abi == "any";
}
}  // namespace

RuntimeValidationResult validate_runtime_package(const RuntimePackage& package) {
  if (!is_known_component(package.component_id))
    return {false, "Unknown runtime component"};
  if (!is_safe_version(package.version))
    return {false, "Invalid runtime version token"};
  if (!is_safe_abi(package.abi))
    return {false, "Unsupported package ABI"};
  if (!is_hex_digest(package.sha256))
    return {false, "SHA-256 must contain exactly 64 hexadecimal characters"};
  if (package.component_id == "box64" && package.version != "0.4.4")
    return {false, "NLEE Box64 policy is audited only for version 0.4.4"};

  std::set<std::string> dependencies;
  for (const auto& dependency : package.dependencies) {
    if (!is_known_component(dependency))
      return {false, "Unknown runtime dependency: " + dependency};
    if (dependency == package.component_id)
      return {false, "A runtime cannot depend on itself"};
    if (!dependencies.insert(dependency).second)
      return {false, "Duplicate runtime dependency: " + dependency};
  }
  return {true, "Runtime metadata accepted"};
}

RuntimeValidationResult validate_runtime_set(
    const std::vector<RuntimePackage>& packages,
    const std::string& target_abi) {
  if (target_abi != "arm64-v8a")
    return {false, "NLEE runtime catalog currently targets arm64-v8a only"};

  std::set<std::string> installed;
  for (const auto& package : packages) {
    const auto validation = validate_runtime_package(package);
    if (!validation.valid) return validation;
    if (package.abi != "any" && package.abi != target_abi)
      return {false, "Runtime ABI does not match target ABI"};
    if (!installed.insert(package.component_id).second)
      return {false, "Duplicate runtime component: " + package.component_id};
  }

  for (const auto& package : packages) {
    for (const auto& dependency : package.dependencies) {
      if (installed.count(dependency) == 0)
        return {false, "Missing runtime dependency: " + dependency};
    }
  }
  return {true, "Runtime set is structurally compatible"};
}

}  // namespace nlee
