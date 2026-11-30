#!/usr/bin/env bash
# From the repository root. Use a dedicated teaching database.
set -euo pipefail
: "${FLYWAY_URL:?Set JDBC URL of the teaching database}"
flyway -locations=filesystem:src/main/resources/db/migration,filesystem:src/main/resources/db/vendor/postgresql migrate
flyway -configFiles=module5-flyway.conf migrate
