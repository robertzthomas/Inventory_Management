# Technical debt and production gates

All items open unless verified in current repository. User deferred formal tests during feature development; do not mistake this for permission to deploy untested code.

## Critical: data integrity and migration reproducibility
- V7 in inspected older ZIP explicitly SELECT 1 after manual schema recovery. Compare actual SHOW CREATE TABLE output with clean Flyway V1–V8 install. Identify missing constraints/indexes/generated columns. Design forward migration(s) safe for both existing and fresh databases; do not edit applied migration checksums or run repair blindly.
- Reconcile inventory balances against non-shipped units grouped by org/warehouse/item/location; define STAGED semantics, null location and zero-balance handling. Detect orphaned/mismatched tenant relationships. Verify generated net weight precision and overflow, positive counts/quantity and exact decimal arithmetic.
- Coordinate catalog deactivation/UOM changes and receiving/movement with shared lock protocol and consistent ordering. Phase 5.3 coordinates receiving and warehouse deactivation with shared and exclusive warehouse locks. Location creation and activation must lock the warehouse before writing. Verify this on disposable MySQL. Item/UOM and packaging coordination remains open. Consider current reads under MySQL repeatable read, deadlocks/retries and transactional isolation. Test concurrent duplicate receiving, move/ship/adjust same pallet, deactivation vs receive, location/warehouse activation races. Avoid retrying non-idempotent requests blindly.
- Add stale-form detection/versioning where needed; current movement/adjustment may apply to newer state than UI displayed. Add idempotency strategy for scanner/network retries. Validate balance contribution before adjustment; package-only adjustment currently skips balance validation. Ensure all mutations rollback if any write fails.
- Warehouse name and packaging request limits now match the checked-in V2/V3 migrations. The warehouse API supplies the USA default for blank country and checks the normalized warehouse code length. Compare the deployed schema and review other DTO constraints, collation, uniqueness races and error messages.
- Preserve historical meaning when names/UOM change; current history may display current item/location names. Consider immutable snapshots or catalog audit events. No destructive deletion of referenced records.

## Critical: security
- Integration tests for every permission and tenant boundary, including guessed IDs, cross-org parent/location/warehouse relationships, disabled users/memberships/orgs, unauthorized admin operations. Never trust client-side visibility or supplied tenant ID. Test CSRF, session invalidation, authentication failures, password lifecycle, brute-force protections, secure cookies and HTTPS.
- Verify no test credentials or secrets committed; use environment/secret manager, least privilege DB account, restricted networking. Review dependency vulnerabilities, input/output encoding, XSS, error leakage, logs and exports. Audit user/catalog changes. Protect last administrator and avoid cross-tenant global user changes.

## Functional testing
- Compile with Maven wrapper, run unit and integration tests on disposable MySQL matching production; avoid H2-only tests for native SQL/generated columns. Test clean migration and upgrade from real schema shape. Test DTO validation, 400/403/409 and proposed 404 behavior, pagination, duplicate codes, soft deactivation/reactivation, transaction rollback, inventory totals and audit history.
- Verify all reported frontend integrations locally: receiving, movement, shipping, adjustment, activity/history, catalog management. Check dark/light, mobile, CSRF, error feedback, empty states, reload/page restoration, stale options, permissions and escaping. User noted minor frontend bugs without exhaustive list. History artifact was present in conversation workspace but local integration not confirmed.
- Test barcode hardware and label printing when implemented. Pilot acceptance with realistic warehouse workflows and data; no real data until backup/recovery and security checks pass.

## Performance and maintainability
- Inspect N+1 queries in history and dashboard; use targeted entity graphs/projections, pagination, appropriate indexes and EXPLAIN. OrganizationContext repeats membership/user queries; optimize without stale authorization. Avoid loading entire warehouse history into browser. Add structured logging and correlation IDs without sensitive data. Improve API error contract (missing resources often 400 instead of 404). Review transaction boundaries and DB-managed timestamp refresh behavior.
- Confirm custom field scope and implementation; V6 schema alone does not mean feature complete. Define status lifecycle, cross-warehouse transfer and partial shipping only with approved requirements. Keep UOM semantics clear; no mixing unlike units.

## Deployment gates
- Agree AWS architecture, cost and tenancy model; separate dev/staging/prod. CI/CD build/test/security checks, controlled migrations, rollback plan. TLS, private database, secrets rotation, least privilege IAM, health checks, logs/metrics/alerts, capacity and load tests.
- Automated encrypted backups, retention, point-in-time recovery if supported, documented and tested restore, recovery objectives. Reconciliation checks and incident runbook. No production launch until integrity, security, migration, backup/restore and pilot acceptance gates are signed off.

## Handoff limitations
Only older archive file inventory and V2/V3/V7 SQL were inspected during handoff; current local repository and database not validated. Later implementation is based on conversation reports and supplied code. Reconcile before modifying; do not assume any phase is fully tested. No production credentials included. Update this document with actual evidence and newly discovered issues.
