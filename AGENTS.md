# AGENTS.md

Repository-wide instructions for Codex, Antigravity, and other coding agents.

## 1. Repository map

This is a multi-service fashion e-commerce platform, not a single application.

- `backend/`: primary Java/Spring Boot REST API and business logic.
- `frontend/`: primary Next.js storefront and management portals; includes Next.js API route handlers/BFF code.
- `mcp-server/`: separate Node.js/TypeScript MCP server that calls the primary backend.
- `ai-chatbot-platform/`: separate AI chatbot application with its own Node.js backend, Next.js frontend, Prisma setup, and Compose file. It is distinct from `backend/modules/ai` and `mcp-server/`.
- `docs/`: architecture, tests, observability, audit reports, and diagrams.
- `observability/`: monitoring configuration.

For a behavior change, trace the relevant path end-to-end: frontend page/component → API route or rewrite → backend controller → service → repository/database → event/message/callback. Do not infer behavior from names alone. Read only the relevant code and documentation, not the whole repository.

## 2. Technology and version constraints

**Do not upgrade dependencies or frameworks as part of an ordinary feature/bug fix.** Version changes require an explicit task and compatibility analysis.

| Area | Current stack in repository |
|---|---|
| Main backend | Java 21, Spring Boot 3.2.3, Maven |
| Backend persistence | PostgreSQL 16, Spring Data JPA and `JdbcTemplate`, Flyway |
| Backend infrastructure | Redis 7, RabbitMQ 3, Spring Security, OAuth2, WebSocket, Actuator |
| Main frontend | Next.js 16 App Router, React 19.2, TypeScript 5, npm 10, Node 22 in CI/Docker |
| Frontend UI | Existing MUI and Tailwind CSS stack; reuse existing components/styles |
| MCP server | Node.js, TypeScript, Express, MCP SDK |
| AI chatbot app | Separate Node.js/TypeScript backend using Prisma, plus its own Next.js frontend |

Verify exact versions in `backend/pom.xml` and the relevant `package.json` before touching dependencies. Preserve lockfiles; use `npm ci`, not `npm install`, for reproducible installs.

## 3. Architecture and conventions

### Main Spring Boot backend

- Base package: `com.example.shop`.
- Shared code/configuration: `common/` and `config/`.
- Feature modules: `modules/<feature>/`, commonly organized into `controller/`, `service/`, `repository/`, `entity/`, and `dto/`.
- Existing features include auth/users/roles, products and product approval, resale, seller, supplier, orders/cart, payments, notifications/messaging, admin, AI/chat, and operational modules.
- Follow the existing module's structure. Do not introduce a new architecture, framework, or generic abstraction for a localized change.
- Keep controllers focused on HTTP binding; keep business rules and ownership checks in services and backend security boundaries.
- Reuse existing DTOs, validation, exceptions (`BusinessException`, `GlobalExceptionHandler`), response formats, repositories, and services.
- Both JPA and `JdbcTemplate` are used. Inspect the module's existing queries and transaction boundaries before choosing a persistence approach.

### Main Next.js frontend

- App Router pages/routes: `frontend/app/`.
- Reusable UI: `frontend/components/`; shared logic also exists in `hooks/`, `lib/`, `store/`, `data/`, and `types/`.
- `frontend/app/api/` contains route handlers/BFF endpoints. `frontend/next.config.ts` defines backend rewrites, including API, OAuth, management, and WebSocket paths.
- `frontend/middleware.ts` performs role-aware redirects/navigation. **It is not an authorization boundary.** Backend APIs must independently enforce permissions.
- Preserve existing server/client component boundaries, cookie forwarding, API proxy behavior, and env-variable conventions. Do not expose secrets through `NEXT_PUBLIC_*` or move authenticated server-side calls into browser code.
- Reuse the current UI system; avoid unrelated redesigns or adding another component library.

### Separate services

Do not confuse the three server-side projects: `backend/` (Java commerce API), `mcp-server/` (MCP tool proxy), and `ai-chatbot-platform/backend/` (separate AI app). Inspect the target service's own package scripts, config, tests, and data model before changing it.

## 4. Authorization and ownership

The application has customer/user and management roles, including Admin, Seller, Supplier, Shipper, and Employee/Staff. Actual access is defined by `SecurityConfig`, controller/method annotations such as `@PreAuthorize`, and service-level ownership checks. Never infer access from a frontend route or role name.

Non-negotiable rules:

1. Enforce every sensitive permission on the backend. Hidden buttons, disabled links, and middleware redirects do not secure APIs.
2. Check both role and resource ownership/relationship against the authenticated principal and persisted data. Never trust client-supplied user, seller, supplier, order, product, or owner IDs.
3. Admin-only moderation/review remains Admin-only. Do not broaden it to Seller, Supplier, Employee, or Staff without an explicit policy change.
4. Sellers can access only their own listings, inventory, orders, finance, and authorizations.
5. Suppliers can access only their own products, offers, inventory, requests, allocations, and finance.
6. Shipper/Staff/Employee permissions are limited to explicitly authorized operational actions; they do not imply Admin access.
7. Customers must not access another customer's private profile, order, cart, address, payment, or notification data.
8. Keep endpoints public only where the current backend security policy and business design require it. Never make an endpoint public to work around a UI/OAuth issue.

For an endpoint change, inspect `backend/src/main/java/com/example/shop/config/SecurityConfig.java`, controller annotations, and service ownership checks. Add negative tests for cross-role and cross-owner access.

## 5. Business invariants

### Product moderation and visibility

- Product create/update/delete may be mediated by product change requests and Admin review. Inspect `modules/productapproval/` before changing product mutations.
- Do not bypass approval by writing directly to product tables or calling a lower-level save method from a new endpoint.
- Public search, suggestions, detail pages, and related-product endpoints must respect existing active/approval/availability rules. Do not expose pending, inactive, rejected, or non-public products.
- Product identifiers are not universally UUIDs. Preserve each endpoint's identifier format; do not blindly parse product IDs as UUIDs.

### Supplier ↔ Seller resale

This is a multi-step domain workflow, not just a product-owner field. Existing concepts include:

- Supplier modes: `SUPPLY_ONLY` and `SUPPLY_AND_SELL`.
- Supplier-owned products, `SupplierProduct` offers, catalog flags, wholesale/commercial terms, MOQ, approval, and availability.
- Seller resale request statuses: `PENDING`, `APPROVED`, `REJECTED`, `CANCELLED`.
- Seller authorizations, Seller product listings, and Seller stock allocations.
- Catalog IDs can have explicit prefixes such as `LISTING:<uuid>` and `SUPPLIER:<uuid>`. These are not ordinary product IDs; resolve them through existing catalog code.

Preserve these rules:

1. A Supplier manages only its own products/offers.
2. Seller discovery exposes only offers that satisfy current product-active, supplier opt-in, approval, and availability checks.
3. A Seller needs the required request/approval/authorization before creating or selling a Supplier listing.
4. Validate wholesale/retail prices, MOQ, stock, reserved stock, and remaining allocation on the server.
5. Keep allocation, reservation, release, checkout, and order attribution consistent; prevent overselling.
6. Deactivate/revoke dependent listings or authorizations consistently when an offer or relationship becomes unavailable.
7. Preserve request status transitions, notifications, emails, and audit records.

Before modifying this flow, inspect `modules/resale/`, `modules/supplier/`, `modules/seller/`, and Flyway migrations V54 onward. Do not redesign it from UI assumptions.

### Orders, inventory, and payments

- Order totals, customer ownership, payable amounts, and payment states must be derived/verified server-side. Never trust client-supplied prices, amounts, stock, owner IDs, or payment status.
- Preserve inventory reservation/confirmation/release semantics and transaction boundaries. Consider concurrency and duplicate requests for checkout and stock changes.
- MoMo/VNPAY callbacks and PayPal capture must retain signature/provider validation, order/amount/currency checks, and idempotency. Duplicate provider events must not repeat payment, coupon, stock, order, or notification side effects.
- A browser return page does not prove payment success. Verified backend callback/capture processing is authoritative.
- These providers have separate implementations. Inspect the relevant provider's service and tests; do not assume their flows are interchangeable.
- Preserve RabbitMQ/outbox behavior for order, payment, email, and notification events.

### Authentication and sessions

- Auth uses Spring Security, JWT, cookies, OAuth2, and Redis-backed controls. Inspect the existing token/session lifecycle before changing it.
- Preserve HttpOnly cookie behavior, refresh-token rotation/revocation, current CSRF rules, rate limiting, and OAuth state/cookie handling.
- Never log passwords, raw access/refresh tokens, OAuth/payment credentials, MCP service tokens, or sensitive request payloads.

## 6. Database and migrations

- The primary commerce database is PostgreSQL. Flyway SQL is in `backend/src/main/resources/db/migration/`.
- Hibernate uses `ddl-auto: validate`; schema changes must use Flyway, not automatic Hibernate updates.
- Applied migrations are immutable: never edit or renumber an existing migration. Check the latest version and add the next migration for schema changes.
- Design migrations for existing data: consider backfills, nullability/defaults, indexes, constraints, foreign keys, and deployment order.
- Keep entity mappings, JPA repositories, `JdbcTemplate` SQL, DTOs, and tests consistent with migrations.
- Do not drop/truncate data, reset database volumes, or run destructive SQL without explicit approval and a preservation/rollback plan.
- The AI chatbot platform has its own data/configuration; do not assume its database is the commerce database.

## 7. APIs, configuration, and Compose

- The main backend has both legacy `/api/...` and versioned `/api/v1/...` endpoints. Follow the adjacent feature's exact route, payload, and response convention; do not silently rename or duplicate APIs.
- Keep public browser URLs separate from internal Docker service URLs. Use existing env vars and Next rewrites/BFF handlers; do not hardcode `localhost`, Docker hostnames, production domains, callback URLs, or credentials in business code.
- `NEXT_PUBLIC_*` values are browser-visible and often compiled at build time. Never put secrets there.
- Root `docker-compose.yml` is the main development stack (PostgreSQL, Redis, RabbitMQ, backend, frontend, MCP server). Root `docker-compose.prod.yml` is a distinct production topology. `ai-chatbot-platform/docker-compose.yml` runs a separate stack. Do not conflate them.
- Preserve health checks, service dependencies, internal network boundaries, non-root execution, and production security settings when changing Docker files.

## 8. Tests and quality gates

Run the narrowest relevant test first, then broaden verification based on impact. Never claim a test passed unless it was actually run.

### Main backend

```bash
cd backend
mvn -Dtest=TargetTest test
mvn -B -ntp clean verify
```

`clean verify` is the CI quality gate: compilation, Surefire tests, Failsafe integration lifecycle, Checkstyle, SpotBugs, and JaCoCo. Integration tests may require PostgreSQL/Redis or Docker; inspect test configuration.

### Main frontend

```bash
cd frontend
npm ci
npx tsc --noEmit
npm run lint
npm test
npm run build
```

`npm test` runs Vitest with coverage. `npm run test:e2e` runs Playwright and needs a suitable local backend or configured `E2E_BASE_URL` for API-dependent flows. CI intentionally skips E2E when no staging URL is configured.

### Other services

Read the target service's own `package.json` before testing MCP or AI code. Use `.github/workflows/` as the executable source of truth for CI commands.

### Required regression coverage

- Authorization: allowed and denied roles/owners.
- Resale: ownership, status transitions, offer eligibility, MOQ, and allocation/stock boundaries.
- Orders/payments: invalid signatures, wrong amount/owner, duplicate callbacks/retries, and inventory side effects.
- Database: migration and affected repository/service behavior.
- Frontend: loading, empty, error, and unauthorized states where relevant.

## 9. Safe local development

- Use `.env.example` and service-specific examples to learn variable names. Never print, commit, or paste real `.env` values or secrets.
- Before Docker operations, inspect the active Compose file and current service state. Use bounded logs, e.g. `docker compose logs --tail=100 backend`.
- Validate Compose changes with `docker compose config --quiet`.
- Never run `docker compose down -v`, remove named volumes, reset the database, or execute destructive SQL unless explicitly requested.
- Do not assume Docker is running or ports are free; report actual command results.

## 10. Change discipline and token efficiency

1. Start with `git status --short`. Preserve all pre-existing user changes; never reset, overwrite, stash-pop over, or discard unrelated work.
2. Search relevant symbols/call paths first. Read focused file ranges and nearby tests/migrations; avoid generated folders, full lockfiles, huge logs, and repository-wide dumps.
3. Make the smallest complete change. Avoid unrelated refactoring, renaming, formatting churn, new dependencies, or speculative cleanup.
4. Reuse existing services, repositories, DTOs, hooks, components, API handlers, and validation rules. Do not duplicate them.
5. If a business rule is unclear, inspect code/tests first. Ask one focused question only if the rule cannot be established; otherwise state a conservative assumption.
6. Before finishing, review the actual diff and run `git diff --check` and `git diff --stat`, plus relevant tests.
7. Final report: behavior changed, files touched, commands/tests actually run and results, remaining risks. No unverified claims.

## 11. Documentation map

Load only the relevant reference; do not read all docs for every task.

- `docs/TEST_ARCHITECTURE.md`: test layers, locations, and commands.
- `docs/system-audit.md`: historical audit; verify findings against current code because it may be stale.
- `docs/OBSERVABILITY.md`: metrics, logs, tracing, and monitoring.
- `docs/architecture/`, `docs/diagrams/`: architecture references and diagrams.
- `.github/CICD_ARCHITECTURE.md`: CI/CD design.
- `.github/workflows/`: actual CI definitions; prefer executable workflows if docs differ.
