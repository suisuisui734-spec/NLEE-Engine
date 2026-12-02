#pragma once

#include <cstddef>
#include <cstdint>
#include <string>
#include <vector>

namespace nlee {

struct RuntimeArchiveEntry {
  std::string path;
  std::uint64_t uncompressed_size{0};
  bool is_directory{false};
  bool is_symlink{false};
  bool is_hardlink{false};
};

struct RuntimeArchiveLimits {
  std::uint64_t max_entries{200000};
  std::uint64_t max_entry_bytes{16ULL * 1024ULL * 1024ULL * 1024ULL};
  std::uint64_t max_total_bytes{64ULL * 1024ULL * 1024ULL * 1024ULL};
  std::size_t max_path_bytes{4096};
};

struct RuntimeArchiveValidationResult {
  bool valid{false};
  std::string reason;
};

// Validates archive entry metadata before extraction. It does not parse an
// archive, hash package bytes, extract files, or activate a runtime.
RuntimeArchiveValidationResult validate_runtime_archive_entries(
    const std::vector<RuntimeArchiveEntry>& entries,
    const RuntimeArchiveLimits& limits = {});

}  // namespace nlee
