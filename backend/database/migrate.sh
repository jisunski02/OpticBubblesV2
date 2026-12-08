#!/usr/bin/env bash
# Applies every migration in database/migrations that the given database has not seen yet, in file-name order, and records it.
# Usage: database/migrate.sh <database-name>
set -euo pipefail
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
source "$HERE/_mysql.sh"

DB="${1:?Usage: migrate.sh <database-name>}"

mysql_admin "$DB" -e "CREATE TABLE IF NOT EXISTS schema_migrations (
    version    VARCHAR(100) NOT NULL PRIMARY KEY,
    applied_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4"

applied=0
for file in "$HERE"/migrations/*.sql; do
    version="$(basename "$file" .sql)"
    seen="$(mysql_admin "$DB" -N -B -e "SELECT COUNT(*) FROM schema_migrations WHERE version = '$version'")"
    if [ "$seen" = "0" ]; then
        echo "applying $version"
        mysql_admin "$DB" < "$file"
        mysql_admin "$DB" -e "INSERT INTO schema_migrations (version) VALUES ('$version')"
        applied=$((applied + 1))
    fi
done
echo "$DB: $applied migration(s) applied"
