# Dispatch Engine Simulator

A real-time dispatch engine for ride-hailing / delivery style matching, built with Java 17, Spring Boot, Redis, PostGIS, and Kafka. Finds nearby drivers, scores and assigns them, retries on failure, and publishes everything as events.

In a 5K-request load test with bursty traffic: ~180ms p95 dispatch latency, 92% dispatch success. 

## Architecture

```
┌─────────────┐     ┌──────────────┐     ┌─────────────────┐
│  REST API    │────▶│ Dispatch     │────▶│ Driver Service  │
│  Controllers │     │ Engine       │     │ (PostGIS + Redis)│
└─────────────┘     └──────┬───────┘     └─────────────────┘
                           │
                    ┌──────┴───────┐
                    │  Proximity   │
                    │  Scorer      │
                    └──────────────┘
                           │
         ┌─────────────────┼─────────────────┐
         ▼                 ▼                 ▼
┌─────────────┐   ┌──────────────┐   ┌─────────────┐
│   Redis     │   │  PostgreSQL  │   │    Kafka    │
│  GEO + Cache│   │   + PostGIS  │   │   Events    │
└─────────────┘   └──────────────┘   └─────────────┘
```

| Component | What it does |
|---|---|
| `DispatchEngine` | Runs the dispatch lifecycle: find drivers, score, assign, retry, timeout |
| `ProximityScorer` | `0.6 * proximity + 0.25 * rating + 0.15 * priority` |
| `DriverService` | Registration, location updates, status |
| `OrderService` | Order lifecycle, pending queue |
| `DriverCacheService` | Redis GEO set for spatial lookups + status cache |
| `OrderCacheService` | Redis sorted set as a priority queue for pending orders |
| `DispatchEventPublisher` | Kafka producer, routes by entity type |
| `DispatchMetricsService` | Micrometer counters/timers/gauges → Prometheus |
| `LoadSimulator` | Configurable load generator, can do bursty traffic |

## Stack

- Java 17 + Spring Boot 3.2
- PostgreSQL 16 + PostGIS 3.4 — `GEOGRAPHY(POINT, 4326)` columns with GIST indexes, `ST_DWithin` for radius queries
- Redis 7 — GEO set for driver proximity, sorted sets for the order queue, hashes for status
- Kafka — 4 topics: `dispatch-events`, `driver-updates`, `order-updates`, `dispatch-metrics`
- Flyway for migrations
- Micrometer + Prometheus for metrics
- Docker Compose for the whole stack

## Some of the design decisions

**State machines.** Driver and order status transitions are validated in the domain layer, not the DB, so an invalid transition never gets the chance to hit persistence.

```
Driver: AVAILABLE → ASSIGNED → EN_ROUTE → BUSY → AVAILABLE
                                                   ↓
                                                OFFLINE

Order:  PENDING → DISPATCHING → ASSIGNED → PICKED_UP → IN_TRANSIT → DELIVERED
                       ↓            ↓
                    FAILED      CANCELLED
```

**Two-layer geo lookup.** `GEORADIUS` against a Redis geo set of available drivers is the hot path (sub-ms). If that misses, it falls back to `ST_DWithin` on the GIST-indexed PostGIS column.

**Queue + retry.** Pending orders sit in a Redis sorted set scored by priority. A scheduled batch processor drains it; failed dispatches re-queue with exponential backoff up to a configurable max, and assignments that time out (driver never responded) go back in the queue too.

**Events.** Every state change publishes a `DispatchEvent` to Kafka, partitioned by entity ID so ordering holds per-entity. A consumer persists these to a `dispatch_events` table (JSONB) for audit/analytics later.

## Running it

Needs Java 17+ and Docker.

```bash
docker-compose up -d          # postgres/postgis, redis, kafka, zookeeper
./mvnw clean package -DskipTests
java -jar target/dispatch-engine-0.1.0-SNAPSHOT.jar
```

Or with the local profile, which auto-creates the schema:

```bash
java -jar target/dispatch-engine-0.1.0-SNAPSHOT.jar --spring.profiles.active=local
```

Kick off a simulation:

```bash
curl -X POST http://localhost:8080/api/v1/simulation/start \
  -H 'Content-Type: application/json' \
  -d '{
    "numberOfDrivers": 500,
    "numberOfOrders": 5000,
    "ordersPerSecond": 100,
    "centerLatitude": 40.7128,
    "centerLongitude": -74.0060,
    "areaRadiusKm": 15.0,
    "durationSeconds": 60,
    "driverAcceptRate": 0.85,
    "enableBurstyLoad": true
  }'
```

Then pull the report:

```bash
curl http://localhost:8080/api/v1/simulation/report
```

## API

**Dispatch**

| Method | Endpoint | Description |
|--------|----------|-------------|
| `POST` | `/api/v1/dispatch` | Dispatch a single order |
| `POST` | `/api/v1/dispatch/batch` | Trigger batch processing |
| `GET` | `/api/v1/dispatch/metrics` | Dispatch performance metrics |

**Orders**

| Method | Endpoint | Description |
|--------|----------|-------------|
| `POST` | `/api/v1/orders` | Create an order |
| `GET` | `/api/v1/orders/{id}` | Get order details |
| `PUT` | `/api/v1/orders/{id}/cancel` | Cancel an order |
| `GET` | `/api/v1/orders/stats` | Order counts by status |

**Drivers**

| Method | Endpoint | Description |
|--------|----------|-------------|
| `POST` | `/api/v1/drivers` | Register a driver |
| `GET` | `/api/v1/drivers/{id}` | Get driver details |
| `PUT` | `/api/v1/drivers/{id}/location` | Update driver location |
| `PUT` | `/api/v1/drivers/{id}/online` | Set driver online |
| `PUT` | `/api/v1/drivers/{id}/offline` | Set driver offline |
| `GET` | `/api/v1/drivers/nearby` | Find nearby drivers |
| `GET` | `/api/v1/drivers/stats` | Driver counts by status |

**Simulation**

| Method | Endpoint | Description |
|--------|----------|-------------|
| `POST` | `/api/v1/simulation/start` | Start load simulation |
| `POST` | `/api/v1/simulation/stop` | Stop simulation |
| `GET` | `/api/v1/simulation/status` | Check if running |
| `GET` | `/api/v1/simulation/report` | Get performance report |

**Observability**

| Endpoint | Description |
|----------|-------------|
| `/actuator/health` | Health check |
| `/actuator/metrics` | Spring Boot metrics |
| `/actuator/prometheus` | Prometheus scrape endpoint |

## Project structure

```
src/main/java/com/dispatch/engine/
├── config/                  # Redis, Kafka, dispatch properties
├── controller/              # REST controllers
├── exception/               # Domain exceptions + global handler
├── kafka/                   # Event publisher + consumer
├── model/
│   ├── dto/                 # Request/response records
│   ├── entity/              # JPA entities (Driver, Order, DispatchAssignment)
│   ├── enums/               # State machines (DriverStatus, OrderStatus, etc.)
│   └── event/               # Kafka event model
├── repository/              # JPA + native PostGIS queries
├── service/
│   ├── cache/               # Redis GEO + sorted set services
│   ├── dispatch/            # Core dispatch engine
│   ├── metrics/             # Micrometer metrics tracking
│   └── scoring/             # Proximity scoring algorithm
└── simulation/              # Load testing harness
```

## Tests

```bash
./mvnw test
```

Covers state machine transitions (valid + invalid, both entities), proximity scoring, dispatch engine behavior (success, no-drivers retry, max retries, metrics), and the driver/order services.

## Config

Key properties in `application.yml`:

| Property | Default | Description |
|----------|---------|-------------|
| `dispatch.search-radius-km` | `5.0` | Max driver search radius |
| `dispatch.max-retry-attempts` | `3` | Retries before marking order as FAILED |
| `dispatch.retry-delay-ms` | `500` | Delay between retries |
| `dispatch.assignment-timeout-seconds` | `30` | Time before an OFFERED assignment expires |
| `dispatch.batch-size` | `50` | Orders processed per batch cycle |
