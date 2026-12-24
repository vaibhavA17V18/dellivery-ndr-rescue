from pathlib import Path

env = {}

for line in Path(".env").read_text().splitlines():
    if line.strip() and not line.startswith("#"):
        key, value = line.split("=", 1)
        env[key] = value
import re

services = ["tms", "ndr", "ai"]

sql = [
    "BEGIN;",
    "REVOKE ALL ON DATABASE dellivery FROM PUBLIC;",
    "REVOKE ALL ON SCHEMA public FROM PUBLIC;"
]

for service in services:
    username = f"{service}_user"
    password = env[f"{service.upper()}_DB_PASSWORD"]

    if not re.fullmatch(r"[0-9a-f]{64}", password):
        raise ValueError(f"Invalid password for {service}")

    sql.append(f"""
        DO $$
        BEGIN
            IF NOT EXISTS (
                SELECT 1 FROM pg_roles
                WHERE rolname = '{username}'
            ) THEN
                CREATE ROLE {username} LOGIN;
            END IF;
        END $$;

        ALTER ROLE {username} PASSWORD '{password}';
    """)
	
    sql.append(f"""
        GRANT CONNECT ON DATABASE dellivery TO {username};

        CREATE SCHEMA IF NOT EXISTS {service}
        AUTHORIZATION {username};

        ALTER ROLE {username} IN DATABASE dellivery
        SET search_path TO {service};
    """)

import subprocess

sql.append("COMMIT;")

subprocess.run(
    [
        "docker", "compose", "exec", "-T", "postgres",
        "sh", "-c",
        'PGPASSWORD="$POSTGRES_PASSWORD" exec psql -X -w '
        '-U postgres -d dellivery -v ON_ERROR_STOP=1'
    ],
    input="\n".join(sql),
    text=True,
    check=True,
    capture_output=True
)

print("Database users and schemas created successfully.")
