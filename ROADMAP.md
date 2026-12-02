# Development roadmap

Status as of 2026-12-02: The Phase 5.3 warehouse API is implemented in the repository. Runtime verification remains pending. “Reported built” means conversation progress, not independently verified local implementation. Audit before changing. Do not equate phases completed with production readiness.

| Phase | Status | Scope |
|---|---|---|
| 1 Database | Reported built | V1–V7 schema; V8 adjustment later; migration reproducibility outstanding |
| 2 Backend foundation | Reported built | Entities, repositories, services, database integration |
| 3 Authentication/authorization | Reported built | Login, tenant context, roles/permissions |
| 4 Inventory operations | Reported built, frontend verification outstanding | Receive, move, ship, adjust, history |
| 5 Catalog management | In progress | Products, packaging, warehouses, locations, UI |
| 6 User administration | Pending | User creation, membership/roles, enable/disable, password lifecycle |
| 7 Barcode integration | Pending | Scan labels, generation/printing, scanner workflows |
| 8 Advanced analytics | Pending | Reports, trends, filters, exports |
| 9 Production readiness | Pending | Testing, integrity/security, deployment, monitoring, backup/recovery |

## Phase 5 detailed continuation
5.1 Products: request records, ItemDto, repository changes, service, controller supplied. InventoryUnitRepository existsByOrganization_IdAndItem_Id added. Verify UOM restrictions and existing active catalog methods.
5.2 Packaging: create/update requests, PackagingTypeDto, repo, service, controller supplied. Correct DTO lengths against actual schema (older V3 says 100/255). Verify no updatedAt field.
5.3 Warehouses: `/api/warehouses` supports list, detail, create, edit, activate and deactivate under `MANAGE_WAREHOUSES`. Warehouse codes are scoped to the organization and normalized to uppercase. Blank country defaults to USA. Deactivation checks active locations, non-shipped units and nonzero balances. Receiving holds a shared warehouse lock that serializes it with deactivation. Packaging and warehouse request lengths match V2/V3. Verified by Java 21 compilation. Phase 5.4 must acquire the warehouse lock before location creation or activation so its writes participate in the same protocol.
5.4 Locations: create/update DTOs, DTO, repository/supporting queries, service/controller. MANAGE_LOCATIONS. Scoped warehouse and parent validation, code unique within warehouse, prevent parent cycles/cross-warehouse parents, block deactivation if non-shipped inventory or active descendants; require active warehouse/parent for activation. Do not move a location between warehouses with existing references; propose safe rule. Confirm allowed location types from actual code and business requirements. Preserve existing catalog lookups. Coordinate lock protocol with receiving/movement and warehouse management.
5.5 Frontend: inspect actual latest index.html; add catalog management screens for items, packaging, warehouses, locations. Permission-aware navigation, active/inactive filters, create/edit/status actions, CSRF, escaped text, error handling, catalog refresh, preserve theme. Verify transaction history and adjustment UI actually integrated. Avoid rewriting unrelated pages.

## Later phases
6: tenant-scoped user administration; distinguish global user enabled from membership active, prevent cross-tenant account changes, protect last admin and self-lockout, secure invitation/password reset, session revocation and audit. Confirm membership switching policy before implementation.
7: label_code unique per tenant, choose barcode format and hardware after pilot requirements; manual input fallback, keyboard-wedge scanner, label printing, scan-to-receive/move/ship with explicit confirmation. Test real devices and duplicate scans.
8: aggregate on-hand by warehouse/location/item, historical receive/ship/adjust trends, date filters, CSV export, pagination and tenant-safe queries. Do not mix incompatible UOMs. Clarify report semantics and time zones.
9: see TECHNICAL_DEBT.md. Establish acceptance tests, fix migration drift, security review, AWS deployment design, CI/CD, HTTPS, secrets, backups and restore drill, observability, operational runbook, pilot sign-off. Advanced analytics may follow pilot if user approves; no production launch before safety gates.
