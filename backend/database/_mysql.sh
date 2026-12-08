# Sourced by the scripts in this folder: finds the MySQL/MariaDB command-line client and sets how to log in as the
# local administrator. Override with MYSQL_BIN and MYSQL_ADMIN_ARGS (for example "-u root -pSECRET") if yours differs.
if [ -z "${MYSQL_BIN:-}" ]; then
    for candidate in "$(command -v mysql 2>/dev/null)" /Applications/XAMPP/xamppfiles/bin/mysql /opt/homebrew/bin/mysql /usr/local/bin/mysql /usr/bin/mysql; do
        if [ -n "$candidate" ] && [ -x "$candidate" ]; then MYSQL_BIN="$candidate"; break; fi
    done
fi
if [ -z "${MYSQL_BIN:-}" ]; then echo "Could not find the mysql client. Set MYSQL_BIN." >&2; exit 1; fi
MYSQL_ADMIN_ARGS="${MYSQL_ADMIN_ARGS:--u root}"
mysql_admin() { "$MYSQL_BIN" $MYSQL_ADMIN_ARGS --default-character-set=utf8mb4 "$@"; }
