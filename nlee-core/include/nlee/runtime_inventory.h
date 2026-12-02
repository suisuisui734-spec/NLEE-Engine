#pragma once

#include "nlee/runtime_catalog.h"

#include <string>
#include <vector>

namespace nlee {

enum class RuntimeInventoryStatus {
  Available,
  Installed,
  Selected,
  Incompatible,
  Invalid
};

struct RuntimeInventoryItem {
  RuntimePackage package;
  bool installed{false};
  bool selected{false};
};

struct RuntimeInventoryRecord {
  std::string component_id;
  std::string version;
  RuntimeInventoryStatus status{RuntimeInventoryStatus::Invalid};
  std::string reason;
};

// Classifies read-only inventory metadata supplied by the platform adapter.
// It does not inspect paths, install archives, or activate runtimes.
std::vector<RuntimeInventoryRecord> evaluate_runtime_inventory(
    const std::vector<RuntimeInventoryItem>& items,
    const std::string& target_abi);

const char* runtime_inventory_status_name(RuntimeInventoryStatus status);

}  // namespace nlee
