package vn.rikkei.cinemabox;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import vn.rikkei.cinemabox.booking.BookingRepository;
import vn.rikkei.cinemabox.showtime.ShowtimeRepository;

@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class BookingApiTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ShowtimeRepository showtimeRepository;

    @Autowired
    private BookingRepository bookingRepository;

    @Test
    void datVeHopLeStandard_truGheVaLuuConfirmed() throws Exception {
        int beforeSeats = showtimeRepository.findById(9L).orElseThrow().getAvailableSeats();
        long beforeCount = bookingRepository.count();

        String body = """
                { "customerId": 2, "showtimeId": 9, "quantity": 2 }
                """;
        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.customerId").value(2))
                .andExpect(jsonPath("$.showtimeId").value(9))
                .andExpect(jsonPath("$.quantity").value(2))
                .andExpect(jsonPath("$.totalAmount").value(160000))
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.paymentRef").value(startsWith("PAY-")))
                .andExpect(jsonPath("$.createdAt").exists());

        int afterSeats = showtimeRepository.findById(9L).orElseThrow().getAvailableSeats();
        assertEquals(beforeSeats - 2, afterSeats);
        assertEquals(beforeCount + 1, bookingRepository.count());
    }

    @Test
    void datVeKhachGold_duocGiam5PhanTram() throws Exception {
        // Customer 1 la GOLD; showtime 3 co price = 75000 -> 75000 * 1 * 95 / 100 = 71250
        int beforeSeats = showtimeRepository.findById(3L).orElseThrow().getAvailableSeats();

        String body = """
                { "customerId": 1, "showtimeId": 3, "quantity": 1 }
                """;
        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.totalAmount").value(71250))
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.paymentRef").value(startsWith("PAY-")));

        assertEquals(beforeSeats - 1, showtimeRepository.findById(3L).orElseThrow().getAvailableSeats());
    }

    @Test
    void thanhToanThatBai_tra402VaHoanTacToanBoDb() throws Exception {
        // Showtime 14 co price = 250000; quantity = 5 -> totalAmount = 1250000 > 1000000 -> FakePaymentGateway tu choi
        int beforeSeats = showtimeRepository.findById(14L).orElseThrow().getAvailableSeats();
        long beforeCount = bookingRepository.count();

        String body = """
                { "customerId": 2, "showtimeId": 14, "quantity": 5 }
                """;
        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isPaymentRequired())
                .andExpect(jsonPath("$.status").value(402))
                .andExpect(jsonPath("$.error").value("PAYMENT_FAILED"));

        int afterSeats = showtimeRepository.findById(14L).orElseThrow().getAvailableSeats();
        assertEquals(beforeSeats, afterSeats);
        assertEquals(beforeCount, bookingRepository.count());
    }

    @Test
    void khongDuGhe_tra409NotEnoughSeatsVaKhongDoiDb() throws Exception {
        // Showtime 10 co available_seats = 0 trong data.sql
        long beforeCount = bookingRepository.count();

        String body = """
                { "customerId": 2, "showtimeId": 10, "quantity": 1 }
                """;
        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("NOT_ENOUGH_SEATS"));

        assertEquals(0, showtimeRepository.findById(10L).orElseThrow().getAvailableSeats());
        assertEquals(beforeCount, bookingRepository.count());
    }

    @Test
    void datDungBangSoGheConLai_thanhCongVaLanSauBiTuChoi() throws Exception {
        // Showtime 7 co 8 ghe trong data.sql: dat 5 ghe, roi 3 ghe -> con 0, lan sau dat 1 ghe bi 409
        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "customerId": 2, "showtimeId": 7, "quantity": 5 }
                                """))
                .andExpect(status().isCreated());

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "customerId": 4, "showtimeId": 7, "quantity": 3 }
                                """))
                .andExpect(status().isCreated());

        assertEquals(0, showtimeRepository.findById(7L).orElseThrow().getAvailableSeats());

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "customerId": 5, "showtimeId": 7, "quantity": 1 }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("NOT_ENOUGH_SEATS"));
    }

    @Test
    void saiValidationQuantityVaThieuTruong_tra400ValidationFailed() throws Exception {
        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "customerId": 2, "showtimeId": 9, "quantity": 6 }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details[*].field", containsInAnyOrder("quantity")));

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "quantity": 0 }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details[*].field",
                        containsInAnyOrder("customerId", "showtimeId", "quantity")));
    }

    @Test
    void khachHangHoacSuatChieuKhongTonTai_tra404() throws Exception {
        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "customerId": 9999, "showtimeId": 9, "quantity": 1 }
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "customerId": 2, "showtimeId": 9999, "quantity": 1 }
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));
    }
}
