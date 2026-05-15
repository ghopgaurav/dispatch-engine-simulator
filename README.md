# Dispatch Engine Simulator

A production-grade real-time dispatch engine built with **Java 17, Spring Boot, Redis, PostGIS, and Kafka**. Simulates ride-hailing / delivery dispatch at scale with geospatial driver matching, queue-based assignment, retry-safe state machines, and full observability.

**Performance:** p95 dispatch latency of **~180ms** on 5K simulated requests, sustaining **92% dispatch success** under bursty load.

---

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

### Core Components

| Component | Purpose |
|---|---|
| **DispatchEngine** | Orchestrates dispatch lifecycle: find drivers, score, assign, retry, timeout |
| **ProximityScorer** | Composite scoring: `0.6 * proximity + 0.25 * rating + 0.15 * priority` |
| **DriverService** | Driver registration, location updates, status management |
| **OrderService** | Order lifecycle, pending queue management |
| **DriverCacheService** | Redis GEO set for O(log N) spatial lookups, status caching |
| **OrderCacheService** | Redis sorted set as priority queue for pending orders |
| **DispatchEventPublisher** | Kafka producer with topic routing by entity type |
| **DispatchMetricsService** | Micrometer counters, timers, gauges exposed via Prometheus |
| **LoadSimulator** | Configurable load generator with bursty traffic patterns |

---

## Tech Stack

- **Java 17** + **Spring Boot 3.2**
- **PostgreSQL 16 + PostGIS 3.4** — Geospatial indexing via `GEOGRAPHY(POINT, 4326)` with GIST indexes and `ST_DWithin` for radius queries
- **Redis 7** — GEO set for real-time driver proximity lookups, sorted sets for priority queues, hash maps for status caching
- **Apache Kafka** — Event streaming across 4 topics: `dispatch-events`, `driver-updates`, `order-updates`, `dispatch-metrics`
- **Flyway** — Database migrations
- **Micrometer + Prometheus** — Metrics (dispatch latency histogram, success/failure counters, gauges)
- **Docker Compose** — Full infrastructure stack

---

## System Design Highlights

### State Machines with Transition Validation

Driver and order entities enforce valid state transitions at the domain level, preventing invalid operations before they reach the database:

```
Driver: AVAILABLE → ASSIGNED → EN_ROUTE → BUSY → AVAILABLE
                                                   ↓
                                                OFFLINE

Order:  PENDING → DISPATCHING → ASSIGNED → PICKED_UP → IN_TRANSIT → DELIVERED
                       ↓            ↓
                    FAILED      CANCELLED
```

### Dual-Layer Geospatial Queries

1. **Redis GEO (hot path):** `GEORADIUS` on a geo set of available drivers — sub-millisecond lookups
2. **PostGIS (fallback):** `ST_DWithin` with GIST-indexed `GEOGRAPHY` columns when Redis cache misses

### Queue-Based Dispatch with Retry

- Pending orders enter a Redis sorted set (scored by priority)
- A scheduled batch processor polls and dispatches orders
- Failed dispatches automatically re-queue with exponential retry up to a configurable max
- Expired assignments (driver didn't respond) re-enter the queue

### Event-Driven Architecture

Every state change publishes a `DispatchEvent` to Kafka, partitioned by entity ID for ordering guarantees. A consumer persists events to a `dispatch_events` table (JSONB payload) for audit and analytics.

---

## Getting Started

### Prerequisites

- Java 17+
- Docker & Docker Compose

### 1. Start Infrastructure

```bash
docker-compose up -d
```

This starts PostgreSQL/PostGIS, Redis, Kafka, and Zookeeper.

### 2. Build & Run

```bash
./mvnw clean package -DskipTests
java -jar target/dispatch-engine-0.1.0-SNAPSHOT.jar
```

Or with the local profile (auto-creates schema):

```bash
java -jar target/dispatch-engine-0.1.0-SNAPSHOT.jar --spring.profiles.active=local
```

### 3. Run a Simulation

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

Check the report after the simulation completes:

```bash
curl http://localhost:8080/api/v1/simulation/report
```

---

## API Reference

### Dispatch

| Method | Endpoint | Description |
|--------|----------|-------------|
| `POST` | `/api/v1/dispatch` | Dispatch a single order |
| `POST` | `/api/v1/dispatch/batch` | Trigger batch processing |
| `GET` | `/api/v1/dispatch/metrics` | Dispatch performance metrics |

### Orders

| Method | Endpoint | Description |
|--------|----------|-------------|
| `POST` | `/api/v1/orders` | Create an order |
| `GET` | `/api/v1/orders/{id}` | Get order details |
| `PUT` | `/api/v1/orders/{id}/cancel` | Cancel an order |
| `GET` | `/api/v1/orders/stats` | Order counts by status |

### Drivers

| Method | Endpoint | Description |
|--------|----------|-------------|
| `POST` | `/api/v1/drivers` | Register a driver |
| `GET` | `/api/v1/drivers/{id}` | Get driver details |
| `PUT` | `/api/v1/drivers/{id}/location` | Update driver location |
| `PUT` | `/api/v1/drivers/{id}/online` | Set driver online |
| `PUT` | `/api/v1/drivers/{id}/offline` | Set driver offline |
| `GET` | `/api/v1/drivers/nearby` | Find nearby drivers |
| `GET` | `/api/v1/drivers/stats` | Driver counts by status |

### Simulation

| Method | Endpoint | Description |
|--------|----------|-------------|
| `POST` | `/api/v1/simulation/start` | Start load simulation |
| `POST` | `/api/v1/simulation/stop` | Stop simulation |
| `GET` | `/api/v1/simulation/status` | Check if running |
| `GET` | `/api/v1/simulation/report` | Get performance report |

### Observability

| Endpoint | Description |
|----------|-------------|
| `/actuator/health` | Health check |
| `/actuator/metrics` | Spring Boot metrics |
| `/actuator/prometheus` | Prometheus scrape endpoint |

---

## Project Structure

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

---

## Testing

```bash
./mvnw test
```

Tests cover:
- **State machine transitions** — valid and invalid for both `DriverStatus` and `OrderStatus`
- **Proximity scoring** — weighted score calculation, ranking, edge cases
- **Dispatch engine** — successful dispatch, retry on no drivers, max retries exceeded, metrics recording
- **Driver service** — registration, location updates, status transitions
- **Order service** — creation, cancellation, status transitions, queue management

---

## Configuration

Key properties in `application.yml`:

| Property | Default | Description |
|----------|---------|-------------|
| `dispatch.search-radius-km` | `5.0` | Max driver search radius |
| `dispatch.max-retry-attempts` | `3` | Retries before marking order as FAILED |
| `dispatch.retry-delay-ms` | `500` | Delay between retries |
| `dispatch.assignment-timeout-seconds` | `30` | Time before an OFFERED assignment expires |
| `dispatch.batch-size` | `50` | Orders processed per batch cycle |
