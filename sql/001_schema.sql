-- ============================================================================
-- ESQUEMA RELACIONAL: Precios de carburantes en España
-- ============================================================================

CREATE SCHEMA IF NOT EXISTS fuelapp;
SET search_path TO fuelapp, public;

-- ============================================================================
-- 1. TIPOS ENUMERADOS
-- ============================================================================

DO $$
    BEGIN
        IF EXISTS (SELECT 1 FROM pg_type WHERE typname = 'station_type') THEN
            DROP TYPE fuelapp.station_type;
        END IF;
        IF EXISTS (SELECT 1 FROM pg_type WHERE typname = 'margin_type') THEN
            DROP TYPE fuelapp.margin_type;
        END IF;
    END$$;

CREATE TYPE station_type AS ENUM ('TERRESTRIAL','MARITIME');
CREATE TYPE margin_type  AS ENUM ('D','I','N');

-- ============================================================================
-- 2. TABLAS TERRITORIALES
-- ============================================================================

CREATE TABLE province (
                          province_id SERIAL PRIMARY KEY,
                          name TEXT NOT NULL UNIQUE
);

CREATE TABLE municipality (
                              municipality_id SERIAL PRIMARY KEY,
                              province_id INT NOT NULL REFERENCES province(province_id) ON DELETE CASCADE,
                              name TEXT NOT NULL,
                              UNIQUE (province_id, name)
);

CREATE TABLE locality (
                          locality_id SERIAL PRIMARY KEY,
                          municipality_id INT NOT NULL REFERENCES municipality(municipality_id) ON DELETE CASCADE,
                          name TEXT NOT NULL,
                          UNIQUE (municipality_id, name)
);

-- ============================================================================
-- 3. TABLAS EMPRESAS Y CATALOGOS
-- ============================================================================

CREATE TABLE company (
                         company_id SERIAL PRIMARY KEY,
                         name TEXT NOT NULL UNIQUE
);

CREATE TABLE fuel (
                      fuel_id SERIAL PRIMARY KEY,
                      name TEXT NOT NULL UNIQUE
);

-- ============================================================================
-- 4. TABLA PRINCIPAL DE ESTACIONES
-- ============================================================================

CREATE TABLE station (
                         station_id BIGSERIAL PRIMARY KEY,
                         company_id INT NOT NULL REFERENCES company(company_id),
                         province_id INT NOT NULL REFERENCES province(province_id),
                         municipality_id INT NOT NULL REFERENCES municipality(municipality_id),
                         locality_id INT NOT NULL REFERENCES locality(locality_id),

                         postal_code TEXT,
                         address TEXT NOT NULL,
                         type station_type NOT NULL,
                         margin margin_type NOT NULL DEFAULT 'N',
                         latitude  DOUBLE PRECISION NOT NULL,
                         longitude DOUBLE PRECISION NOT NULL,
                         last_update TIMESTAMP WITHOUT TIME ZONE NOT NULL,
                         schedule TEXT,

                         CONSTRAINT chk_lat_lon CHECK (
                             latitude BETWEEN -90 AND 90 AND longitude BETWEEN -180 AND 180
                             )
);

CREATE INDEX idx_station_company     ON station(company_id);
CREATE INDEX idx_station_type        ON station(type);
CREATE INDEX idx_station_province    ON station(province_id);

-- ============================================================================
-- 5. TABLA DE PRECIOS
-- ============================================================================

CREATE TABLE station_price (
                               station_id BIGINT NOT NULL REFERENCES station(station_id) ON DELETE CASCADE,
                               fuel_id INT NOT NULL REFERENCES fuel(fuel_id),
                               price NUMERIC(6,3) NOT NULL CHECK (price > 0),
                               price_ts TIMESTAMP WITHOUT TIME ZONE NOT NULL,
                               PRIMARY KEY (station_id, fuel_id)
);

CREATE INDEX idx_price_fuel  ON station_price(fuel_id);
CREATE INDEX idx_price_price ON station_price(price);

-- ============================================================================
-- FIN
-- ============================================================================
