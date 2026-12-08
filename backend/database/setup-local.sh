#!/usr/bin/env bash
# One command to get a working local database: creates the database, applies the migrations, creates a limited application
# account (never root), grants it only what it needs, and writes backend/.env if there is none. Safe to run again.
# Usage: backend/database/setup-local.sh
set -euo pipefail
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
BACKEND="$(cd "$HERE/.." && pwd)"
source "$HERE/_mysql.sh"

DB_NAME="${DB_NAME:-opticbubbles_dev}"
DB_USER="${DB_USER:-opticbubbles_app}"
ENV_FILE="$BACKEND/.env"

if [ -f "$ENV_FILE" ] && grep -q '^DB_PASSWORD=' "$ENV_FILE"; then
    DB_PASSWORD="$(grep '^DB_PASSWORD=' "$ENV_FILE" | head -1 | cut -d= -f2-)"
else
    DB_PASSWORD="$(openssl rand -hex 16)"
fi

mysql_admin -e "CREATE DATABASE IF NOT EXISTS \`$DB_NAME\` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci"
"$HERE/migrate.sh" "$DB_NAME"

for host in localhost 127.0.0.1; do
    mysql_admin -e "CREATE USER IF NOT EXISTS '$DB_USER'@'$host' IDENTIFIED BY '$DB_PASSWORD'"
    mysql_admin -e "ALTER USER '$DB_USER'@'$host' IDENTIFIED BY '$DB_PASSWORD'"
done
"$HERE/grant.sh" "$DB_NAME" "$DB_USER"

if [ ! -f "$ENV_FILE" ]; then
    cat > "$ENV_FILE" <<ENV
APP_ENV=local
DB_HOST=127.0.0.1
DB_PORT=3306
DB_NAME=$DB_NAME
DB_USER=$DB_USER
DB_PASSWORD=$DB_PASSWORD
MAIL_DRIVER=outbox
ENV
    echo "wrote $ENV_FILE"
fi
echo "ready: database $DB_NAME, account $DB_USER (see backend/.env)"
