#!/usr/bin/env python3
"""Run the Northline HTTP and MySQL regression suite against disposable databases."""

import argparse
import concurrent.futures
from http.cookiejar import CookieJar
import json
import os
from pathlib import Path
import re
import secrets
import socket
import subprocess
import tempfile
import time
from urllib.error import HTTPError, URLError
from urllib.parse import urlencode
from urllib.request import HTTPCookieProcessor, Request, build_opener


class Suite:
    def __init__(self, args, database, log):
        self.args = args
        self.database = database
        self.log = log
        self.password = "Regression-" + secrets.token_hex(10) + "!"
        self.mysql_env = os.environ | {"MYSQL_PWD": args.mysql_password}
        self.client_options = [
            "mysql", "--no-defaults", "--protocol=TCP", "--host=127.0.0.1",
            f"--port={args.mysql_port}", f"--user={args.mysql_user}", "--batch",
            "--skip-column-names", "--unbuffered",
        ]
        self.datasource = f"jdbc:mysql://127.0.0.1:{args.mysql_port}/{database}"
        with socket.socket() as listener:
            listener.bind(("127.0.0.1", 0))
            self.port = listener.getsockname()[1]
        self.base = f"http://127.0.0.1:{self.port}"

    def sql(self, statement, database=None):
        return subprocess.check_output(
            [*self.client_options, database or self.database, "-e", statement],
            text=True, env=self.mysql_env,
        ).strip()

    def start(self):
        env = os.environ | {
            "SPRING_DATASOURCE_URL": self.datasource,
            "SPRING_DATASOURCE_USERNAME": self.args.mysql_user,
            "SPRING_DATASOURCE_PASSWORD": self.args.mysql_password,
            "SERVER_PORT": str(self.port),
            "SERVER_ADDRESS": "127.0.0.1",
            "SPRING_DEVTOOLS_RESTART_ENABLED": "false",
        }
        self.app = subprocess.Popen(
            ["java", "-cp", self.args.classpath, "org.application.Application"],
            env=env, stdout=self.log, stderr=subprocess.STDOUT,
        )
        for _ in range(120):
            if self.app.poll() is not None:
                raise RuntimeError(f"Application exited on {self.database}")
            try:
                if self.http(self.client(), "/login")[0] == 200:
                    return
            except (URLError, TimeoutError):
                time.sleep(.25)
        raise TimeoutError("Application startup timed out")

    def stop(self):
        if getattr(self, "app", None) and self.app.poll() is None:
            self.app.terminate()
            self.app.wait(timeout=15)

    @staticmethod
    def client():
        return build_opener(HTTPCookieProcessor(CookieJar()))

    def http(self, agent, path, fields=None, method=None, csrf=None):
        headers = {}
        data = None
        if fields is not None:
            api = path.startswith("/api/")
            headers["Content-Type"] = "application/json" if api else "application/x-www-form-urlencoded"
            data = (json.dumps(fields) if api else urlencode(fields)).encode()
        if csrf:
            headers["X-CSRF-TOKEN"] = csrf
        try:
            response = agent.open(Request(self.base + path, data=data, method=method, headers=headers), timeout=15)
        except HTTPError as error:
            response = error
        with response:
            return response.status, response.geturl(), response.read().decode()

    def sign_in(self, username):
        agent = self.client()
        code, _, login = self.http(agent, "/login")
        assert code == 200
        csrf = re.search(r'name="_csrf"\s+value="([^"]+)"', login).group(1)
        code, url, page = self.http(agent, "/login", {
            "username": username, "password": self.password, "_csrf": csrf
        })
        assert code == 200 and url == self.base + "/"
        return agent, re.search(r'name="_csrf"\s+content="([^"]+)"', page).group(1)

    def seed(self):
        subprocess.run(["python3", "scripts/seed_demo.py", "--development-database", self.database,
                        "--port", str(self.args.mysql_port), "--mysql-user", self.args.mysql_user],
                       env=self.mysql_env | {"NORTHLINE_DEMO_PASSWORD": self.password}, check=True)
        self.sql("""
            INSERT INTO organizations (name, slug) VALUES ('Other client', 'other-client');
            SET @other = LAST_INSERT_ID();
            INSERT INTO organization_roles (organization_id, name) VALUES (@other, 'Viewer');
            SET @role = LAST_INSERT_ID();
            INSERT INTO users (email, password_hash, first_name, last_name)
                SELECT 'viewer@example.test', password_hash, 'Other', 'Viewer' FROM users WHERE email='user';
            INSERT INTO organization_memberships (organization_id, user_id, role_id)
                VALUES (@other, LAST_INSERT_ID(), @role);
        """)

    def receive_vs_deactivation(self, admin, token, warehouse, location, item, packaging):
        payload = {"warehouseId": warehouse, "locationId": location, "itemId": item,
                   "packagingTypeId": packaging, "palletNumber": "LOCK-TEST-1", "labelCode": "LOCK-LABEL",
                   "grossWeight": 12, "tareWeight": 2, "packageCount": 1, "quantity": 10}
        process = subprocess.Popen([*self.client_options, self.database], env=self.mysql_env,
                                   text=True, stdin=subprocess.PIPE, stdout=subprocess.PIPE)
        try:
            process.stdin.write(f"START TRANSACTION;\nUPDATE items SET active=FALSE WHERE id={item};\nSELECT 'locked';\n")
            process.stdin.flush()
            assert process.stdout.readline().strip() == "locked"
            with concurrent.futures.ThreadPoolExecutor(max_workers=1) as executor:
                receipt = executor.submit(self.http, admin, "/api/inventory/receive", payload, "POST", token)
                try:
                    time.sleep(.35)
                    assert not receipt.done(), "Receipt bypassed the item lock"
                finally:
                    process.stdin.write("COMMIT;\n")
                    process.stdin.flush()
                assert receipt.result()[0] == 400, "Receipt accepted an inactive item"
        finally:
            process.stdin.close()
            process.wait(timeout=10)
        assert self.sql("SELECT COUNT(*) FROM inventory_units WHERE pallet_number='LOCK-TEST-1'") == "0"
        self.sql(f"UPDATE items SET active=TRUE WHERE id={item}")

    def workflows(self):
        admin, token = self.sign_in("user")
        viewer, viewer_token = self.sign_in("viewer@example.test")
        warehouse = int(self.sql("SELECT id FROM warehouses LIMIT 1"))
        location, second_location, third_location = map(int, self.sql("SELECT id FROM locations ORDER BY id LIMIT 3").splitlines())
        item = int(self.sql("SELECT id FROM items ORDER BY id LIMIT 1"))
        packaging = int(self.sql("SELECT id FROM packaging_types ORDER BY id LIMIT 1"))
        page = "/api/inventory/units"
        code, _, data = self.http(admin, page + "?status=ON_HAND&size=2")
        assert code == 200, data
        stock = json.loads(data)
        assert len(stock["rows"]) == 2 and stock["total"] > 2
        assert json.loads(self.http(viewer, page + f"?warehouseId={warehouse}")[2])["total"] == 0
        assert self.http(viewer, "/api/items")[0] == 403
        assert self.http(viewer, "/api/inventory/bulk", {"action":"SHIP", "inventoryUnitIds":[1]}, csrf=viewer_token)[0] == 403
        assert self.http(admin, "/api/inventory/overview")[0] == 200
        assert not json.loads(self.http(viewer, "/api/inventory/filters")[2])["warehouses"]
        location_rows = json.loads(self.http(admin, "/api/inventory/locations/stock")[2])
        assert sum(row["onHand"] for row in location_rows) == stock["stock"]["onHand"]
        assert json.loads(self.http(viewer, "/api/inventory/locations/stock")[2]) == []
        day = json.loads(self.http(admin, f"/api/inventory/receiving/today?warehouseId={warehouse}")[2])
        assert day["units"] > 0 and day["timeZone"] == "America/Chicago"
        report = json.loads(self.http(admin, f"/api/inventory/analytics/activity?warehouseId={warehouse}")[2])
        assert report["timeZone"] == "America/Chicago" and report["comparison"]["current"]["inbound"] > 0
        assert sum(flow["units"] for day in report["days"] for flow in day["productFlows"]) > 0

        self.receive_vs_deactivation(admin, token, warehouse, location, item, packaging)
        before = self.sql("SELECT COUNT(*) FROM inventory_transactions")
        first, source = map(int, self.sql("SELECT id, location_id FROM inventory_units WHERE status='AVAILABLE' ORDER BY id LIMIT 1").split())
        second, destination = map(int, self.sql(f"""
            SELECT id, location_id FROM inventory_units
            WHERE status='AVAILABLE' AND id > {first} AND location_id <> {source} ORDER BY id LIMIT 1
        """).split())
        bulk = {"action":"MOVE", "inventoryUnitIds":[first, second], "destinationLocationId":destination}
        assert self.http(admin, "/api/inventory/bulk", bulk)[0] == 403
        code, _, body = self.http(admin, "/api/inventory/bulk", bulk, csrf=token)
        assert code == 400 and "rolled back" in body, body
        assert self.sql(f"SELECT location_id FROM inventory_units WHERE id={first}") == str(source)
        assert self.sql("SELECT COUNT(*) FROM inventory_transactions") == before
        target = next(candidate for candidate in [location, second_location, third_location] if candidate not in [source, destination])
        bulk["destinationLocationId"] = target
        assert self.http(admin, "/api/inventory/bulk", bulk, csrf=token)[0] == 200

        path = f"/api/inventory/units/{first}"
        editable = json.loads(self.http(admin, path + "/edit")[2])
        editable.update(unitNumber="REG-EDIT", quantity=8, reason="Regression fixture correction")
        another_admin, another_token = self.sign_in("user")
        with concurrent.futures.ThreadPoolExecutor(max_workers=2) as executor:
            requests = [
                executor.submit(self.http, admin, path, editable, "PUT", token),
                executor.submit(self.http, another_admin, path, editable, "PUT", another_token)
            ]
            assert sorted(task.result()[0] for task in requests) == [200, 400]
        assert self.http(admin, "/api/inventory/bulk", {"action":"SHIP", "inventoryUnitIds":[first, second]}, csrf=token)[0] == 200
        assert self.sql("SELECT SUM(pallet_count),SUM(total_quantity),SUM(total_weight) FROM inventory_balances") == self.sql(
            "SELECT COUNT(*),SUM(quantity),SUM(net_weight) FROM inventory_units WHERE status IN ('AVAILABLE','STAGED')")
        print("Inventory paging, tenant scope, catalog race, CSRF, bulk rollback, stale edits, and balance reconciliation passed.", flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--mysql-port", type=int, required=True)
    parser.add_argument("--mysql-user", default="root")
    parser.add_argument("--classpath", required=True)
    args = parser.parse_args()
    args.mysql_password = os.environ.get("NORTHLINE_TEST_MYSQL_PASSWORD", "")
    args.classpath = "target/classes:" + Path(args.classpath).read_text().strip()
    migrations = list(Path("src/main/resources/db/migration").glob("V*__*.sql"))
    latest = max(int(file.name.split("__", 1)[0][1:]) for file in migrations)
    suffix = secrets.token_hex(4)
    with tempfile.TemporaryFile() as log:
        suite = Suite(args, f"northline_test_{suffix}", log)
        upgrade = Suite(args, f"northline_test_upgrade_{suffix}", log)
        databases = [suite.database, upgrade.database]
        try:
            for database in databases:
                suite.sql(f"CREATE DATABASE {database}", "mysql")
            env = os.environ | {"NORTHLINE_TEST_URL": upgrade.datasource}
            subprocess.run(["java", "-cp", args.classpath, "scripts/TestMigrationBaseline.java", args.mysql_user],
                           env=env, check=True)
            upgrade.start()
            assert upgrade.sql("SELECT MAX(CAST(version AS UNSIGNED)) FROM flyway_schema_history WHERE success=1") == str(latest)
            assert upgrade.sql("SELECT COUNT(*) FROM organizations WHERE slug='upgrade-fixture'") == "1"
            upgrade.stop()
            print(f"V15-to-V{latest} Flyway upgrade passed.", flush=True)
            suite.start()
            assert suite.sql("SELECT COUNT(*) FROM flyway_schema_history WHERE success=1") == str(len(migrations))
            suite.seed()
            suite.workflows()
        except Exception:
            log.seek(0)
            print(log.read().decode(errors="replace"))
            raise
        finally:
            suite.stop()
            upgrade.stop()
            for database in databases:
                suite.sql(f"DROP DATABASE IF EXISTS {database}", "mysql")


if __name__ == "__main__":
    main()
