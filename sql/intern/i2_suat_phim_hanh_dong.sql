-- I2. Suất chiếu phim hành động từ 04/12 đến 06/12 (xem đề). Viết MỘT câu SELECT bên dưới, kết thúc bằng dấu ;
select title, room_name, start_time
from showtime s
    join movies m on m.id = s.movie_id
    join rooms r on r.id = s.room_id
where s.start_time >= '2026-12-04 00:00:00' and s.start_time <= '2026-12-07 00:00:00'
order by s.start_time ASC, s.room_name DESC
