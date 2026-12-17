#!/usr/bin/env python3
"""Run the Northline HTTP and MySQL regression suite against disposable databases."""

import argparse
import concurrent.futures
from datetime import date, timedelta
from decimal import Decimal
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

    def http(self, agent, path, fields=None, method=None, csrf=None, binary=False, warehouse_scope=None):
        headers = {}
        data = None
        if fields is not None:
            api = path.startswith("/api/")
            headers["Content-Type"] = "application/json" if api else "application/x-www-form-urlencoded"
            data = (json.dumps(fields) if api else urlencode(fields)).encode()
        if csrf:
            headers["X-CSRF-TOKEN"] = csrf
        scope = getattr(agent, "warehouse_scope", None) if warehouse_scope is None else warehouse_scope
        if path.startswith("/api/") and (method in {"POST", "PUT", "PATCH", "DELETE"} or fields is not None):
            if scope is not None:
                headers["X-Warehouse-Scope"] = str(scope)
        try:
            response = agent.open(Request(self.base + path, data=data, method=method, headers=headers), timeout=15)
        except HTTPError as error:
            response = error
        with response:
            body = response.read()
            return response.status, response.geturl(), body if binary else body.decode()

    def sign_in(self, username):
        agent = self.client()
        code, _, login = self.http(agent, "/login")
        assert code == 200
        csrf = re.search(r'name="_csrf"\s+value="([^"]+)"', login).group(1)
        code, url, page = self.http(agent, "/login", {
            "username": username, "password": self.password, "_csrf": csrf
        })
        assert code == 200 and url == self.base + "/"
        agent.warehouse_scope = json.loads(self.http(agent, "/api/inventory/catalog")[2])["homeWarehouseId"]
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

    def seed_sunrise_upgrade(self):
        hashed = subprocess.check_output(["htpasswd", "-niBC", "12", "sunrise-admin"],
                                         input=self.password + "\n", text=True).strip().split(":", 1)[1]
        self.sql(f"""
            INSERT INTO organizations (name, slug) VALUES ('Sunrise', 'sunrise-test');
            SET @org = LAST_INSERT_ID();
            INSERT INTO organization_roles (organization_id, name)
                VALUES (@org, 'Organization Administrator');
            SET @role = LAST_INSERT_ID();
            INSERT INTO users (email, password_hash, first_name, last_name)
                VALUES ('sunrise-admin', '{hashed}', 'Sunrise', 'Admin');
            INSERT INTO organization_memberships (organization_id, user_id, role_id)
                VALUES (@org, LAST_INSERT_ID(), @role);
            INSERT INTO warehouses (organization_id, name, code)
                VALUES (@org, 'Sunrise Test Warehouse', 'TEST-WH-01');
            SET @home = LAST_INSERT_ID();
            INSERT INTO locations (organization_id, warehouse_id, name, code)
                VALUES (@org, @home, 'Storage', 'STORAGE');
            SET @storage = LAST_INSERT_ID();
            INSERT INTO locations (organization_id, warehouse_id, name, code, location_type)
                VALUES (@org, @home, 'Outbound', 'OUT', 'OUTBOUND_SCAN');
            INSERT INTO items (organization_id, name, sku, unit_of_measure)
                VALUES (@org, 'Product', 'PRODUCT', 'EA');
            SET @item = LAST_INSERT_ID();
            INSERT INTO packaging_types (organization_id, name) VALUES (@org, 'Box');
            SET @pack = LAST_INSERT_ID();
            INSERT INTO inventory_units (organization_id, warehouse_id, location_id, item_id,
                packaging_type_id, pallet_number, label_code, gross_weight, quantity)
            VALUES (@org, @home, @storage, @item, @pack, 'P1', 'L1', 10, 1),
                   (@org, @home, @storage, @item, @pack, 'P2', 'L2', 15, 1),
                   (@org, @home, @storage, @item, @pack, 'P3', 'L3', 20, 1);
            INSERT INTO inventory_balances (organization_id, warehouse_id, location_id,
                item_id, total_quantity, total_weight, pallet_count)
            VALUES (@org, @home, @storage, @item, 3, 45, 3);
            INSERT INTO inventory_transactions (organization_id, warehouse_id, transaction_type, transaction_utc)
                VALUES (@org, @home, 'RECEIVE', UTC_TIMESTAMP(6));
            SET @tx = LAST_INSERT_ID();
            INSERT INTO inventory_transaction_lines
                (organization_id, transaction_id, inventory_unit_id, to_location_id, quantity, weight)
            SELECT organization_id, @tx, id, location_id, quantity, net_weight
            FROM inventory_units WHERE warehouse_id = @home;
        """)

    def sunrise_warehouse_access(self):
        agent, csrf = self.sign_in("sunrise-admin")
        catalog = json.loads(self.http(agent, "/api/inventory/catalog")[2])
        warehouses = {warehouse["name"]: warehouse["id"] for warehouse in catalog["warehouses"]}
        home, sample = warehouses["spring_valley"], warehouses["sample_warehouse"]
        assert catalog["homeWarehouseId"] == home
        for column in ("pallet", "product", "location", "weight", "status", "received", "actions"):
            for direction in ("ASC", "DESC"):
                path = f"/api/inventory/units?warehouseId={home}&size=1&sortBy={column}&direction={direction}"
                code, _, body = self.http(agent, path)
                assert code == 200, (column, body)
                if column == "weight":
                    assert json.loads(body)["rows"][0]["weight"] == (10 if direction == "ASC" else 20)
        code, _, body = self.http(agent, f"/api/inventory/units?warehouseId={sample}")
        assert code == 200, body
        stock = json.loads(body)
        assert stock["total"] == 2
        assert self.sql(f"SELECT SUM(pallet_count) FROM inventory_balances WHERE warehouse_id={sample}") == "2"

        for warehouse, inbound, weight in [(home, 3, 45), (sample, 2, 25), (None, 5, 70)]:
            query = "" if warehouse is None else f"?warehouseId={warehouse}"

            def scoped(path):
                code, _, body = self.http(agent, path + query)
                assert code == 200, body
                return json.loads(body)

            report = scoped("/api/inventory/analytics/activity")
            assert sum(flow["units"] for day in report["days"] for flow in day["productFlows"]) == inbound
            overview = scoped("/api/inventory/overview")
            assert overview["stock"]["onHand"] == inbound
            assert overview["stock"]["weight"] == weight
            assert sum(product["weight"] for product in overview["products"]) == weight
            receiving = scoped("/api/inventory/receiving/today")
            assert receiving["units"] == inbound, (warehouse, receiving, inbound)
            receipts = scoped("/api/inventory/receiving/receipts")["rows"]
            assert len(receipts) == inbound
            assert sum(row["weight"] for row in receipts) == weight
            locations = scoped("/api/inventory/locations/stock")
            assert sum(location["onHand"] for location in locations) == inbound
            expected_warehouses = {home, sample} if warehouse is None else {warehouse}
            assert {row["warehouseId"] for row in locations} == expected_warehouses
            assert {row["id"] for row in scoped("/api/warehouses")} == expected_warehouses
            assert {row["warehouseId"] for row in scoped("/api/locations")} == expected_warehouses
            history = scoped("/api/inventory/transactions")["content"]
            assert {row["warehouseId"] for row in history} == expected_warehouses

        lookup = "/api/inventory/lookup?labelCode=L1&warehouseId="
        assert self.http(agent, lookup + str(home))[0] == 200
        assert self.http(agent, lookup + str(sample))[0] == 404

        unit = stock["rows"][0]["inventoryUnitId"]
        assert self.http(agent, "/api/inventory/ship", {"inventoryUnitId": unit}, csrf=csrf)[0] == 403
        assert self.http(agent, "/api/inventory/bulk",
                         {"action": "SHIP", "inventoryUnitIds": [unit]}, csrf=csrf)[0] == 403
        assert self.http(agent, f"/api/warehouses/{sample}", method="GET")[0] == 200
        assert self.http(agent, f"/api/warehouses/{sample}/deactivate", method="PATCH", csrf=csrf)[0] == 403
        lane = next(location["id"] for location in catalog["locations"]
                    if location["warehouseId"] == sample and location["locationType"] == "OUTBOUND_SCAN")
        assert self.http(agent, "/api/inventory/scanner/loads",
                         {"locationId": lane, "name": "Blocked load"}, csrf=csrf)[0] == 403
        home_unit = int(self.sql(f"SELECT MIN(id) FROM inventory_units WHERE warehouse_id={home}"))
        for scope in ("", str(sample)):
            assert self.http(agent, "/api/inventory/ship", {"inventoryUnitId": home_unit},
                             csrf=csrf, warehouse_scope=scope)[0] == 403
            assert self.http(agent, "/api/overview/header",
                             {"title": "Blocked", "message": "Blocked", "warning": False},
                             method="PUT", csrf=csrf, warehouse_scope=scope)[0] == 403
        assert self.http(agent, "/api/inventory/bulk",
                         {"action": "SHIP", "inventoryUnitIds": [home_unit]}, csrf=csrf)[0] == 200
        for query, expected in [("", {home}), (f"?warehouseId={home}", {home}), (f"?warehouseId={sample}", set())]:
            code, _, body = self.http(agent, "/api/inventory/shipments" + query)
            assert code == 200, body
            assert {row["warehouseId"] for row in json.loads(body)} == expected

        receipts_path = "/api/inventory/receiving/receipts"
        home_rows = json.loads(self.http(agent, f"{receipts_path}?warehouseId={home}")[2])["rows"]
        sample_rows = json.loads(self.http(agent, f"{receipts_path}?warehouseId={sample}")[2])["rows"]
        shipped = next(row for row in home_rows if row["unitId"] == home_unit)
        available = next(row for row in home_rows if row["status"] == "AVAILABLE")

        def delete_receipt(row, **kwargs):
            return self.http(agent, f"{receipts_path}/{row['id']}", method="DELETE", csrf=csrf, **kwargs)[0]

        assert delete_receipt(sample_rows[0]) == 403
        assert delete_receipt(available, warehouse_scope="") == 403
        assert delete_receipt(shipped) == 400
        assert delete_receipt(available) == 204
        assert delete_receipt(available) == 204
        refreshed = json.loads(self.http(agent, f"{receipts_path}?warehouseId={home}")[2])["rows"]
        assert len(refreshed) == 2 and available["id"] not in {row["id"] for row in refreshed}
        today = json.loads(self.http(agent, f"/api/inventory/receiving/today?warehouseId={home}")[2])
        assert today["units"] == 2
        assert self.sql(f"SELECT SUM(pallet_count) FROM inventory_balances WHERE warehouse_id={home}") == "1"
        audit = json.loads(self.http(agent, f"/api/inventory/transactions?warehouseId={home}&type=VOID_RECEIPT")[2])
        assert audit["totalElements"] == 1

        # A load already registered to another warehouse may only be viewed there or company-wide.
        shared_load = "CLO-BIN2260125"
        sample_unit = sample_rows[0]["unitId"]
        self.sql(f"""
            UPDATE inventory_units
            SET pallet_number='{shared_load}-21', label_code='{shared_load}-22'
            WHERE id={sample_unit};
            INSERT INTO supersack_receiving_loads (organization_id, warehouse_id, load_code)
                SELECT organization_id, id, '{shared_load}' FROM warehouses WHERE id={sample};
            UPDATE warehouses SET next_supersack_label=2260001 WHERE id={home};
            INSERT INTO locations (organization_id, warehouse_id, name, code, location_type)
                SELECT organization_id, id, 'Incoming', 'INCOMING', 'STAGING' FROM warehouses WHERE id={home};
            INSERT INTO packaging_types (organization_id, name)
                SELECT organization_id, 'Supersack' FROM warehouses WHERE id={home};
        """)
        loads_path = "/api/inventory/receive/supersacks/loads"
        assert self.http(agent, loads_path, {"warehouseId": home, "loadCode": shared_load}, csrf=csrf)[0] == 400
        assert self.http(agent, loads_path, {"warehouseId": home, "loadCode": shared_load},
                         csrf=csrf, warehouse_scope="")[0] == 403
        code, _, body = self.http(agent, loads_path + f"?warehouseId={home}")
        assert code == 200, body
        assert shared_load not in {row["loadCode"] for row in json.loads(body)}
        for query in ("", f"?warehouseId={sample}"):
            code, _, body = self.http(agent, loads_path + query)
            assert code == 200 and shared_load in {row["loadCode"] for row in json.loads(body)}, body
        load_receipts = receipts_path + f"?warehouseId={home}&loadCode={shared_load}"
        code, _, body = self.http(agent, load_receipts)
        assert code == 200 and json.loads(body)["rows"] == [], body
        code, _, body = self.http(agent, receipts_path + f"?loadCode={shared_load}")
        assert code == 200 and [row["warehouseId"] for row in json.loads(body)["rows"]] == [sample], body
        units = f"/api/inventory/units?status=ON_HAND&search={shared_load}"
        assert json.loads(self.http(agent, units + f"&warehouseId={home}")[2])["total"] == 0
        assert [row["warehouseId"] for row in json.loads(self.http(agent, units)[2])["rows"]] == [sample]
        item = int(self.sql(f"SELECT item_id FROM inventory_units WHERE id={sample_unit}"))
        payload = {"warehouseId": home, "itemId": item, "grossWeight": 2000, "packageCount": 1,
                   "loadCode": shared_load, "palletSequence": 23}
        code, _, body = self.http(agent, "/api/inventory/receive/supersacks", payload, csrf=csrf)
        assert code == 400 and "another warehouse" in body, body
        code, _, body = self.http(agent, load_receipts)
        assert code == 200 and json.loads(body)["rows"] == [], body

        for number in range(2260201, 2260212):
            self.sql(f"""
                INSERT INTO supersack_receiving_loads (organization_id, warehouse_id, load_code)
                SELECT organization_id, id, 'CLO-BIN{number}' FROM warehouses WHERE id={sample};
            """)
        scoped_loads = json.loads(self.http(agent, loads_path + f"?warehouseId={sample}")[2])
        all_loads = json.loads(self.http(agent, loads_path)[2])
        assert len(scoped_loads) == 10
        assert len(all_loads) == 12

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

    def location_permissions(self, admin, token, warehouse, location):
        self.sql(f"""
            SET @org=(SELECT organization_id FROM warehouses WHERE id={warehouse});
            INSERT INTO organization_roles (organization_id,name) VALUES (@org,'Warehouse Manager');
            SET @role=LAST_INSERT_ID();
            INSERT INTO users (email,password_hash,first_name,last_name)
                SELECT 'manager@example.test',password_hash,'Test','Manager' FROM users WHERE email='user';
            INSERT INTO organization_memberships (organization_id,user_id,role_id)
                VALUES (@org,LAST_INSERT_ID(),@role);
        """)
        manager, manager_token = self.sign_in("manager@example.test")
        operations = "/api/locations"
        details = f"{operations}/{location}"
        update = {"name": "Location permission test", "code": "LOC-PERM"}
        create = update | {"warehouseId": warehouse}
        for path, method, body in [
            (operations, "GET", None), (details, "GET", None),
            (operations, "POST", create), (details, "PUT", update),
            (details + "/activate", "PATCH", None), (details + "/deactivate", "PATCH", None),
        ]:
            code, _, response = self.http(manager, path, body, method, manager_token)
            assert code == 403, (path, method, response)
        assert self.http(admin, operations)[0] == 200
        code, _, response = self.http(admin, operations, create, "POST", token)
        assert code == 201, response
        assert self.http(admin, f"{operations}/{json.loads(response)['id']}/deactivate",
                         method="PATCH", csrf=token)[0] == 200
        filters = json.loads(self.http(manager, "/api/inventory/filters")[2])
        assert location in {entry["id"] for entry in filters["locations"]}
        print("Location management is admin-only while inventory location filters remain available.", flush=True)

    def supersack_receiving(self, admin, token, warehouse, item):
        stage = int(self.sql(f"""
            SELECT id FROM locations WHERE warehouse_id={warehouse} AND location_type='STAGING' LIMIT 1
        """))
        self.sql(f"""
            UPDATE warehouses SET next_supersack_label=2260001 WHERE id={warehouse};
            INSERT INTO packaging_types (organization_id,name)
            SELECT organization_id,'Supersack' FROM warehouses WHERE id={warehouse}
            ON DUPLICATE KEY UPDATE name='Supersack';
        """)
        path = "/api/inventory/receive/supersacks"
        payload = {"warehouseId": warehouse, "itemId": item, "grossWeight": 6200,
                   "packageCount": 3, "loadCode": "CLO-BIN2260087", "palletSequence": 1}
        assert self.http(admin, path, payload | {"packageCount": 6}, csrf=token)[0] == 400
        assert self.http(admin, path, payload | {"grossWeight": 77}, csrf=token)[0] == 400
        loads = path + "/loads"
        self.sql(f"""
            INSERT INTO supersack_receiving_loads (organization_id, warehouse_id, load_code)
            SELECT organization_id, id, legacy.load_code FROM warehouses
            CROSS JOIN (
                SELECT 'CLO-BIN2260125' AS load_code UNION ALL SELECT 'CLO-BIN2260124'
                UNION ALL SELECT 'MLO-BIN2260094' UNION ALL SELECT 'MLO-BIN2260093'
            ) legacy WHERE id={warehouse};
        """)
        load_query = loads + f"?warehouseId={warehouse}"
        code, _, body = self.http(admin, load_query)
        assert code == 200, body
        assert [row["loadCode"] for row in json.loads(body)] == [
            "MLO-BIN2260094", "CLO-BIN2260125", "MLO-BIN2260093", "CLO-BIN2260124",
        ]
        new_load = {"warehouseId": warehouse, "loadCode": "MLO-BIN2260095"}
        assert self.http(admin, loads, new_load, csrf=token)[0] == 204
        assert self.http(admin, loads, new_load, csrf=token)[0] == 204
        assert self.http(admin, loads, new_load | {"loadCode": "2260095"}, csrf=token)[0] == 400
        for prefix, position in [("CLO", 1), ("CLO", 2), ("CLO", 3), ("MLO", 1)]:
            receipt = payload | {"loadCode": f"{prefix}-BIN2260087", "palletSequence": position}
            code, _, body = self.http(admin, path, receipt, csrf=token)
            assert code == 201, body
            unit = json.loads(body)["inventoryUnitId"]
            values = self.sql(f"""
                SELECT label_code,pallet_number,location_id,package_count,tare_weight,net_weight,quantity
                FROM inventory_units WHERE id={unit}
            """).split("\t")
            pallet_id = f"{prefix}-BIN2260087-{position}"
            assert values == [pallet_id, pallet_id, str(stage), "3", "77.000", "6123.000", "6123.000"]
            code, _, label = self.http(admin, f"/inventory/labels/{unit}")
            assert code == 200 and pallet_id in label
            assert f'<span class="load-number">{prefix}-BIN2260087</span>' in label
            assert f"Unit #:{position} -" in label and "NW: 6123 Lbs" in label
            assert self.http(admin, path, receipt, csrf=token)[0] == 400
        assert self.http(admin, loads, new_load, csrf=token)[0] == 204
        code, _, body = self.http(admin, load_query)
        assert code == 200, body
        assert json.loads(body) == [
            {"loadCode": "MLO-BIN2260087", "nextPosition": 2, "otherWarehousePallets": 0},
            {"loadCode": "CLO-BIN2260087", "nextPosition": 4, "otherWarehousePallets": 0},
            {"loadCode": "MLO-BIN2260095", "nextPosition": 1, "otherWarehousePallets": 0},
            {"loadCode": "MLO-BIN2260094", "nextPosition": 1, "otherWarehousePallets": 0},
            {"loadCode": "CLO-BIN2260125", "nextPosition": 1, "otherWarehousePallets": 0},
            {"loadCode": "MLO-BIN2260093", "nextPosition": 1, "otherWarehousePallets": 0},
            {"loadCode": "CLO-BIN2260124", "nextPosition": 1, "otherWarehousePallets": 0},
        ]
        load_code = "CLO-BIN2260087"
        label_path = f"/inventory/receiving/labels?warehouseId={warehouse}&loadCode={load_code}"
        code, _, body = self.http(admin, label_path)
        assert code == 200, body
        assert body.count('class="label product-label"') == 3
        assert all(f"{load_code}-{position}" in body for position in (1, 2, 3))
        assert body.count(f'<span class="load-number">{load_code}</span>') == 3
        assert all(f"Unit #:{position} -" in body for position in (1, 2, 3))
        assert "NW: " in body
        assert "MLO-BIN2260087-1" not in body
        assert 'id="labelCopies"' in body and 'value="3"' in body
        assert self.http(admin, label_path.replace(load_code, "CLO-BIN2260125"))[0] == 404
        self.sql(f"""
            UPDATE inventory_transactions
            SET transaction_utc = transaction_utc - INTERVAL 2 DAY,
                transaction_date = transaction_date - INTERVAL 2 DAY
            WHERE warehouse_id={warehouse} AND reference_number='{load_code}' AND transaction_type='RECEIVE'
            ORDER BY id LIMIT 1;
        """)
        receipts = f"/api/inventory/receiving/receipts?warehouseId={warehouse}"
        code, _, body = self.http(admin, receipts + f"&loadCode={load_code}")
        assert code == 200, body
        receipt_rows = json.loads(body)["rows"]
        assert {row["palletNumber"] for row in receipt_rows} == {f"{load_code}-{n}" for n in (1, 2, 3)}
        assert sum(row["packageCount"] for row in receipt_rows) == 9
        old = next(row for row in receipt_rows if row["palletNumber"] == f"{load_code}-1")
        assert old["id"] not in {row["id"] for row in json.loads(self.http(admin, receipts)[2])["rows"]}
        delete = f"/api/inventory/receiving/receipts/{old['id']}"
        assert self.http(admin, delete, method="DELETE", csrf=token)[0] == 400
        assert self.http(admin, delete + f"?loadCode={load_code}", method="DELETE", csrf=token)[0] == 204
        remaining = json.loads(self.http(admin, receipts + f"&loadCode={load_code}")[2])["rows"]
        assert len(remaining) == 2 and sum(row["packageCount"] for row in remaining) == 6
        print("Supersack receiving preserves load receipts across days and supports audited corrections.", flush=True)

    def scanner_workflow(self, admin, token, viewer, viewer_token, warehouse):
        organization = int(self.sql(f"SELECT organization_id FROM warehouses WHERE id={warehouse}"))
        self.sql(f"""
            INSERT INTO locations (organization_id,warehouse_id,code,name,location_type)
            VALUES ({organization},{warehouse},'REG-STAGE-A','Stage A','OUTBOUND_SCAN'),
                   ({organization},{warehouse},'REG-RETIRED','Retired','STORAGE');
            UPDATE locations SET active=FALSE WHERE code='REG-RETIRED';
        """)
        lane = int(self.sql("SELECT id FROM locations WHERE code='REG-STAGE-A'"))
        locations = json.loads(self.http(admin, "/api/inventory/filters")[2])["locations"]
        assert "REG-RETIRED" not in {location["code"] for location in locations}
        candidates = self.sql("SELECT id,label_code,location_id FROM inventory_units WHERE status='AVAILABLE' AND location_id IS NOT NULL ORDER BY id LIMIT 3").splitlines()
        first, label, source = candidates[0].split("\t")
        third, third_label, _ = candidates[2].split("\t")
        second, second_label = self.sql(f"""
            SELECT id,label_code FROM inventory_units
            WHERE status='AVAILABLE' AND id NOT IN ({first},{third})
              AND item_id <> (SELECT item_id FROM inventory_units WHERE id={first})
            ORDER BY id LIMIT 1
        """).split("\t")
        target = int(self.sql(f"SELECT id FROM locations WHERE warehouse_id={warehouse} AND location_type='STORAGE' AND id<>{source} LIMIT 1"))
        assert self.http(admin, f"/inventory/scanner-labels/OUTBOUND?locationId={lane}")[0] == 200
        assert self.http(admin, f"/inventory/scanner-labels/LOCATION?locationId={lane}")[0] == 404

        def scan(action, payload, expected=200, agent=admin, csrf=token):
            code, _, body = self.http(agent, "/api/inventory/scanner/" + action, payload, csrf=csrf)
            assert code == expected, (action, code, body)
            return json.loads(body)

        scan("putaway", {"locationId": target, "labelCode": label})
        assert self.sql(f"SELECT location_id FROM inventory_units WHERE id={first}") == str(target)
        scan("open", {"locationId": lane}, 403, viewer, viewer_token)
        first_stage = scan("loads", {"locationId": lane, "name": "99"})
        assert first_stage["name"] == "1"
        load = first_stage["id"]
        other_load = scan("loads", {"locationId": lane})["id"]
        third_load = scan("loads", {"locationId": lane})["id"]
        scan("open", {"locationId": lane}, 400)
        assert scan("open", {"locationId": lane, "loadId": load})["loadId"] == load
        assert self.http(admin, f"/inventory/scanner-labels/DONE?locationId={lane}&loadId={load}")[0] == 200
        images = [
            "/inventory/scanner-labels/INBOUND/image",
            f"/inventory/scanner-labels/LOCATION/image?locationId={target}",
            f"/inventory/scanner-labels/LOAD/image?locationId={lane}&loadId={load}",
            f"/inventory/scanner-labels/DONE/image?locationId={lane}&loadId={load}",
            f"/inventory/labels/{first}/image",
        ]
        for path in images:
            code, _, body = self.http(admin, path, binary=True)
            assert code == 200 and body.startswith(b"\x89PNG\r\n\x1a\n"), path
        assert self.http(viewer, f"/inventory/labels/{first}/image", binary=True)[0] == 404
        assert self.http(viewer, images[2], binary=True)[0] == 403
        first_scan = {"locationId": lane, "loadId": load, "labelCode": label}
        assert scan("stage", first_scan)["units"] == 1
        assert scan("stage", first_scan)["units"] == 0
        stage_path = f"/api/inventory/stages?warehouseId={warehouse}"
        manual = {"locationId": lane, "loadId": load, "unitId": int(second)}
        scan("stage-unit", manual, 403, viewer, viewer_token)
        assert scan("stage-unit", manual)["units"] == 1
        scan("stage-unit", manual, 400)
        stages = {row["id"]: row for row in json.loads(self.http(admin, stage_path)[2])}
        assert stages[other_load]["pallets"] == []
        scan("finish", {"locationId": lane, "loadId": load, "expectedCount": 1}, 400)
        pallets = stages[load]["pallets"]
        assert len(pallets) == 2 and all(p["gross"] >= p["net"] > 0 for p in pallets)
        scan("stage", {"locationId": lane, "loadId": other_load, "labelCode": label}, 400)
        scan("stage", {"locationId": lane, "loadId": other_load, "labelCode": third_label})
        assert self.sql(f"SELECT CONCAT(status,':',location_id) FROM inventory_units WHERE id={first}") == f"STAGED:{lane}"
        path = f"/api/inventory/overview?warehouseId={warehouse}"
        combined = json.loads(self.http(admin, path)[2])
        available = json.loads(self.http(admin, path + "&availableOnly=true")[2])
        assert combined["stock"]["onHand"] - available["stock"]["available"] == 3
        assert available["stock"]["weight"] == combined["stock"]["availableWeight"]
        assert available["stock"]["products"] == combined["stock"]["availableProducts"]
        scoped = json.loads(self.http(admin, f"/api/inventory/units?warehouseId={warehouse}&locationId={lane}&status=STAGED")[2])
        assert scoped["total"] == 3 and scoped["stock"]["availableWeight"] == 0
        locations = json.loads(self.http(admin, f"/api/inventory/locations/stock?warehouseId={warehouse}")[2])
        stage_stock = next(row for row in locations if row["locationId"] == lane)
        assert stage_stock["onHand"] == 3 and stage_stock["availableWeight"] == 0
        assert scan("finish", {"locationId": lane, "loadId": load})["units"] == 2
        assert self.sql(f"SELECT COUNT(*) FROM inventory_units WHERE id IN ({first},{second}) AND status='SHIPPED' AND location_id IS NULL") == "2"
        assert self.sql(f"SELECT CONCAT(status,':',location_id) FROM inventory_units WHERE id={third}") == f"STAGED:{lane}"
        stages = {row["id"]: row for row in json.loads(self.http(admin, stage_path)[2])}
        assert load not in stages and len(stages[other_load]["pallets"]) == 1
        shipment_path = "/api/inventory/shipments"
        code, _, body = self.http(admin, shipment_path)
        assert code == 200, body
        shipments = json.loads(body)
        matching = [shipment for shipment in shipments if shipment["id"] == load]
        assert len(matching) == 1 and all(shipment["id"] != other_load for shipment in shipments)
        summary = matching[0]
        assert summary["palletCount"] == 2 and summary["product"] == "Multiple"
        assert summary["loadName"] == "1" and summary["shippedFrom"] == "REG-STAGE-A"
        details = f"{shipment_path}/{warehouse}/{load}/pallets"
        code, _, body = self.http(admin, details)
        assert code == 200, body
        pallets = json.loads(body, parse_float=Decimal)
        assert len(pallets) == 2 and len({pallet["sku"] for pallet in pallets}) == 2
        assert sum(pallet["weight"] for pallet in pallets) == Decimal(str(summary["totalWeight"]))
        assert json.loads(self.http(viewer, shipment_path)[2]) == []
        assert json.loads(self.http(viewer, details)[2]) == []
        assert stages[other_load]["name"] == "1" and stages[third_load]["name"] == "2"
        another_admin, another_token = self.sign_in("user")
        with concurrent.futures.ThreadPoolExecutor(max_workers=2) as executor:
            tasks = [executor.submit(scan, "loads", {"locationId": lane}, 200, agent, csrf)
                     for agent, csrf in [(admin, token), (another_admin, another_token)]]
            assert sorted(task.result()["name"] for task in tasks) == ["3", "4"]
        scan("finish", {"locationId": lane, "loadId": load}, 400)
        scan("finish", {"locationId": lane, "loadId": other_load})
        other = next(row for row in json.loads(self.http(admin, shipment_path)[2]) if row["id"] == other_load)
        assert other["palletCount"] == 1 and other["product"] != "Multiple"
        stages = json.loads(self.http(admin, stage_path)[2])
        assert [stage["name"] for stage in stages] == ["1", "2", "3"]
        assert stages[0]["id"] == third_load
        cancel = {"locationId": lane, "loadId": third_load, "expectedCount": 0}
        scan("cancel", cancel, 403, viewer, viewer_token)
        assert scan("cancel", cancel)["units"] == 0
        scan("cancel", cancel, 400)
        stages = json.loads(self.http(admin, stage_path)[2])
        assert [stage["name"] for stage in stages] == ["1", "2"]
        cancel["loadId"] = stages[0]["id"]
        originals = self.sql(f"""
            SELECT MIN(id), COALESCE(location_id, 0) FROM inventory_units
            WHERE warehouse_id={warehouse} AND status='AVAILABLE'
            GROUP BY location_id ORDER BY location_id LIMIT 3
        """).splitlines()
        assert len(originals) == 3
        for original in originals:
            scan("stage-unit", {"locationId": lane, "loadId": cancel["loadId"],
                                "unitId": int(original.split()[0])})
        scan("cancel", cancel, 400)
        assert scan("cancel", cancel | {"expectedCount": 3})["units"] == 3
        for original in originals:
            unit, location = original.split()
            assert self.sql(f"""SELECT COALESCE(location_id, 0) FROM inventory_units
                WHERE id={unit} AND status='AVAILABLE' AND outbound_load_id IS NULL""") == location
        remaining = json.loads(self.http(admin, stage_path)[2])
        assert len(remaining) == 1 and remaining[0]["name"] == "1" and remaining[0]["id"] == stages[1]["id"]
        print("Empty and populated stage cancellation, stale counts and location restoration passed.")
        print("Scanner put-away, tenant permissions, repeat scans, isolated loads, and stale finish protection passed.", flush=True)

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
        today = date.fromisoformat(report["today"])
        for chosen in [today, today - timedelta(days=75)]:
            url = f"/api/inventory/analytics/activity?warehouseId={warehouse}&weekOf={chosen}"
            code, _, body = self.http(admin, url)
            assert code == 200, body
            week = json.loads(body)
            monday = chosen - timedelta(days=chosen.weekday())
            assert [day["date"] for day in week["days"]] == [
                (monday + timedelta(days=offset)).isoformat() for offset in range(7)
            ]
        assert self.http(admin, f"/api/inventory/analytics/activity?warehouseId={warehouse}&weekOf={today + timedelta(days=1)}")[0] == 400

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
        self.location_permissions(admin, token, warehouse, location)
        self.scanner_workflow(admin, token, viewer, viewer_token, warehouse)
        self.supersack_receiving(admin, token, warehouse, item)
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
            upgrade.seed_sunrise_upgrade()
            upgrade.start()
            assert upgrade.sql("SELECT MAX(CAST(version AS UNSIGNED)) FROM flyway_schema_history WHERE success=1") == str(latest)
            assert upgrade.sql("SELECT COUNT(*) FROM organizations WHERE slug='upgrade-fixture'") == "1"
            upgrade.sunrise_warehouse_access()
            upgrade.stop()
            print(f"V15-to-V{latest} upgrade, Sunrise warehouse access, and analytics passed.", flush=True)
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
