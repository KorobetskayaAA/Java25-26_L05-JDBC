package ru.teamscore.akorobetskaya.booking;

import ru.teamscore.akorobetskaya.booking.entities.BookingCreate;
import ru.teamscore.akorobetskaya.booking.entities.BookingInfo;

import java.sql.*;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

public class BookingDao {
    final Connection connection;

    public BookingDao(Connection connection) {
        this.connection = connection;
    }

    private static String selectQuery = """
                select
                    b.book_ref
                  , b.book_date
                  , t.ticket_no
                  , t.passenger_name
                  , f.flight_id
                  , r.route_no
                  , r.departure_airport
                  , r.arrival_airport
                  , s.fare_conditions
                  , s.price
                from bookings.bookings b
                    join bookings.tickets t on b.book_ref = t.book_ref
                    join bookings.segments s on s.ticket_no = t.ticket_no
                    join bookings.flights f on f.flight_id = s.flight_id
                    join bookings.routes r
                       on r.route_no = f.route_no
                         and r.validity @> f.scheduled_departure
                where b.book_ref = ?
                """;
    public List<BookingInfo> getBookings(String bookRef) {
        try (PreparedStatement statement = connection.prepareStatement(selectQuery)) {
            statement.setString(1, bookRef);
            List<BookingInfo> bookings = new ArrayList<>();
            ResultSet result = statement.executeQuery();
            while (result.next()) {
                bookings.add(new BookingInfo(
                        result.getString("book_ref"),
                        result.getObject("book_date", OffsetDateTime.class),
                        result.getString("ticket_no"),
                        result.getString("flight_id"),
                        result.getString("departure_airport"),
                        result.getString("arrival_airport"),
                        result.getString("passenger_name"),
                        result.getString("fare_conditions"),
                        result.getBigDecimal("price")
                ));
            }
            return bookings;
        } catch (SQLException e) {
            throw new RuntimeException(e);
        }
    }

    public boolean createBooking(BookingCreate booking) throws SQLException {
        // все части брони должны пройти одной транзакцией
        boolean autoCommit = connection.getAutoCommit();
        connection.setAutoCommit(false);
        try {
            // Пробуем добавить бронь - должна вставиться ровно 1 строка
            if (insertBooking(booking) != 1) {
                // не вставилась бронь - откат
                connection.rollback();
                return false;
            }
            // Вставляем билеты из брони
            if (insertTickets(booking) != booking.getTickets().size()) {
                // не все билеты - откат
                connection.rollback();
                return false;
            }
            // все перелеты - одним batch-запросом
            try (Statement statement = connection.createStatement()) {
                for (BookingCreate.Ticket ticket : booking.getTickets()) {
                    statement.addBatch(insertTicketSegmentsQuery(ticket));
                }
                int[] batchResult = statement.executeBatch();
                if (batchResult.length != booking.getTickets().size()) {
                    // не для всех билетов - откат
                    connection.rollback();
                    return false;
                }
                for (int i = 0; i < batchResult.length; i++) {
                    if (batchResult[i] != booking.getTickets().get(i).getSegments().size()) {
                        // не все рейсы - откат
                        connection.rollback();
                        return false;
                    }
                }
            }
            connection.commit();
            return true;
        } catch (SQLException e) {
            // если не удалось выполнить какой-то запрос - откат
            connection.rollback();
            throw e;
        } finally {
            // восстанавливаем режим записи транзакций без побочных эффектов
            connection.setAutoCommit(autoCommit);
        }
    }

    private static String insertBookingQuery = """
                insert into bookings.bookings values
                (? /*book_ref*/, ? /*book_date*/, ? /*total_amount*/)
                """;
    private int insertBooking(BookingCreate booking) throws SQLException {
        try (PreparedStatement insertBookingStatement = connection.prepareStatement(insertBookingQuery)) {
            insertBookingStatement.setString(1, booking.getBookRef());
            insertBookingStatement.setObject(2, OffsetDateTime.parse(booking.getBookDate()));
            insertBookingStatement.setBigDecimal(3, booking.getTotalAmount());
            int bookingInsertedCount = insertBookingStatement.executeUpdate();
            return bookingInsertedCount;
        }
    }

    private int insertTickets(BookingCreate booking) throws SQLException {
        String insertTicketsQuery = getInsertManyQuery(
                "bookings.tickets",
                booking.getTickets(),
                t -> String.format(
                        "('%s'," + //ticket_no
                                "'%s'," + //book_ref
                                "'%s'," + //passenger_id
                                "'%s'," + //passenger_name
                                "%s" + //outbound
                                ")",
                        t.getTicketNo(),
                        booking.getBookRef(),
                        t.getPassengerId(),
                        t.getPassengerName(),
                        t.getOutbound()
                )
        );
        try (PreparedStatement insertTicketsStatement = connection.prepareStatement(insertTicketsQuery)) {
            return insertTicketsStatement.executeUpdate();
        }
    }

    private String insertTicketSegmentsQuery(BookingCreate.Ticket ticket) {
        String query = getInsertManyQuery("bookings.segments",
                ticket.getSegments(),
                f -> String.format(
                        "('%s'," + //ticket_no
                                "'%d'," + //flight_id
                                "'%s'," + //fare_conditions
                                "%s" + //price
                                ")",
                        ticket.getTicketNo(),
                        f.getFlightId(),
                        f.getFareConditions(),
                        f.getPrice().toPlainString()
                )
        );
        return query;
    }

    private static <T> String getInsertManyQuery(String tableName, List<T> values, Function<T, String> mapper) {
        return String.format("insert into %s values %s",
                tableName,
                String.join(",",
                        values.stream()
                                .map(value -> mapper.apply(value)).toList()
                )
        );
    }

    private String deleteBookingQuery = """
            do $$
              declare
              _book_ref bpchar(6) := '%s';
              begin
                delete from bookings.segments s
                where exists (select 1
               		         from bookings.tickets t
               		         where s.ticket_no = t.ticket_no AND t.book_ref = _book_ref);
                delete from bookings.tickets t
                where t.book_ref = _book_ref;
                delete from bookings.bookings b
                where b.book_ref = _book_ref;
            end $$;
            """;
    public void deleteBooking(String bookingRef) {
        try (PreparedStatement deleteBookingStatement =
                     connection.prepareStatement(String.format(deleteBookingQuery, bookingRef))
        ) {
            deleteBookingStatement.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException(e);
        }
    }
}