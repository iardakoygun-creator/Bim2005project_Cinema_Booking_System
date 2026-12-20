#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
cd "$SCRIPT_DIR"

if ! command -v java >/dev/null 2>&1; then
  echo "Error: Java 25 (or newer) was not found on PATH." >&2
  echo "Please install JDK 25 (e.g., via SDKMAN or your Linux package manager) and try again." >&2
  exit 1
fi

JAR_FILE="target/cinema-booking-system.jar"

if [ ! -f "$JAR_FILE" ]; then
  echo "Building Cinema Ticket Booking System with Maven Wrapper..."
  chmod +x ./mvnw
  ./mvnw clean package
fi

if [ "$#" -eq 0 ]; then
  exec java -jar "$JAR_FILE" --data-dir ./data
else
  exec java -jar "$JAR_FILE" "$@"
fi
