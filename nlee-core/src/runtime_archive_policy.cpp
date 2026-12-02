#include "nlee/runtime_archive_policy.h"

#include <algorithm>
#include <cctype>
#include <set>
#include <string>

namespace nlee {
namespace {

bool safe_relative_path(const std::string& path, bool is_directory,
                        std::size_t max_path_bytes) {
  if (path.empty() || path.size() > max_path_bytes) return false;
  if (path.front() == '/' || path.front() == '\\\\') return false;
  if (path.find('\\\\') != std::string::npos ||
      path.find(':') != std::string::npos ||
      path.find('\0') != std::string::npos) return false;
  if (path.find("//") != std::string::npos) return false;
  if (is_directory && path.back() != '/') return false;
  if (!is_directory && path.back() == '/') return false;

  std::size_t start = 0;
  while (start < path.size()) {
    const std::size_t end = path.find('/', start);
    const std::size_t stop = end == std::string::npos ? path.size() : end;
    const std::string segment = path.substr(start, stop - start);
    if (segment.empty() || segment == "." || segment == "..") return false;
    if (std::any_of(segment.begin(), segment.end(), [](unsigned char c) {
          return c < 0x20 || c == 0x7f;
        })) return false;
    start = stop + 1;
  }
  return true;
}

std::string collision_key(const std::string& path) {
  std::string key = path;
  std::transform(key.begin(), key.end(), key.begin(), [](unsigned char c) {
    return static_cast<char>(std::tolower(c));
  });
  while (!key.empty() && key.back() == '/') key.pop_back();
  return key;
}

}  // namespace

RuntimeArchiveValidationResult validate_runtime_archive_entries(
    const std::vector<RuntimeArchiveEntry>& entries,
    const RuntimeArchiveLimits& limits) {
  if (entries.empty()) return {false, "Runtime archive contains no entries"};
  if (limits.max_entries == 0 || limits.max_entry_bytes == 0 ||
      limits.max_total_bytes == 0 || limits.max_path_bytes == 0)
    return {false, "Archive safety limits must be non-zero"};
  if (entries.size() > limits.max_entries)
    return {false, "Runtime archive contains too many entries"};

  std::set<std::string> paths;
  std::uint64_t total = 0;
  for (const auto& entry : entries) {
    if (!safe_relative_path(entry.path, entry.is_directory,
                             limits.max_path_bytes))
      return {false, "Unsafe archive entry path: " + entry.path};
    if (entry.is_symlink || entry.is_hardlink)
      return {false, "Runtime archives may not contain links: " + entry.path};
    if (entry.is_directory && entry.uncompressed_size != 0)
      return {false, "Directory entry has a non-zero size: " + entry.path};
    if (entry.uncompressed_size > limits.max_entry_bytes)
      return {false, "Archive entry exceeds the per-file size limit: " + entry.path};
    if (entry.uncompressed_size > limits.max_total_bytes - total)
      return {false, "Runtime archive exceeds the expanded size limit"};
    total += entry.uncompressed_size;
    if (!paths.insert(collision_key(entry.path)).second)
      return {false, "Duplicate or case-colliding archive path: " + entry.path};
  }
  return {true, "Archive entry metadata accepted"};
}

}  // namespace nlee
