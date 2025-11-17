-- Empresa con más estaciones de servicio terrestres
SELECT c.name AS empresa, COUNT(*) AS num_estaciones
FROM fuelapp.station s
         JOIN fuelapp.company c USING (company_id)
WHERE s.type = 'TERRESTRIAL'
GROUP BY c.name
ORDER BY num_estaciones DESC
LIMIT 1;


-- Empresa con más estaciones de servicio marítimas
SELECT c.name AS empresa, COUNT(*) AS num_estaciones
FROM fuelapp.station s
         JOIN fuelapp.company c USING (company_id)
WHERE s.type = 'MARITIME'
GROUP BY c.name
ORDER BY num_estaciones DESC
LIMIT 1;


-- Estación más barata para "Gasolina 95 E5" en la Comunidad de Madrid
SELECT p.name AS provincia,
       m.name as municipio,
       s.address AS direccion,
       c.name AS empresa,
       sp.price AS precio
FROM fuelapp.station s
         JOIN fuelapp.company c USING (company_id)
         JOIN fuelapp.station_price sp USING (station_id)
         JOIN fuelapp.fuel f USING (fuel_id)
         JOIN fuelapp.province p USING (province_id)
         JOIN fuelapp.municipality m USING (municipality_id)
WHERE f.name ILIKE '%95 E5%'
  AND p.name ILIKE '%Madrid%'
ORDER BY sp.price ASC
LIMIT 1;


-- Estación más barata para "Gasóleo A" a menos de 10 km del centro de Albacete
-- Coordenadas aproximadas del centro: lat = 38.9977, lon = -1.8554
SELECT s.address AS direccion,
       c.name AS empresa,
       p.name as provincia,
       s.latitude,
       s.longitude,
       sp.price AS precio
FROM fuelapp.station s
         JOIN fuelapp.company c USING (company_id)
         JOIN fuelapp.station_price sp USING (station_id)
         JOIN fuelapp.fuel f USING (fuel_id)
         JOIN fuelapp.province p USING (province_id)
WHERE f.name ILIKE '%gasóleo A%'
  AND p.name ILIKE '%Albacete%'
  AND (6371 * acos(
        cos(radians(38.9977)) * cos(radians(s.latitude)) *
        cos(radians(s.longitude) - radians(-1.8554)) +
        sin(radians(38.9977)) * sin(radians(s.latitude))
              )) <= 10
ORDER BY sp.price ASC
LIMIT 1;


-- Provincia con la estación marítima con el combustible "Gasolina 95 E5" más caro
SELECT p.name AS provincia,
       c.name AS empresa,
       s.address AS direccion,
       sp.price AS precio
FROM fuelapp.station s
         JOIN fuelapp.company c USING (company_id)
         JOIN fuelapp.station_price sp USING (station_id)
         JOIN fuelapp.fuel f USING (fuel_id)
         JOIN fuelapp.province p USING (province_id)
WHERE s.type = 'MARITIME'
  AND f.name ILIKE '%95 E5%'
ORDER BY sp.price DESC
LIMIT 1;


-- Número de estaciones por tipo
SELECT type AS tipo_estacion, COUNT(*) AS total
FROM fuelapp.station
GROUP BY type
ORDER BY total DESC;


-- Precio medio de cada combustible
SELECT f.name AS combustible, ROUND(AVG(sp.price), 3) AS precio_medio
FROM fuelapp.station_price sp
         JOIN fuelapp.fuel f USING (fuel_id)
GROUP BY f.name
ORDER BY precio_medio;

