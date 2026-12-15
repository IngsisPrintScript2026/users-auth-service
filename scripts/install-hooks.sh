#!/usr/bin/env bash
set -e

git config core.hooksPath .githooks

chmod +x .githooks/*

echo "✅ Hooks de Git instalados correctamente desde .githooks (core.hooksPath = .githooks)"
