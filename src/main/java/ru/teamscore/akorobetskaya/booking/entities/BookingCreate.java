package ru.teamscore.akorobetskaya.booking.entities;

import lombok.Data;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Data
@NoArgsConstructor
public class BookingCreate {
    private String bookRef;
    private String bookDate;

    @Getter
    private List<Ticket> tickets = new ArrayList<>();
    public BigDecimal getTotalAmount() {
        return tickets.stream()
                .flatMap(t -> t.segments.stream())
                .map(tf -> tf.price)
                .reduce(BigDecimal.ZERO, (a, sum) -> sum.add(a).setScale(2));
    }

    @Data
    public class Ticket {
        private String ticketNo;
        private String passengerId;
        private String passengerName;
        private String outbound;
        @Getter
        private List<Segment> segments = new ArrayList<>();

        @Data
        public class Segment {
            private int flightId;
            private String fareConditions;
            private BigDecimal price;
        }
    }
}