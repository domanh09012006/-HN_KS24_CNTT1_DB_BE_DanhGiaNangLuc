# Bài làm CinemaBox – Database + Backend

Họ tên: Đỗ Đức Mạnh
Mã sinh viên: PTIT-HN-214
Lớp: HN-K24-CNTT2

## Pha 1 (không dùng AI)

Tự đánh dấu phần đã xong trước mốc 1 (chỉ để GV tham khảo, không thay cho kết quả chấm):

- [x] I1  - [ ] I2  - [ ] I3  - [ ] Endpoint GET /api/movies/{id}/showtimes
- [ ] F1  - [ ] F2  - [ ] F3  - [ ] API khách hàng (tạo, xem, danh sách, validate, lỗi)

Ghi chú (nếu có): Trước mốc 1 đã hoàn thành I1 và làm sơ bộ I2, I3, F1, `ShowtimeService`. Sang Pha 2 (có dùng AI) đã rà soát, sửa lỗi I2, I3, F1, hoàn thiện 4.1.4 (`GET /api/movies/{id}/showtimes`), hoàn thành F2, F3, API khách hàng (4.2.4), API đặt vé đồng thời (4.3.1–4.3.3) và phần nâng cao (4.3.4).

## Pha 2 (được dùng AI)

### Cách bạn chống bán vượt số ghế khi nhiều người đặt cùng lúc

Chọn cơ chế khóa bi quan (`@Lock(LockModeType.PESSIMISTIC_WRITE)` với câu truy vấn `SELECT s FROM Showtime s WHERE s.id = :id` sinh `FOR UPDATE`) kết hợp `@Transactional` trong `BookingService.create`. Cách này buộc các request đặt vào cùng một suất chiếu phải đọc và trừ `available_seats` tuần tự nên không thể đọc cùng giá trị ghế cũ để bán vượt, đồng thời nếu giao dịch trước bị lỗi thanh toán thì giao dịch sau mới đọc dữ liệu sau khi rollback nên không bị `409 NOT_ENOUGH_SEATS` nhầm; các suất chiếu khác nhau vẫn xử lý độc lập. Ngoài ra đã thêm ràng buộc `CHECK (available_seats >= 0)` trong `schema.sql` làm lớp bảo vệ ở mức CSDL. Đã kiểm chứng bằng các test đa luồng trong `BookingConcurrencyTest` (`nhieuLuongDatCungMotSuat_khongBanVuotSoGhe`, `nhieuLuongDatHaiSuatKhacNhau_giuDungDuLieuCaHai`, `datVeDongThoiLanThanhToanThatBai_duLieuVaMaTraVeDung`) và gọi HTTP đồng thời trên ứng dụng chạy từ `cinemabox.jar`.

### Cách bạn hoàn tác khi thanh toán lỗi

Toàn bộ luồng `BookingService.create` chạy trong một `@Transactional`. Hệ thống kiểm tra đủ ghế, trừ `available_seats` và gọi `showtimeRepository.saveAndFlush(showtime)` trước khi gọi `paymentGateway.charge(customerId, totalAmount)`. Khi cổng thanh toán từ chối và ném `PaymentFailedException` (một `RuntimeException`), Spring Transaction Manager tự động rollback toàn bộ giao dịch CSDL, khôi phục `available_seats` về đúng giá trị ban đầu và không có bản ghi `Booking` nào được lưu; `GlobalExceptionHandler` bắt ngoại lệ này và trả về HTTP `402 PAYMENT_FAILED` đúng định dạng `ApiError`.

### Test bạn đã viết (tên lớp, tên test, mỗi test kiểm tra điều gì)

- `MovieShowtimesApiTest`:
  - `phimCoSuatChieu_traVe200VaSapXepTangDan`: kiểm tra `GET /api/movies/1/showtimes` trả `200`, đúng 5 trường DTO, định dạng `startTime` và sắp xếp `startTime` tăng dần.
  - `phimChuaCoSuatChieu_traVe200MangRong`: kiểm tra phim có tồn tại nhưng chưa có suất trả `200` với `[]`.
  - `phimKhongTonTai_traVe404`: kiểm tra phim không tồn tại trả `404 NOT_FOUND`.
- `CustomerApiTest`:
  - `danhSachMacDinhVaLocVaPhanTrang`: kiểm tra `GET /api/customers` mặc định `page=0, size=6`, trang cuối, trang vượt quá vẫn trả `200` với `content` rỗng và `totalElements` đúng, và lọc theo `memberLevel=GOLD`.
  - `taoKhachHopLeVaXemChiTiet`: kiểm tra `POST /api/customers` trả `201`, mặc định `memberLevel=STANDARD`, đọc lại qua `GET /api/customers/{id}`.
  - `xemChiTietKhongTonTaiTra404`: kiểm tra `GET /api/customers/9999` trả `404 NOT_FOUND`.
  - `taoKhachTrungEmailTra409`: kiểm tra trùng email trả `409 CONFLICT`.
  - `taoKhachSaiValidationTra400VaDetails`: kiểm tra lỗi `fullName`, `email`, `phone` sai đầu số, `memberLevel` lạ trả `400 VALIDATION_FAILED` kèm `details` đúng tên trường.
  - `loiDauVaoKhacTra400KhongTra500`: kiểm tra JSON hỏng, `page` âm, `size` ngoài `[1..25]`, tham số sai kiểu, `memberLevel` lạ khi lọc đều trả `400 BAD_REQUEST`.
- `BookingApiTest`:
  - `datVeHopLeStandard_truGheVaLuuConfirmed`: kiểm tra đặt vé khách `STANDARD` trả `201`, tính đúng tiền, trạng thái `CONFIRMED`, có `paymentRef`, trừ `available_seats` trong DB.
  - `datVeKhachGold_duocGiam5PhanTram`: kiểm tra khách `GOLD` được giảm 5% làm tròn xuống tới đồng.
  - `thanhToanThatBai_tra402VaHoanTacToanBoDb`: kiểm tra khi `totalAmount > 1.000.000`, `FakePaymentGateway` từ chối trả `402 PAYMENT_FAILED` và CSDL hoàn tác toàn bộ (`available_seats` và số lượng booking giữ nguyên).
  - `khongDuGhe_tra409NotEnoughSeatsVaKhongDoiDb`: kiểm tra suất hết ghế trả `409 NOT_ENOUGH_SEATS` và không thay đổi DB.
  - `datDungBangSoGheConLai_thanhCongVaLanSauBiTuChoi`: kiểm tra đặt vừa khít số ghế còn lại thành công đến `0`, lần sau đặt thêm bị `409 NOT_ENOUGH_SEATS`.
  - `saiValidationQuantityVaThieuTruong_tra400ValidationFailed`: kiểm tra `quantity` ngoài `[1..5]` và thiếu trường bắt buộc trả `400 VALIDATION_FAILED`.
  - `khachHangHoacSuatChieuKhongTonTai_tra404`: kiểm tra `customerId` hoặc `showtimeId` không tồn tại trả `404 NOT_FOUND`.
- `BookingConcurrencyTest`:
  - `databaseTuChanSoGheAm`: kiểm tra trực tiếp ràng buộc `CHECK (available_seats >= 0)` trong `schema.sql` chặn cập nhật số ghế âm.
  - `huyVeConfirmed_hoanGheVaChongHuyLai`: kiểm tra `POST /api/bookings/{id}/cancel` trả `200`, chuyển `CANCELLED`, hoàn ghế, hủy lần 2 trả `409 INVALID_STATE`, ID không tồn tại trả `404`.
  - `huyVeDongThoi_chiMotLanThanhCong`: kiểm tra 4 luồng hủy cùng một vé thì chỉ 1 lần `200`, 3 lần `409 INVALID_STATE` và chỉ hoàn ghế 1 lần.
  - `nhieuLuongDatCungMotSuat_khongBanVuotSoGhe`: kiểm tra 15 luồng đặt cùng suất 8 ghế (`quantity=2`) cho đúng 4 lần `201`, 11 lần `409`, `available_seats = 0`, mọi vé `CONFIRMED` đều có `paymentRef`.
  - `nhieuLuongDatHaiSuatKhacNhau_giuDungDuLieuCaHai`: kiểm tra 24 luồng đặt đồng thời vào 2 suất chiếu khác nhau, không suất nào bán vượt ghế và tổng ghế còn lại + vé `CONFIRMED` khớp ban đầu.
  - `datVeDongThoiLanThanhToanThatBai_duLieuVaMaTraVeDung`: kiểm tra đặt đồng thời xen kẽ request hợp lệ (`qty=4`) và request bị cổng thanh toán từ chối (`qty=5`), xác nhận đúng `201`/`402`/`409`, không từ chối nhầm khi còn ghế và giữ đúng bất biến số ghế trong DB.

### Nhật ký dùng AI

| # | Bạn hỏi AI điều gì | AI gợi ý gì | Bạn giữ / sửa / bỏ, vì sao |
|---|---|---|---|
| 1 | Rà soát các file SQL và Java đã làm dở ở phần 4.1 và hoàn thiện phần 4.2 theo đề | Giữ nguyên `i1`, chỉ ra lỗi sai tên bảng/cột/khoảng ngày ở `i2`, `i3`, `f1`, sửa lỗi biên dịch ở `ShowtimeService` và tạo `ShowtimeResponse` 5 trường thay vì 6 trường | **Giữ** việc sửa đúng phần lỗi và tạo `ShowtimeResponse` 5 trường; **bỏ** trường `movieTitle` dự kiến ban đầu trong `ShowtimeService` vì API 4.1.4 quy định đúng 5 trường. Đã kiểm chứng cả 6 file SQL trên H2 chế độ MySQL và test endpoint thực tế |
| 2 | Chọn cách xử lý đồng thời và hoàn tác cho `POST /api/bookings` trên Spring Boot + JPA + H2 | Đưa ra 2 hướng: (A) trừ ghế commit trước rồi hoàn ghế bằng transaction bù trừ nếu thanh toán lỗi; (B) giữ `@Transactional` với `PESSIMISTIC_WRITE` (`SELECT ... FOR UPDATE`) trên `Showtime` và để Spring rollback khi `PaymentFailedException` xảy ra | **Giữ** hướng (B), **bỏ** hướng (A) vì nếu commit trừ ghế trước trong lúc chờ `FakePaymentGateway` (80ms) thì request hợp lệ đến sau có thể bị `409 NOT_ENOUGH_SEATS` nhầm dù giao dịch trước thanh toán lỗi. Đã kiểm chứng bằng `BookingConcurrencyTest.datVeDongThoiLanThanhToanThatBai_duLieuVaMaTraVeDung` (8/8 request hợp lệ trả `201`, 8/8 request lỗi thanh toán trả `402`, 0 request bị `409` nhầm) |
| 3 | Cách validate `memberLevel` ở `POST /api/customers` và tính giảm giá 5% khách `GOLD` | Dùng `String` kèm `@Pattern(regexp = "^(STANDARD|GOLD)$")` thay vì `enum`, và dùng phép tính số nguyên `(baseAmount * 95L) / 100L` | **Giữ** cả hai vì dùng `String` + `@Pattern` giúp lỗi body trả đúng `400 VALIDATION_FAILED` kèm `details` trường `memberLevel`, còn chia nguyên `/ 100L` tránh sai số dấu phẩy động và luôn làm tròn xuống tới đồng. Đã kiểm chứng bằng `CustomerApiTest` và `BookingApiTest` |
| 4 | Hoàn thiện phần nâng cao 4.3.4 (`cancel`, `CHECK` trong `schema.sql`, test đồng thời) | Khóa bi quan `Booking` trước khi kiểm tra `CONFIRMED` để tránh hủy đúp hoàn ghế 2 lần, và thêm `CHECK (available_seats >= 0)` trong `schema.sql` | **Giữ** và bổ sung `BookingConcurrencyTest` kiểm chứng cả trường hợp hủy đồng thời (`huyVeDongThoi_chiMotLanThanhCong`) lẫn ràng buộc DB (`databaseTuChanSoGheAm`) |
