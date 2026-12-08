#!/usr/bin/env bash
# Gives the application account exactly the access it needs. Every table gets SELECT, INSERT, UPDATE and DELETE except the audit
# log, which gets SELECT and INSERT only, so even a bug in the application (or a stolen password) cannot rewrite history.
# Usage: database/grant.sh <database-name> <app-user>
set -euo pipefail
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
source "$HERE/_mysql.sh"

DB="${1:?Usage: grant.sh <database-name> <app-user>}"
APP_USER="${2:?Usage: grant.sh <database-name> <app-user>}"

for host in localhost 127.0.0.1; do
    mysql_admin -e "REVOKE ALL PRIVILEGES, GRANT OPTION FROM '$APP_USER'@'$host'" 2>/dev/null || true
    for table in $(mysql_admin "$DB" -N -B -e "SHOW TABLES"); do
        case "$table" in
            audit_log) privileges="SELECT, INSERT" ;;
            schema_migrations) continue ;;
            *) privileges="SELECT, INSERT, UPDATE, DELETE" ;;
        esac
        mysql_admin -e "GRANT $privileges ON \`$DB\`.\`$table\` TO '$APP_USER'@'$host'"
    done
done
mysql_admin -e "FLUSH PRIVILEGES"
echo "$DB: grants set for $APP_USER"
