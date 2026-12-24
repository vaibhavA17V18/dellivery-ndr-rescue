from pathlib import Path
import subprocess

env = dict(
    line.split("=", 1)
    for line in Path(".env").read_text().splitlines()
    if line.strip() and not line.lstrip().startswith("#")
)

services = ["tms", "ndr", "ai"]
results = []


def execute(user, password, query):
    return subprocess.run(
        [
            "docker", "run", "--rm", "-i",
            "--network", "dellivery_default",
            "-e", "PGPASSWORD",
            "postgres:17",
            "psql", "-X", "-w",
            "-h", "postgres",
            "-U", user,
            "-d", "dellivery",
            "-v", "ON_ERROR_STOP=1",
            "-At", "-c", query
        ],
        env={**__import__("os").environ,
             "PGPASSWORD": password},
        capture_output=True,
        text=True
    )


def verify(name, passed):
    results.append(passed)
    print(f"{'PASS' if passed else 'FAIL'} | {name}")


for service in services:
    user = f"{service}_user"
    password = env[f"{service.upper()}_DB_PASSWORD"]

    result = execute(
        user, password,
        "SELECT current_user, current_schema();"
    )

    verify(
        f"{service}: login and default schema",
        result.returncode == 0
        and result.stdout.strip() == f"{user}|{service}"
    )

    result = execute(
        user, "intentionally_wrong_password",
        "SELECT 1;"
    )

    verify(
        f"{service}: wrong password rejected",
        result.returncode != 0
        and "password authentication failed" in result.stderr
    )

    result = execute(user, password, f"""
        BEGIN;
        CREATE TABLE {service}.__verification_test (id INT);
        INSERT INTO {service}.__verification_test VALUES (1);
        SELECT id FROM {service}.__verification_test;
        ROLLBACK;
    """)

    verify(
        f"{service}: own schema read/write",
        result.returncode == 0
        and "1" in result.stdout.splitlines()
    )

    for other in services:
        if other == service:
            continue

        result = execute(user, password, f"""
            BEGIN;
            CREATE TABLE {other}.__verification_test (id INT);
            ROLLBACK;
        """)

        verify(
            f"{service}: cannot create table in {other}",
            result.returncode != 0
            and "permission denied for schema" in result.stderr
        )

        result = execute(user, password, f"""
            SELECT has_schema_privilege(
                current_user, '{other}', 'USAGE'
            );
        """)

        verify(
            f"{service}: no access to {other} schema",
            result.returncode == 0
            and result.stdout.strip() == "f"
        )

print(f"\nTotal: {sum(results)}/{len(results)} passed")

if not all(results):
    raise SystemExit(1)
