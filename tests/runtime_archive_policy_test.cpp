#include "nlee/runtime_archive_policy.h"

#include <cstdlib>
#include <iostream>
#include <vector>

namespace {
void expect(bool ok, const char* message) {
  if (!ok) {
    std::cerr << "FAILED: " << message << '\n';
    std::exit(EXIT_FAILURE);
  }
}
}

int main() {
  using namespace nlee;
  expect(validate_runtime_archive_entries({
      {"opt/nlee/bin/box64", 1024, false, false, false},
      {"opt/nlee/lib/", 0, true, false, false}}).valid,
      "safe relative archive paths accepted");

  expect(!validate_runtime_archive_entries({
      {"../../outside", 10, false, false, false}}).valid,
      "parent traversal rejected");
  expect(!validate_runtime_archive_entries({
      {"/absolute/path", 10, false, false, false}}).valid,
      "absolute path rejected");
  expect(!validate_runtime_archive_entries({
      {"C:/windows/file", 10, false, false, false}}).valid,
      "drive path rejected");
  expect(!validate_runtime_archive_entries({
      {"dir\\file", 10, false, false, false}}).valid,
      "backslash path rejected");
  expect(!validate_runtime_archive_entries({
      {"link", 0, false, true, false}}).valid,
      "symbolic link rejected");
  expect(!validate_runtime_archive_entries({
      {"file", 0, false, false, true}}).valid,
      "hard link rejected");
  expect(!validate_runtime_archive_entries({
      {"Runtime/File.dll", 1, false, false, false},
      {"runtime/file.dll", 1, false, false, false}}).valid,
      "case-colliding paths rejected");
  expect(!validate_runtime_archive_entries({
      {"huge.bin", 17ULL * 1024ULL * 1024ULL * 1024ULL, false, false, false}}).valid,
      "oversized file rejected");

  expect(!validate_runtime_archive_entries({
      {"root", 1, false, false, false},
      {"root/child.bin", 1, false, false, false}}).valid,
      "child below regular file rejected");
  expect(!validate_runtime_archive_entries({
      {"root/child.bin", 1, false, false, false},
      {"root", 1, false, false, false}}).valid,
      "regular file replacing an existing directory tree rejected");
  expect(!validate_runtime_archive_entries({
      {"Root/child.bin", 1, false, false, false},
      {"root", 1, false, false, false}}).valid,
      "case-insensitive parent-file collision rejected");
  expect(!validate_runtime_archive_entries({
      {"folder/", 0, true, false, false},
      {"folder", 1, false, false, false}}).valid,
      "directory and regular-file collision rejected");
  expect(!validate_runtime_archive_entries({
      {"bad\\x01name", 1, false, false, false}}).valid,
      "control character in path rejected");

  RuntimeArchiveLimits aggregate;
  aggregate.max_total_bytes = 10;
  expect(!validate_runtime_archive_entries({
      {"a.bin", 6, false, false, false},
      {"b.bin", 5, false, false, false}}, aggregate).valid,
      "aggregate expanded size limit enforced");

  RuntimeArchiveLimits invalid_limits;
  invalid_limits.max_path_bytes = 0;
  expect(!validate_runtime_archive_entries({
      {"a.bin", 1, false, false, false}}, invalid_limits).valid,
      "zero safety limit rejected");

  RuntimeArchiveLimits small;
  small.max_entries = 1;
  expect(!validate_runtime_archive_entries({
      {"a", 1, false, false, false},
      {"b", 1, false, false, false}}, small).valid,
      "entry count limit enforced");

  std::cout << "All runtime archive policy tests passed\n";
  return EXIT_SUCCESS;
}
