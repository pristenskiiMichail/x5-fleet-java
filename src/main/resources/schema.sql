CREATE TABLE IF NOT EXISTS vehicles (
    vehicle_id text PRIMARY KEY,
    plate text NOT NULL UNIQUE,
    brand text NOT NULL,
    model text NOT NULL,
    type text NOT NULL,
    year integer NOT NULL,
    fuel_type text NOT NULL,
    base_consumption_l_100km numeric NOT NULL,
    odometer_km integer NOT NULL,
    last_service_odometer_km integer,
    service_interval_km integer NOT NULL,
    license_category text NOT NULL,
    status text NOT NULL
);

CREATE TABLE IF NOT EXISTS drivers (
    driver_id text PRIMARY KEY,
    full_name text NOT NULL,
    license_number text NOT NULL UNIQUE,
    license_categories text NOT NULL,
    license_valid_until date NOT NULL,
    hired_at date NOT NULL,
    status text NOT NULL
);

CREATE TABLE IF NOT EXISTS fuel_norms (
    fuel_type text NOT NULL,
    season text NOT NULL,
    coefficient numeric NOT NULL,
    PRIMARY KEY (fuel_type, season)
);

CREATE TABLE IF NOT EXISTS waybills (
    waybill_id text PRIMARY KEY,
    vehicle_id text NOT NULL REFERENCES vehicles,
    driver_id text NOT NULL REFERENCES drivers,
    departure_at timestamp NOT NULL,
    return_at timestamp NOT NULL,
    odometer_start integer NOT NULL,
    odometer_end integer NOT NULL,
    route_description text
);

CREATE TABLE IF NOT EXISTS fuel_records (
    record_id text PRIMARY KEY,
    vehicle_id text NOT NULL REFERENCES vehicles,
    driver_id text REFERENCES drivers,
    filled_at timestamp NOT NULL,
    liters numeric NOT NULL,
    price_per_liter numeric NOT NULL,
    station text
);

CREATE TABLE IF NOT EXISTS maintenance (
    maintenance_id text PRIMARY KEY,
    vehicle_id text NOT NULL REFERENCES vehicles,
    type text NOT NULL,
    started_at timestamp NOT NULL,
    finished_at timestamp,
    odometer_km integer NOT NULL,
    cost numeric NOT NULL,
    description text
);
