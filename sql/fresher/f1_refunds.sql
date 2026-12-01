-- F1. Lệnh CREATE TABLE refunds (xem đề). Chỉ tạo bảng refunds, không sửa bảng có sẵn.
CREATE TABLE refunds (
    id      BIGINT AUTO_INCREMENT PRIMARY KEY,
    amount BIGINT NOT NULL CHECK ( >0 ) UNIQUE,
    reason VARCHAR(200) NOT NULL UNIQUE,
    status VARCHAR(10) NOT NULL DEFAULT 'PENDING',
    created_at NOT NULL UNIQUE DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (booking_id) REFERENCES bookings (id),
)