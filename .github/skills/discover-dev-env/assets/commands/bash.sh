#!/usr/bin/env bash
# Machine-local command adapter for bash-like shells.
# Intended for Linux bash and, when compatible, Windows Git Bash.
#
# This file is machine-bound and should not be committed.
# Keep it thin, explicit, and close to verified repository workflows.

set -u

# Resolve repository root relative to this file.
# Expected location:
#   <PROJECT_ROOT>/.machine_env/commands/bash.sh
dev_repo_root() {
  local script_dir
  script_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
  cd "${script_dir}/../.." && pwd
}

# Example setup hook.
# Replace the body only when a repository-local setup step has been verified.
dev_setup() {
  echo "dev_setup: no machine-local setup configured for bash" >&2
  return 1
}

# Example build hook.
# Replace with the verified primary build command for this shell.
dev_build() {
  echo "dev_build: no machine-local build command configured for bash" >&2
  return 1
}

# Example test hook.
# Replace with the verified primary test command for this shell.
dev_test() {
  echo "dev_test: no machine-local test command configured for bash" >&2
  return 1
}

# Example package hook.
# Replace with the verified primary packaging command for this shell.
dev_package() {
  echo "dev_package: no machine-local package command configured for bash" >&2
  return 1
}

# Example capability checks.
dev_has_java() {
  command -v java >/dev/null 2>&1
}

dev_has_docker() {
  command -v docker >/dev/null 2>&1
}

# Minimal self-check.
dev_check_all() {
  echo "repo_root=$(dev_repo_root)"
  if dev_has_java; then
    echo "java=present"
  else
    echo "java=missing"
  fi
  if dev_has_docker; then
    echo "docker=present"
  else
    echo "docker=missing"
  fi
}

# Optional command dispatcher for direct execution:
#   bash .machine_env/commands/bash.sh check_all
#   bash .machine_env/commands/bash.sh repo_root
case "${1-}" in
  repo_root)
    dev_repo_root
    ;;
  setup)
    dev_setup
    ;;
  build)
    shift
    dev_build "$@"
    ;;
  test)
    shift
    dev_test "$@"
    ;;
  package)
    shift
    dev_package "$@"
    ;;
  check_all)
    dev_check_all
    ;;
  "" )
    ;;
  *)
    echo "Unknown command: $1" >&2
    echo "Supported commands: repo_root, setup, build, test, package, check_all" >&2
    exit 2
    ;;
esac
