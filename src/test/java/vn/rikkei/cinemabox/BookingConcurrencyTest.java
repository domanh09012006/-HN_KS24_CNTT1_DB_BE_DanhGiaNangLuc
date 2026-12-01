package vn.rikkei.cinemabox;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import vn.rikkei.cinemabox.showtime.ShowtimeRepository;

@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class BookingConcurrencyTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ShowtimeRepository showtimeRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void databaseTuChanSoGheAm() {
        assertThrows(DataIntegrityViolationException.class,
                () -> jdbcTemplate.update("UPDATE showtimes SET available_seats = -1 WHERE id = 1"));
    }

    @Test
    void huyVeConfirmed_hoanGheVaChongHuyLai() throws Exception {
        // Booking 1 trong data.sql: showtime 1, quantity 2, CONFIRMED
        int beforeSeats = showtimeRepository.findById(1L).orElseThrow().getAvailableSeats();

        mvc.perform(post("/api/bookings/1/cancel"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.paymentRef").value("PAY-SEED-1"));

        assertEquals(beforeSeats + 2, showtimeRepository.findById(1L).orElseThrow().getAvailableSeats());

        // Huy lai lan nua -> 409 INVALID_STATE, khong hoan ghe lan 2
        mvc.perform(post("/api/bookings/1/cancel"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("INVALID_STATE"));

        assertEquals(beforeSeats + 2, showtimeRepository.findById(1L).orElseThrow().getAvailableSeats());

        // Ve khong ton tai -> 404 NOT_FOUND
        mvc.perform(post("/api/bookings/9999/cancel"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));
    }

    @Test
    void huyVeDongThoi_chiMotLanThanhCong() throws Exception {
        // Booking 2 trong data.sql: showtime 3, quantity 1, CONFIRMED
        int beforeSeats = showtimeRepository.findById(3L).orElseThrow().getAvailableSeats();
        List<Integer> statuses = runConcurrently(4, i -> postBooking("/api/bookings/2/cancel", null));

        long okCount = statuses.stream().filter(s -> s == 200).count();
        long conflictCount = statuses.stream().filter(s -> s == 409).count();

        assertEquals(1, okCount);
        assertEquals(3, conflictCount);
        assertEquals(beforeSeats + 1, showtimeRepository.findById(3L).orElseThrow().getAvailableSeats());
    }

    @Test
    void nhieuLuongDatCungMotSuat_khongBanVuotSoGhe() throws Exception {
        // Showtime 7: available_seats = 8, price = 90000
        int initialSeats = showtimeRepository.findById(7L).orElseThrow().getAvailableSeats();
        assertEquals(8, initialSeats);

        int existingConfirmed = confirmedQuantityForShowtime(7L);

        List<Integer> statuses = runConcurrently(15, i -> {
            String body = "{\"customerId\": 2, \"showtimeId\": 7, \"quantity\": 2}";
            return postBooking("/api/bookings", body);
        });

        long created = statuses.stream().filter(s -> s == 201).count();
        long notEnough = statuses.stream().filter(s -> s == 409).count();

        assertEquals(4, created);
        assertEquals(11, notEnough);

        int finalSeats = showtimeRepository.findById(7L).orElseThrow().getAvailableSeats();
        int addedConfirmed = confirmedQuantityForShowtime(7L) - existingConfirmed;

        assertEquals(0, finalSeats);
        assertEquals(8, addedConfirmed);
        assertEquals(initialSeats, finalSeats + addedConfirmed);
        assertAllConfirmedHavePaymentRef(7L);
    }

    @Test
    void nhieuLuongDatHaiSuatKhacNhau_giuDungDuLieuCaHai() throws Exception {
        // Showtime 6 (20 ghe) va Showtime 13 (19 ghe)
        int initial6 = showtimeRepository.findById(6L).orElseThrow().getAvailableSeats();
        int initial13 = showtimeRepository.findById(13L).orElseThrow().getAvailableSeats();
        int existing6 = confirmedQuantityForShowtime(6L);
        int existing13 = confirmedQuantityForShowtime(13L);

        List<Integer> statuses = runConcurrently(24, i -> {
            long showtimeId = (i % 2 == 0) ? 6L : 13L;
            String body = "{\"customerId\": 2, \"showtimeId\": " + showtimeId + ", \"quantity\": 3}";
            return postBooking("/api/bookings", body);
        });

        long created = statuses.stream().filter(s -> s == 201).count();
        long notEnough = statuses.stream().filter(s -> s == 409).count();

        // Moi suat chi dat duoc toi da 6 * 3 = 18 ghe -> tong 12 thanh cong, 12 het ghe
        assertEquals(12, created);
        assertEquals(12, notEnough);

        int final6 = showtimeRepository.findById(6L).orElseThrow().getAvailableSeats();
        int final13 = showtimeRepository.findById(13L).orElseThrow().getAvailableSeats();
        int added6 = confirmedQuantityForShowtime(6L) - existing6;
        int added13 = confirmedQuantityForShowtime(13L) - existing13;

        assertEquals(2, final6);
        assertEquals(1, final13);
        assertEquals(initial6, final6 + added6);
        assertEquals(initial13, final13 + added13);
    }

    @Test
    void datVeDongThoiLanThanhToanThatBai_duLieuVaMaTraVeDung() throws Exception {
        // Showtime 14: available_seats = 40, price = 250000
        int initialSeats = showtimeRepository.findById(14L).orElseThrow().getAvailableSeats();
        int existingConfirmed = confirmedQuantityForShowtime(14L);

        // Dot 1: 8 request hop le (qty=4 -> 1.000.000, 32 ghe) + 8 request thanh toan loi (qty=5 -> 1.250.000)
        // Du tat ca 8 request hop le chay xong van con 8 >= 5 ghe, nen khong request loi thanh toan nao bi 409 nham
        List<Integer> phase1 = runConcurrently(16, i -> {
            int qty = (i % 2 == 0) ? 4 : 5;
            String body = "{\"customerId\": 2, \"showtimeId\": 14, \"quantity\": " + qty + "}";
            return postBooking("/api/bookings", body);
        });

        assertEquals(8, phase1.stream().filter(s -> s == 201).count());
        assertEquals(8, phase1.stream().filter(s -> s == 402).count());
        assertEquals(8, showtimeRepository.findById(14L).orElseThrow().getAvailableSeats());

        // Dot 2: con 8 ghe; gui xen ke 4 request hop le (qty=3) va 4 request loi thanh toan (qty=5)
        List<Integer> phase2 = runConcurrently(8, i -> {
            int qty = (i % 2 == 0) ? 3 : 5;
            String body = "{\"customerId\": 2, \"showtimeId\": 14, \"quantity\": " + qty + "}";
            return postBooking("/api/bookings", body);
        });

        assertTrue(phase2.stream().allMatch(s -> s == 201 || s == 402 || s == 409));

        int finalSeats = showtimeRepository.findById(14L).orElseThrow().getAvailableSeats();
        int addedConfirmed = confirmedQuantityForShowtime(14L) - existingConfirmed;

        assertTrue(finalSeats >= 0);
        assertEquals(initialSeats, finalSeats + addedConfirmed);
        assertAllConfirmedHavePaymentRef(14L);
    }

    private interface TaskWithStatus {
        int run(int index) throws Exception;
    }

    private List<Integer> runConcurrently(int threadCount, TaskWithStatus task) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threadCount);
        CountDownLatch ready = new CountDownLatch(threadCount);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> futures = new ArrayList<>();

        for (int i = 0; i < threadCount; i++) {
            final int index = i;
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                return task.run(index);
            }));
        }

        assertTrue(ready.await(5, TimeUnit.SECONDS));
        start.countDown();

        List<Integer> statuses = new ArrayList<>();
        for (Future<Integer> f : futures) {
            statuses.add(f.get(30, TimeUnit.SECONDS));
        }
        pool.shutdown();
        assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS));
        return statuses;
    }

    private int postBooking(String url, String jsonBody) throws Exception {
        var req = post(url);
        if (jsonBody != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(jsonBody);
        }
        MvcResult result = mvc.perform(req).andReturn();
        return result.getResponse().getStatus();
    }

    private int confirmedQuantityForShowtime(Long showtimeId) {
        Integer sum = jdbcTemplate.queryForObject(
                "SELECT COALESCE(SUM(quantity), 0) FROM bookings WHERE showtime_id = ? AND status = 'CONFIRMED'",
                Integer.class, showtimeId);
        return sum == null ? 0 : sum;
    }

    private void assertAllConfirmedHavePaymentRef(Long showtimeId) {
        Integer missingRef = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM bookings WHERE showtime_id = ? AND status = 'CONFIRMED' AND (payment_ref IS NULL OR TRIM(payment_ref) = '')",
                Integer.class, showtimeId);
        assertNotNull(missingRef);
        assertEquals(0, missingRef);
    }
}
