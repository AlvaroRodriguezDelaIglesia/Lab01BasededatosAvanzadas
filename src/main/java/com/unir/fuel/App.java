package com.unir.fuel;

import org.apache.poi.ss.usermodel.*;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import java.io.*;
import java.sql.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;

public class App {

    // ================================================================
    // Mapa de cabeceras excels
    // ================================================================
    static Map<String, String> headerMap = Map.ofEntries(
            // Ubicación
            Map.entry("Provincia", "province"),
            Map.entry("Municipio", "municipality"),
            Map.entry("Localidad", "locality"),
            Map.entry("Código postal", "postal_code"),
            Map.entry("Dirección", "address"),
            // Geolocalización
            Map.entry("Latitud", "lat"),
            Map.entry("Longitud", "lon"),
            // Información general
            Map.entry("Margen", "margin"),
            Map.entry("Rótulo", "company"),
            Map.entry("Horario", "schedule"),
            Map.entry("Tipo venta", "sale_type"),
            Map.entry("Rem.", "remark"),
            Map.entry("Tipo servicio", "service_type"),
            Map.entry("Toma de datos", "data_source"),
            Map.entry("Fecha Actualización", "last_update"),
            // Combustibles principales
            Map.entry("Precio gasolina 95 E5", "G95E5"),
            Map.entry("Precio gasolina 98 E5", "G98E5"),
            Map.entry("Precio gasóleo A", "GA"),
            Map.entry("Precio gasóleo B", "GB"),
            Map.entry("Precio gasóleo Premium", "GAP"),
            Map.entry("Precio gasóleo de uso marítimo", "GAM")
    );


    public static void main(String[] args) throws Exception {
        Properties p = new Properties();
        try (var in = App.class.getResourceAsStream("/application.properties")) {
            p.load(in);
        }

        HikariConfig cfg = new HikariConfig();
        cfg.setJdbcUrl(p.getProperty("db.url"));
        cfg.setUsername(p.getProperty("db.user"));
        cfg.setPassword(p.getProperty("db.pass"));

        try (HikariDataSource ds = new HikariDataSource(cfg)) {
            loadFile(ds, p.getProperty("xls.terrestres"), "TERRESTRIAL");
            loadFile(ds, p.getProperty("xls.marinas"), "MARITIME");
        }
    }

    // ================================================================
    // METODO PRINCIPAL DE CARGA
    // ================================================================
    static void loadFile(HikariDataSource ds, String path, String type) throws Exception {
        System.out.println("== Cargando: " + path + " (type=" + type + ")");
        System.out.println("Archivo existe? " + new File(path).exists());

        try (var conn = ds.getConnection()) {
            conn.setAutoCommit(false);

            Map<String,Integer> idProv = new HashMap<>();
            Map<String,Integer> idMuni = new HashMap<>();
            Map<String,Integer> idLoc  = new HashMap<>();
            Map<String,Integer> idComp = new HashMap<>();
            Map<String,Integer> idFuel = new HashMap<>();


            Set<String> seenStations = new HashSet<>();


            List<String> fuelHeaders = Arrays.asList(
                    "Precio gasolina 95 E5",
                    "Precio gasóleo A"
            );
            try (PreparedStatement upsertFuel = conn.prepareStatement(
                    "INSERT INTO fuelapp.fuel(name) VALUES (?) " +
                            "ON CONFLICT (name) DO UPDATE SET name=EXCLUDED.name RETURNING fuel_id"
            )) {
                for (String hdr : fuelHeaders) {
                    String fname = hdr.replace("Precio ", "");
                    upsertFuel.setString(1, fname);
                    try (ResultSet rs = upsertFuel.executeQuery()) {
                        if (rs.next()) idFuel.put(fname, rs.getInt(1));
                    }
                }
            }

            PreparedStatement psProv = conn.prepareStatement(
                    "INSERT INTO fuelapp.province(name) VALUES (?) " +
                            "ON CONFLICT (name) DO UPDATE SET name=EXCLUDED.name RETURNING province_id");
            PreparedStatement psMuni = conn.prepareStatement(
                    "INSERT INTO fuelapp.municipality(province_id,name) VALUES (?,?) " +
                            "ON CONFLICT (province_id,name) DO UPDATE SET name=EXCLUDED.name RETURNING municipality_id");
            PreparedStatement psLoc = conn.prepareStatement(
                    "INSERT INTO fuelapp.locality(municipality_id,name) VALUES (?,?) " +
                            "ON CONFLICT (municipality_id,name) DO UPDATE SET name=EXCLUDED.name RETURNING locality_id");
            PreparedStatement psComp = conn.prepareStatement(
                    "INSERT INTO fuelapp.company(name) VALUES (?) " +
                            "ON CONFLICT (name) DO UPDATE SET name=EXCLUDED.name RETURNING company_id");

            PreparedStatement psSta = conn.prepareStatement("""
            INSERT INTO fuelapp.station
            (company_id, province_id, municipality_id, locality_id, postal_code, address,
             type, margin, latitude, longitude, last_update, schedule)
            VALUES (?,?,?,?,?,?,?::fuelapp.station_type,?::fuelapp.margin_type,?,?,?,?)
            RETURNING station_id
        """);

            PreparedStatement psPrice = conn.prepareStatement("""
            INSERT INTO fuelapp.station_price(station_id, fuel_id, price, price_ts)
            VALUES (?,?,?,?)
            ON CONFLICT (station_id, fuel_id)
            DO UPDATE SET price=EXCLUDED.price, price_ts=EXCLUDED.price_ts
        """);

            int totalFilas = 0;
            int duplicadas = 0;

            try (InputStream excel = new FileInputStream(path)) {
                Workbook wb = new HSSFWorkbook(excel);
                System.out.println("Hojas detectadas: " + wb.getNumberOfSheets());
                Sheet sheet = wb.getSheetAt(0);
                Iterator<Row> it = sheet.rowIterator();

                // Saltar las tres primeras filas (Fecha, Descripción, Siglas)
                for (int i = 0; i < 3 && it.hasNext(); i++) it.next();
                if (!it.hasNext()) return;

                // Fila 4 es donde están las cabeceras reales
                Row header = it.next();
                Map<String,Integer> col = new HashMap<>();
                for (Cell c : header) {
                    String raw = c.getStringCellValue().trim();
                    col.put(raw, c.getColumnIndex());
                }

                while (it.hasNext()) {
                    Row r = it.next();
                    String province   = getCell(r, col.getOrDefault("Provincia", -1));
                    String municipality = getCell(r, col.getOrDefault("Municipio", -1));
                    String locality   = getCell(r, col.getOrDefault("Localidad", -1));
                    String postal     = getCell(r, col.getOrDefault("Código postal", -1));
                    String address    = getCell(r, col.getOrDefault("Dirección", -1));
                    String company    = getCell(r, col.getOrDefault("Rótulo", -1));
                    String margin     = normalizeMargin(getCell(r, col.getOrDefault("Margen", -1)));
                    Double lat        = parseDouble(getCell(r, col.getOrDefault("Latitud", -1)));
                    Double lon        = parseDouble(getCell(r, col.getOrDefault("Longitud", -1)));
                    String schedule   = getCell(r, col.getOrDefault("Horario", -1));
                    LocalDateTime ts  = parseDate(getCell(r, col.getOrDefault("Fecha Actualización", -1)));

                    if (province == null || address == null || lat == null || lon == null) continue;
                    if (municipality == null) municipality = "DESCONOCIDO";
                    if (locality == null) locality = "DESCONOCIDO";
                    if (company == null || company.isBlank()) company = "DESCONOCIDA";

                    // Generar clave única para detectar duplicados
                    String stationKey = (province + "|" + municipality + "|" + locality + "|" + address + "|" + company + "|" + lat + "|" + lon).toUpperCase();

                    if (seenStations.contains(stationKey)) {
                        duplicadas++;
                        continue;
                    }
                    seenStations.add(stationKey);

                    int provId = idProv.computeIfAbsent(province, k -> insertReturning(psProv, k));
                    String finalMunicipality = municipality;
                    int muniId = idMuni.computeIfAbsent(province+"|"+municipality, k -> insertReturning(psMuni, provId, finalMunicipality));
                    String finalLocality = locality;
                    int locId  = idLoc.computeIfAbsent(province+"|"+municipality+"|"+locality, k -> insertReturning(psLoc, muniId, finalLocality));
                    String finalCompany = company;
                    int compId = idComp.computeIfAbsent(company, k -> insertReturning(psComp, finalCompany));

                    psSta.setInt(1, compId);
                    psSta.setInt(2, provId);
                    psSta.setInt(3, muniId);
                    psSta.setInt(4, locId);
                    psSta.setString(5, postal);
                    psSta.setString(6, address);
                    psSta.setString(7, type);
                    psSta.setString(8, margin);
                    psSta.setDouble(9, lat);
                    psSta.setDouble(10, lon);
                    psSta.setTimestamp(11, Timestamp.valueOf(ts != null ? ts : LocalDateTime.now()));
                    psSta.setString(12, schedule);

                    long stationId = insertReturning(psSta);

                    // Cargar precios asociados
                    Map<String,String> prices = new HashMap<>();
                    for (String hdr : fuelHeaders) {
                        Integer idx = col.get(hdr);
                        if (idx != null) {
                            String val = getCell(r, idx);
                            if (val != null && !val.isBlank()) {
                                String fname = hdr.replace("Precio ", "");
                                prices.put(fname, val);
                            }
                        }
                    }

                    for (var e : prices.entrySet()) {
                        Integer fid = idFuel.get(e.getKey());
                        if (fid == null) continue;
                        psPrice.setLong(1, stationId);
                        psPrice.setInt(2, fid);
                        psPrice.setBigDecimal(3, new BigDecimal(e.getValue().replace(",", ".")).abs());
                        psPrice.setTimestamp(4, Timestamp.valueOf(ts != null ? ts : LocalDateTime.now()));
                        psPrice.addBatch();
                    }

                    totalFilas++;
                }

                psPrice.executeBatch();
                conn.commit();

                System.out.printf("Cargadas %d estaciones %s correctamente (duplicadas ignoradas: %d).%n",
                        totalFilas, type, duplicadas);
            }
            System.out.println("OK: " + path);
        }
    }


    // ================================================================
    // METODOS AUXILIARES
    // ================================================================
    static String getCell(Row r, int idx) {
        if (idx < 0) return null;
        Cell c = r.getCell(idx, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL);
        if (c == null) return null;
        if (c.getCellType() == CellType.NUMERIC) {
            if (DateUtil.isCellDateFormatted(c)) {
                return c.getLocalDateTimeCellValue().toString();
            } else {
                return Double.toString(c.getNumericCellValue());
            }
        }
        return c.getStringCellValue().trim();
    }

    static Double parseDouble(String s) {
        if (s == null || s.isBlank()) return null;
        try { return Double.parseDouble(s.replace(",", ".")); }
        catch (Exception e) { return null; }
    }

    static LocalDateTime parseDate(String s) {
        if (s == null || s.isBlank()) return null;
        try { return LocalDateTime.parse(s); }
        catch (Exception e) {
            try { return LocalDateTime.ofInstant(java.time.Instant.parse(s), ZoneId.systemDefault()); }
            catch (Exception ex) { return null; }
        }
    }

    static String normalizeMargin(String m) {
        if (m == null || m.isBlank()) return "N";
        m = m.trim().toUpperCase();
        return (m.equals("D") || m.equals("I")) ? m : "N";
    }

    static int insertReturning(PreparedStatement ps, Object... params) {
        try {
            for (int i = 0; i < params.length; i++) ps.setObject(i + 1, params[i]);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getInt(1);
            }
        } catch (SQLException e) {
            throw new RuntimeException(e);
        }
        throw new RuntimeException("No RETURNING id");
    }
}
