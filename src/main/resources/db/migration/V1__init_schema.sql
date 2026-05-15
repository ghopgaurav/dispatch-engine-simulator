CREATE EXTENSION IF NOT EXISTS postgis;

CREATE TABLE drivers (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name VARCHAR(100) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'AVAILABLE',
    location GEOGRAPHY(POINT, 4326),
    vehicle_type VARCHAR(20) NOT NULL,
    rating DECIMAL(3,2) DEFAULT 5.00,
    current_order_id UUID,
    last_heartbeat TIMESTAMP WITH TIME ZONE DEFAULT NOW(),
    created_at TIMESTAMP WITH TIME ZONE DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE DEFAULT NOW()
);

CREATE TABLE orders (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    customer_id UUID NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    pickup_location GEOGRAPHY(POINT, 4326) NOT NULL,
    dropoff_location GEOGRAPHY(POINT, 4326) NOT NULL,
    pickup_address VARCHAR(255),
    dropoff_address VARCHAR(255),
    vehicle_type_required VARCHAR(20),
    priority INTEGER DEFAULT 0,
    retry_count INTEGER DEFAULT 0,
    assigned_driver_id UUID,
    estimated_pickup_time_seconds INTEGER,
    created_at TIMESTAMP WITH TIME ZONE DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE DEFAULT NOW(),
    dispatched_at TIMESTAMP WITH TIME ZONE,
    completed_at TIMESTAMP WITH TIME ZONE
);

CREATE TABLE dispatch_assignments (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    order_id UUID NOT NULL REFERENCES orders(id),
    driver_id UUID NOT NULL REFERENCES drivers(id),
    status VARCHAR(20) NOT NULL DEFAULT 'OFFERED',
    score DECIMAL(10,4),
    distance_km DECIMAL(10,4),
    attempt_number INTEGER DEFAULT 1,
    offered_at TIMESTAMP WITH TIME ZONE DEFAULT NOW(),
    responded_at TIMESTAMP WITH TIME ZONE,
    expired_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE DEFAULT NOW()
);

CREATE TABLE dispatch_events (
    id BIGSERIAL PRIMARY KEY,
    event_type VARCHAR(50) NOT NULL,
    entity_id UUID NOT NULL,
    entity_type VARCHAR(20) NOT NULL,
    payload JSONB,
    created_at TIMESTAMP WITH TIME ZONE DEFAULT NOW()
);

CREATE INDEX idx_drivers_status ON drivers(status);
CREATE INDEX idx_drivers_location ON drivers USING GIST(location);
CREATE INDEX idx_drivers_heartbeat ON drivers(last_heartbeat);
CREATE INDEX idx_orders_status ON orders(status);
CREATE INDEX idx_orders_pickup ON orders USING GIST(pickup_location);
CREATE INDEX idx_orders_created ON orders(created_at);
CREATE INDEX idx_assignments_order ON dispatch_assignments(order_id);
CREATE INDEX idx_assignments_driver ON dispatch_assignments(driver_id);
CREATE INDEX idx_assignments_status ON dispatch_assignments(status);
CREATE INDEX idx_events_entity ON dispatch_events(entity_type, entity_id);
CREATE INDEX idx_events_type ON dispatch_events(event_type);
