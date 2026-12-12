# Northline Inventory

Northline Inventory is a multi-tenant warehouse application built with Java 21, Spring Boot, and MySQL 8.4.

## Local development

Set `DB_PASSWORD` for the local MySQL account and run `sh mvnw spring-boot:run`. The app listens on port 8080 by default. Flyway applies pending migrations on startup. Use a disposable database for schema and workflow checks.

## Invitations and password recovery

Set these values in the application's runtime environment.

| Setting | Purpose |
| --- | --- |
| `NORTHLINE_PUBLIC_BASE_URL` | Public HTTPS origin used in email links. Local mail capture can use an HTTP localhost origin. |
| `NORTHLINE_MAIL_FROM` | Sender address approved by the mail relay. |
| `SPRING_MAIL_HOST`, `SPRING_MAIL_PORT` | SMTP relay host and port. |
| `SPRING_MAIL_USERNAME`, `SPRING_MAIL_PASSWORD` | Relay credentials supplied through the runtime secret configuration. |
| `NORTHLINE_SMTP_AUTH`, `NORTHLINE_SMTP_STARTTLS` | Both default to `true`. Set them to `false` for a disposable localhost mail capture that requires neither. |

Organization admins send invitations from **Users**. An invitation expires after 48 hours. Sending another invitation to the same address replaces the previous link. Once the recipient completes signup, the link is consumed and the account can sign in to the inviting organization.

New passwords must contain at least 12 characters, including a letter, a number, and a special character. Users request password recovery from the login page. Recovery links expire after 30 minutes. The app limits recovery email to one request per account every five minutes. Organization admins can remove a user from their organization. Removal preserves prior activity, appears in the membership audit, and can be reviewed with **Show removed users**. Membership role and status changes invalidate the affected membership's prior sessions. Password reset invalidates the account's prior sessions.

## Inventory labels

In **Inventory**, open **Print label** for an inventory unit or find it by label code. Receiving also offers **Receive and view label**. You can type a code, scan it into the field, or generate one in the form.

For the **Zebra ZT421**, choose the printer profile and the installed printhead resolution (203 or 300 dpi). Select 4 × 6, 3 × 2, 6 × 4, 6 × 8 inches, or enter the measured stock dimensions. Northline's Zebra preview accepts widths of 51–168 mm and heights of 25.4–300 mm. Select the matching Zebra queue and stock in the browser print dialog and print at 100% with headers and footers off. The Phomemo D520BT profile remains available. [Zebra specifications](https://www.zebra.com/us/en/products/printers/industrial/zt400-series/zt421.html)

Use the **Alacrity MJ-20-20-R** in keyboard mode (Wedge or Bluetooth HID) with a matching keyboard layout and a CR terminator. Select **Inventory → Find by label** and scan a Northline QR to look up its saved code. In **Receive inventory**, scan into the label field, fill out the rest of the form, and submit the receipt explicitly. Typed entry is also available. [Alacrity quick-start guide](https://alacritydirect.com/wp-content/uploads/2024/07/MJ-2020R-QuickStartGuideV1.1.pdf)

## Scanner-only warehouse operations

Pair the Alacrity scanner in keyboard HID mode with a signed-in phone, tablet, or workstation. Open the **Scanner setup guide** using the scanner icon in the header. Once paired, leave the signed-in dashboard in the foreground on an awake, unlocked device within range. An Inbound or Outbound QR opens Scanner mode automatically when there is no active text field or dialog. You can also open **Inventory → Scanner mode** directly. Enable sound on the device if you want scan acknowledgments. After setup, the operator can work from the printed QR labels.

- **Inbound.** Scan **Inbound mode** once. Scan a unit already received in Northline, then scan its destination QR. Wait for confirmation, then repeat the unit and location scans. For Sunrise, use the product locations **GR-A**, **GR-C**, **POW**, **FLUFF**, **CHUNK**, **RES**, and **LDPE**.
- **Outbound.** In Scanner mode, create a named load under **Outbound loads** and print its Outbound and Finish QR pair. One physical stage can hold multiple open loads. Scan the chosen load’s outbound QR, then scan each unit assigned to it. When the truck is loaded, scan its Finish QR or use **Mark shipped** beside that load in the app. Other loads at the same stage stay staged.
- **Cancel or resume.** Scan **Cancel scan mode** to clear the station’s current mode. Scan the load’s outbound QR to resume from the same or another authorized device. Previously staged units stay in place.
- **Scan or print.** Open **Workspace → Connect** for inbound, cancel, location, and open outbound load QR codes. Search for an available or staged unit to display its label. Scan directly from the screen or open a code to print it.
- **Manage locations.** Use **Catalog → Locations** to create, edit, reactivate, or deactivate locations. Use `STAGING` for the inbound stage and `OUTBOUND_SCAN` for the outbound stage.

## Warehouse-local reporting and demo data

Set a warehouse’s IANA timezone under **Catalog → Warehouses**. **Analytics** shows Monday–Sunday activity using that timezone. The product movement chart defaults to bars and also offers a line view. Daily view shows seven days for the selected Monday–Sunday week. Pick any date to jump to its week. Weekly view compares the current week to date with four prior weeks. Select products, direction, and quantity or net weight. The product-mix donut shows each product’s share of inbound or outbound weight for a selected day or week. New events store UTC instants. Older events without a UTC value use their recorded date as warehouse-local time. Existing warehouses initially use UTC until configured.

After Flyway applies V16, load the isolated distribution-center demo into a development database. The seed prompts for the demo password and uses the literal username `user`. It adds one organization and rolls back if the organization slug or username already exists.

```sh
python3 scripts/seed_demo.py --development-database northline_inventory --socket /tmp/mysql.sock
```

## Supersack receiving

A warehouse configured for supersack receiving can receive a pallet by entering its product, total gross weight, and one to five sacks. Northline receives the pallet into the warehouse’s inbound staging location. Tare is 65 lb for the first sack plus 6 lb per additional sack. Net weight and quantity are calculated from gross weight. Choose a saved CLO or MLO load, or use **Add load** to save a new load ID. Confirm the suggested pallet position or enter a different one. The pallet ID and QR match, for example `CLO-BIN2260087-3`.

## Inventory workspace

Use **Inventory** to filter inventory units by warehouse, location, product, or status. Use **Manually edit** to update an available unit’s ID, label, product, packaging, stock measurements, or location in its warehouse. Every save requires a reason. Use **Receiving** to add stock.

Choose **Bulk edit inventory** to select up to 100 available inventory units across table pages. Move them to a common destination in the same warehouse or ship them. Every unit receives its usual transaction history entry. A failed item rolls back the entire batch.

Before upgrading an existing database to V14, back it up and stop inventory writes. The migration merges duplicate balance rows by warehouse, item, and location, retains the original rows in `inventory_balance_merge_archive`, and enforces a unique balance scope. Reconcile balances with available and staged units as part of the upgrade check.

Organization admins can set the Overview heading and message with **Edit header** and style the message as a page warning.

## Repeatable MySQL regression checks

The MySQL regression workflow runs on pushes and pull requests. It uses a disposable MySQL 8.4 service. Locally, point the suite at an isolated MySQL instance with permission to create and delete its temporary `northline_test_*` databases. Java 21, the MySQL client, Python 3, and `htpasswd` are required.

```sh
sh mvnw -DskipTests test-compile dependency:build-classpath -Dmdep.outputFile=target/test-classpath
python3 scripts/mysql_regression.py --mysql-port 33067 --classpath target/test-classpath
```

Set `NORTHLINE_TEST_MYSQL_PASSWORD` if that test server requires a password. The suite checks clean migrations, an upgrade from V15, cross-tenant reads, CSRF and permissions, concurrent receiving and edits, bulk rollback, scanner put-away and load isolation, and inventory balance reconciliation.
