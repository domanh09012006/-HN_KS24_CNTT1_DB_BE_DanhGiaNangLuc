-- I3. Vé đã xác nhận của các suất ngày 05/12/2026 (xem đề). Viết MỘT câu SELECT bên dưới, kết thúc bằng dấu ;
SELECT b.booking_id, c.full_name, m.title, s.start_time, b.quantity
from bookings b
join customers c on c.id = b.customer_id
join showtimes s on s.id = b.showtime_id
join movies m on m.id = b.movie_id
where b.status = 'CONFIRMED'
  and s.start_time >= '2026-05-12 00:00:00' and s.start_time <= '2026-06-12 00:00:00'
order by s.start_time ASC, b.id ASC