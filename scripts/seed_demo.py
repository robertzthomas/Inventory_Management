#!/usr/bin/env python3
"""Load a new, isolated distribution-center organization into a development database."""

import argparse
import getpass
import os
import random
import subprocess
from datetime import datetime, timedelta, timezone
from zoneinfo import ZoneInfo

ZONE = ZoneInfo("America/Chicago")
PRODUCTS = [
    ("APP-100", "Crewneck T-shirts", "EA", 0.45),
    ("HOM-210", "Cotton towel sets", "SET", 1.8),
    ("KIT-320", "Insulated drinkware", "EA", 0.76),
    ("PET-415", "Pet travel bowls", "EA", 0.52),
    ("OFF-540", "Desk organizers", "EA", 1.1),
    ("ELC-620", "USB-C charging cables", "EA", 0.13),
    ("OUT-710", "Camping lanterns", "EA", 1.6),
    ("BEA-825", "Personal care gift kits", "KIT", 1.25),
]
LOCATIONS = ["A-01", "A-02", "B-01", "B-02", "C-01", "STAGING"]


def quote(value):
    return "'" + value.replace("'", "''") + "'"


def timestamp(value):
    return quote(value.strftime("%Y-%m-%d %H:%M:%S"))


def seed_sql(password_hash, now):
    rng = random.Random(4133)
    yield "START TRANSACTION;"
    yield "INSERT INTO organizations (name, slug) VALUES ('Harbor & Main Distribution', 'harbor-main-demo');"
    yield "SET @org = LAST_INSERT_ID();"
    yield "INSERT INTO organization_roles (organization_id, name) VALUES (@org, 'Organization Administrator');"
    yield "SET @role = LAST_INSERT_ID();"
    yield f"INSERT INTO users (email, password_hash, first_name, last_name) VALUES ('user', {quote(password_hash)}, 'Demo', 'Operator');"
    yield "SET @actor = LAST_INSERT_ID();"
    yield "INSERT INTO organization_memberships (organization_id, user_id, role_id) VALUES (@org, @actor, @role);"
    yield """
        INSERT INTO warehouses (organization_id, name, code, city, state, country, time_zone)
        VALUES (@org, 'Harbor & Main Central DC', 'HMC-01', 'Joliet', 'IL', 'USA', 'America/Chicago');
    """
    yield "SET @warehouse = LAST_INSERT_ID();"
    for index, code in enumerate(LOCATIONS):
        kind = "STAGING" if code == "STAGING" else "STORAGE"
        yield f"INSERT INTO locations (organization_id, warehouse_id, name, code, location_type) VALUES (@org, @warehouse, '{code}', '{code}', '{kind}');"
        yield f"SET @location{index} = LAST_INSERT_ID();"
    for index, name in enumerate(["Corrugated case", "Reusable tote", "Shrink-wrapped carton"]):
        yield f"INSERT INTO packaging_types (organization_id, name) VALUES (@org, '{name}');"
        yield f"SET @pack{index} = LAST_INSERT_ID();"
    for index, (sku, name, uom, _) in enumerate(PRODUCTS):
        yield f"INSERT INTO items (organization_id, sku, name, unit_of_measure) VALUES (@org, '{sku}', '{name}', '{uom}');"
        yield f"SET @item{index} = LAST_INSERT_ID();"

    def event(kind, when, serial, source, destination, qty, net):
        utc = timestamp(when.astimezone(timezone.utc))
        local = timestamp(when)
        yield f"""
            INSERT INTO inventory_transactions
                (organization_id, warehouse_id, transaction_type, reference_number,
                 performed_by, transaction_date, transaction_utc, created_at)
            VALUES (@org, @warehouse, '{kind}', 'HMC-DEMO-{serial:04}', @actor, {local}, {utc}, {utc});
        """
        yield f"""
            INSERT INTO inventory_transaction_lines
                (organization_id, transaction_id, inventory_unit_id,
                 from_location_id, to_location_id, quantity, weight, created_at,
                 item_id_snapshot, sku_snapshot, item_name_snapshot, uom_snapshot, unit_number_snapshot)
            SELECT @org, LAST_INSERT_ID(), unit.id, {source}, {destination}, {qty}, {net:.3f}, {utc},
                 item.id, item.sku, item.name, item.unit_of_measure, unit.pallet_number
            FROM inventory_units unit
            JOIN items item ON item.organization_id = unit.organization_id AND item.id = unit.item_id
            WHERE unit.organization_id = @org AND unit.id = @unit{serial};
        """

    active = {}
    serial = 0
    days = 35
    for offset in range(days - 1, -1, -1):
        day = now - timedelta(days=offset)
        midnight = day.replace(hour=0, minute=0, second=0, microsecond=0)
        span = (now - midnight) if offset == 0 else timedelta(hours=17)
        received_at = midnight + span * 0.25
        moved_at = midnight + span * 0.55
        shipped_at = midnight + span * 0.80
        local_factor = 2 if day.weekday() >= 5 else 5
        for _ in range(local_factor + rng.randrange(5)):
            serial += 1
            index = rng.randrange(len(PRODUCTS))
            location = rng.randrange(len(LOCATIONS))
            qty = rng.randrange(12, 145, 6)
            packaging = rng.randrange(3)
            packages = rng.randrange(2, 13)
            tare = packages * 1.25 + 16
            net = round(qty * PRODUCTS[index][3], 3)
            utc = timestamp(received_at.astimezone(timezone.utc))
            yield f"""
                INSERT INTO inventory_units
                    (organization_id, warehouse_id, location_id, item_id, packaging_type_id,
                     pallet_number, label_code, gross_weight, tare_weight, package_count,
                     quantity, status, created_at, updated_at)
                VALUES (@org, @warehouse, @location{location}, @item{index}, @pack{packaging},
                        'HMC-{serial:04}', 'HMC-LABEL-{serial:04}', {net + tare:.3f}, {tare:.3f},
                        {packages}, {qty}, 'AVAILABLE', {utc}, {utc});
            """
            yield f"SET @unit{serial} = LAST_INSERT_ID();"
            yield from event("RECEIVE", received_at, serial, "NULL", f"@location{location}", qty, net)
            active[serial] = (location, qty, net)

        for pallet in rng.sample(list(active), min(len(active), rng.randrange(1, 5))):
            source, qty, net = active[pallet]
            destination = (source + rng.randrange(1, len(LOCATIONS))) % len(LOCATIONS)
            yield f"UPDATE inventory_units SET location_id=@location{destination}, updated_at={timestamp(moved_at.astimezone(timezone.utc))} WHERE organization_id=@org AND id=@unit{pallet};"
            yield from event("MOVE", moved_at, pallet, f"@location{source}", f"@location{destination}", qty, net)
            active[pallet] = (destination, qty, net)

        for pallet in rng.sample(list(active), min(len(active), rng.randrange(local_factor))):
            source, qty, net = active.pop(pallet)
            yield f"UPDATE inventory_units SET status='SHIPPED', location_id=NULL, updated_at={timestamp(shipped_at.astimezone(timezone.utc))} WHERE organization_id=@org AND id=@unit{pallet};"
            yield from event("SHIP", shipped_at, pallet, f"@location{source}", "NULL", qty, net)

    yield """
        INSERT INTO inventory_balances (organization_id, warehouse_id, location_id, item_id,
                                        total_quantity, total_weight, pallet_count)
        SELECT organization_id, warehouse_id, location_id, item_id,
               SUM(quantity), SUM(net_weight), COUNT(*)
        FROM inventory_units
        WHERE organization_id = @org AND status = 'AVAILABLE'
        GROUP BY organization_id, warehouse_id, location_id, item_id;
    """
    yield "COMMIT;"
    yield f"SELECT 'Harbor & Main demo loaded: {serial} pallets, {len(active)} on hand, {days} activity days';"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--development-database", required=True, help="Target development database name")
    parser.add_argument("--socket", help="Path to the local MySQL socket")
    parser.add_argument("--port", type=int, help="Local TCP port when using TCP")
    parser.add_argument("--mysql-user", default="root")
    parser.add_argument("--ask-mysql-password", action="store_true")
    args = parser.parse_args()
    password = os.getenv("NORTHLINE_DEMO_PASSWORD") or getpass.getpass("Demo password for user: ")
    if len(password) < 8 or len(password.encode()) > 72:
        parser.error("Use a demo password between 8 characters and 72 UTF-8 bytes.")
    hashed = subprocess.check_output(
        ["htpasswd", "-niBC", "12", "user"], input=password + "\n", text=True,
    ).strip().split(":", 1)[1]

    command = ["mysql", "--no-defaults", "--batch", "--skip-column-names", "-u", args.mysql_user]
    if args.port:
        command += ["--host=127.0.0.1", f"--port={args.port}", "--protocol=TCP"]
    elif args.socket:
        command += [f"--socket={args.socket}", "--protocol=SOCKET"]
    if args.ask_mysql_password:
        command.append("-p")
    command.append(args.development_database)
    script = "\n".join(seed_sql(hashed, datetime.now(ZONE)))
    subprocess.run(command, input=script, text=True, check=True)


if __name__ == "__main__":
    main()
