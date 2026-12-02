#include "nlee/runtime_inventory.h"

#include <set>

namespace nlee {

const char* runtime_inventory_status_name(RuntimeInventoryStatus status) {
  switch (status) {
    case RuntimeInventoryStatus::Available: return "available";
    case RuntimeInventoryStatus::Installed: return "installed";
    case RuntimeInventoryStatus::Selected: return "selected";
    case RuntimeInventoryStatus::Incompatible: return "incompatible";
    case RuntimeInventoryStatus::Invalid: return "invalid";
  }
  return "invalid";
}

std::vector<RuntimeInventoryRecord> evaluate_runtime_inventory(
    const std::vector<RuntimeInventoryItem>& items,
    const std::string& target_abi) {
  std::set<std::string> installed_ids;
  for (const auto& item : items) {
    if (!item.installed) continue;
    const auto metadata = validate_runtime_package(item.package);
    if (!metadata.valid) continue;
    if (target_abi != "arm64-v8a" ||
        (item.package.abi != "any" && item.package.abi != target_abi)) {
      continue;
    }
    installed_ids.insert(item.package.component_id);
  }

  std::vector<RuntimeInventoryRecord> records;
  records.reserve(items.size());
  for (const auto& item : items) {
    RuntimeInventoryRecord record;
    record.component_id = item.package.component_id;
    record.version = item.package.version;

    if (!item.installed) {
      record.status = RuntimeInventoryStatus::Available;
      record.reason = "Runtime is not installed";
      records.push_back(record);
      continue;
    }

    const auto metadata = validate_runtime_package(item.package);
    if (!metadata.valid) {
      record.status = RuntimeInventoryStatus::Invalid;
      record.reason = metadata.reason;
      records.push_back(record);
      continue;
    }
    if (target_abi != "arm64-v8a" ||
        (item.package.abi != "any" && item.package.abi != target_abi)) {
      record.status = RuntimeInventoryStatus::Incompatible;
      record.reason = "Runtime ABI does not match the target";
      records.push_back(record);
      continue;
    }

    bool dependencies_present = true;
    for (const auto& dependency : item.package.dependencies) {
      if (installed_ids.count(dependency) == 0) {
        dependencies_present = false;
        record.reason = "Missing dependency: " + dependency;
        break;
      }
    }
    if (!dependencies_present) {
      record.status = RuntimeInventoryStatus::Incompatible;
    } else if (item.selected) {
      record.status = RuntimeInventoryStatus::Selected;
      record.reason = "Installed runtime is selected";
    } else {
      record.status = RuntimeInventoryStatus::Installed;
      record.reason = "Installed runtime is compatible";
    }
    records.push_back(record);
  }
  return records;
}

}  // namespace nlee
