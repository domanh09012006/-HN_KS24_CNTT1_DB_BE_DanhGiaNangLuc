-- I1. Phim dành cho khán giả từ 16 tuổi (xem đề). Viết MỘT câu SELECT bên dưới, kết thúc bằng dấu ;
select title,  age_rating, duration_min
from movies s
where s.age_rating = 'T16'
   or s.age_rating = 'T18'
order by age_rating DESC, title ASC;