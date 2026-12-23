# Portfolio Tracker

A web app for keeping track of investment portfolios: what you hold, what it is worth, how it has performed and the cash
alongside it, across several currencies. It runs at <https://carle7.com/portfolio-tracker/>.

## Features

**Overview**
- Holdings valued on any date and compared with an earlier one (the previous working day, or a period such as a month or
  a year), grouped by portfolio and currency.
- A grand total in your reference currency, at that date's exchange rates.
- Charts: value against cost, profit and loss, value by holding, performance by holding and allocation.
- Filters to limit the tables and charts to chosen holdings.

**Portfolios**
- Portfolios are arranged in a tree; a parent includes everything in its sub-portfolios.
- Transactions are recorded in the portfolios that have no sub-portfolios.

**Transactions**
- Buys, sells, deposits, withdrawals, interest and dividends.
- FX: an exchange of cash from one currency to another.
- Transfers of cash or holdings between portfolios, and holdings transferred in or out.
- Cash balances are kept per portfolio and currency, and back-dated transactions correct the history after them.
- Book value uses the average cost method.

**Prices and exchange rates**
- Securities are looked up on Yahoo Finance and FT.com, which also supply their prices. Exchange rates come from Yahoo.
- Both are refreshed every evening (London time), and prices can be refreshed on request.

**Administration** (administrators only)
- Deactivate users, maintain the securities, and manage the Demo account: a shared login for trying the app, which can
  be restored from a template on a schedule.

## How it is built

| Part | Technology |
|---|---|
| Backend (`src/`) | Java 21, Spring Boot, JPA; REST API under `/api` |
| Frontend (`frontend/`) | React, TypeScript, Vite, Recharts |
| Database | PostgreSQL, with Liquibase migrations (`src/main/resources/db/changelog`) |
| Deployment | Docker Compose |

## Running it locally

You need:
- JDK 21 and Node.js.
- PostgreSQL on `localhost:5432`. Create the database with `src/main/resources/create_portfolio_tracker_db.sql`, after
  replacing its placeholder passwords.
- `src/main/resources/portfolio-tracker-secret.properties` (not in git) with `app.db.user`, `app.db.password`,
  `owner.db.user` and `owner.db.password`.
- A development certificate in `certs/` (not in git): `localhost.p12` for the backend (password `changeit`), and
  `localhost-cert.pem` and `localhost-key.pem` for the frontend.
- The development identity provider: `./dev-idp.sh` in the `carle7-auth` repo.

```bash
./dev-backend.sh    # backend on https://localhost:8083
./dev-frontend.sh   # frontend on https://localhost:5176/portfolio-tracker/
```

The frontend port is fixed, because the identity provider only allows that exact redirect address. While signed in,
the API documentation (Swagger UI) is at <https://localhost:8083/swagger-ui.html>.

## Tests

```bash
./mvnw test                            # backend, against an in-memory H2 database
cd frontend && npm run typecheck       # frontend type check
```

## Deployment

The app runs behind the `carle7-edge` reverse proxy, which must be up first as it creates the shared Docker network.
Copy `.env.example` to `.env` and set the database passwords, plus `PORTFOLIO_TRACKER_CLIENT_SECRET` (the value is in
`carle7-auth`'s `.env`). Then, on the server:

```bash
./docker-up-latest.sh     # pull, build and restart
./docker-app-logs.sh      # follow the backend's log
./docker-down.sh          # stop
```

Database migrations run when the backend starts.

## Sign-in

Sign-in is handled by the shared carle7.com identity provider (Keycloak, the `carle7-auth` repo), so this app stores no
passwords. Anyone with a carle7.com account can use it, and gets an empty portfolio on their first visit. Administrators
are the accounts with the realm role `portfolio-tracker-admin`, assigned in the Keycloak admin console. The development
users are `alice@carle7.test` (standard) and `admin@carle7.test` (administrator).

The settings are `OIDC_ISSUER`, `OIDC_CLIENT_ID`, `OIDC_CLIENT_SECRET` and `APP_BASE_URL`; their defaults suit local
development.
