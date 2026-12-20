#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
cd "$SCRIPT_DIR"

if ! command -v java >/dev/null 2>&1; then
  if [ -x /usr/libexec/java_home ]; then
    JAVA_HOME_CANDIDATE="$(/usr/libexec/java_home -v 25 2>/dev/null || /usr/libexec/java_home 2>/dev/null || true)"
    if [ -n "$JAVA_HOME_CANDIDATE" ]; then
      export JAVA_HOME="$JAVA_HOME_CANDIDATE"
      export PATH="$JAVA_HOME/bin:$PATH"
    fi
  fi
fi

if ! command -v java >/dev/null 2>&1; then
  echo "Error: Java 25 (or newer) was not found on PATH." >&2
  echo "Please install JDK 25 (e.g., 'brew install openjdk@25' or via SDKMAN) and try again." >&2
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
