package com.acme.itsupport.data;

import com.acme.itsupport.common.Json;
import com.acme.itsupport.domain.Ticket;
import com.fasterxml.jackson.core.type.TypeReference;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Ticket store backed by a local SQLite file, seeded from JSON on first use. */
public class SqliteTicketStore implements TicketStore {

    private static final String COLUMNS =
            "ticket_id, employee_id, category, summary, priority, status, created_at";

    private final String url;

    public SqliteTicketStore(Path dbFile, Path seedFile) {
        this.url = "jdbc:sqlite:" + dbFile;
        createTableAndSeed(seedFile);
    }

    @Override
    public Optional<Ticket> findById(String ticketId) {
        return query("SELECT " + COLUMNS + " FROM tickets WHERE ticket_id = ?", ticketId.toUpperCase())
                .stream().findFirst();
    }

    @Override
    public List<Ticket> findByEmployee(String employeeId) {
        return query("SELECT " + COLUMNS + " FROM tickets WHERE employee_id = ? ORDER BY created_at DESC",
                employeeId.toUpperCase());
    }

    @Override
    public List<Ticket> findActiveByCategory(String category) {
        return query("SELECT " + COLUMNS + " FROM tickets WHERE category = ? "
                + "AND status IN ('Open', 'In Progress') ORDER BY created_at DESC", category);
    }

    @Override
    public List<Ticket> findAll() {
        return query("SELECT " + COLUMNS + " FROM tickets ORDER BY ticket_id");
    }

    @Override
    public synchronized Ticket save(String employeeId, String category, String summary, String priority) {
        try (Connection c = connect()) {
            String id = "TKT-" + nextTicketNumber(c);
            String now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS).toString();
            Ticket ticket = new Ticket(id, employeeId.toUpperCase(), category, summary, priority, "Open", now);
            insert(c, ticket);
            return ticket;
        } catch (SQLException e) {
            throw new IllegalStateException("Could not save ticket", e);
        }
    }

    private void createTableAndSeed(Path seedFile) {
        try (Connection c = connect(); Statement st = c.createStatement()) {
            st.execute("CREATE TABLE IF NOT EXISTS tickets (ticket_id TEXT PRIMARY KEY, "
                    + "employee_id TEXT NOT NULL, category TEXT NOT NULL, summary TEXT NOT NULL, "
                    + "priority TEXT NOT NULL, status TEXT NOT NULL, created_at TEXT NOT NULL)");
            if (countTickets(st) == 0 && Files.exists(seedFile)) {
                for (Ticket t : Json.MAPPER.readValue(seedFile.toFile(), new TypeReference<List<Ticket>>() { })) {
                    insert(c, t);
                }
            }
        } catch (SQLException | IOException e) {
            throw new IllegalStateException("Cannot initialise ticket database " + url, e);
        }
    }

    private static int countTickets(Statement st) throws SQLException {
        try (ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM tickets")) {
            return rs.getInt(1);
        }
    }

    private static int nextTicketNumber(Connection c) throws SQLException {
        try (Statement st = c.createStatement();
             ResultSet rs = st.executeQuery(
                     "SELECT COALESCE(MAX(CAST(SUBSTR(ticket_id, 5) AS INTEGER)), 1000) + 1 FROM tickets")) {
            return rs.getInt(1);
        }
    }

    private static void insert(Connection c, Ticket t) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("INSERT INTO tickets (" + COLUMNS + ") VALUES (?,?,?,?,?,?,?)")) {
            ps.setString(1, t.ticketId());
            ps.setString(2, t.employeeId());
            ps.setString(3, t.category());
            ps.setString(4, t.summary());
            ps.setString(5, t.priority());
            ps.setString(6, t.status());
            ps.setString(7, t.createdAt());
            ps.executeUpdate();
        }
    }

    private List<Ticket> query(String sql, String... params) {
        try (Connection c = connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                ps.setString(i + 1, params[i]);
            }
            List<Ticket> tickets = new ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    tickets.add(new Ticket(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
                            rs.getString(5), rs.getString(6), rs.getString(7)));
                }
            }
            return tickets;
        } catch (SQLException e) {
            throw new IllegalStateException("Ticket database error", e);
        }
    }

    private Connection connect() throws SQLException {
        return DriverManager.getConnection(url);
    }
}
