package vn.rikkei.cinemabox.showtime;

import vn.rikkei.cinemabox.common.ResourceNotFoundException;

public class ShowtimeService {
    private final ShowtimeRepository showtimeRepository;

    public ShowtimeService(ShowtimeRepository showtimeRepository) {
        this.showtimeRepository = showtimeRepository;
    }
    public ShowtimeResponse getById(Long id){
        Showtime showtime =showtimeRepository.findById(id).orElse(null);
        if (showtime == null) {
            throw new ResourceNotFoundException("Không tìm thấy suất chiếu id=" + id);
        }
        String movieTitle = showtime.getMovie().getTitle();
        String roomName = showtime.getRoom().getName();
        return new ShowtimeResponse(
                showtime.getId(),
                movieTitle,
                roomName,
                showtime.getStartTime(),
                showtime.getPrice(),
                showtime.getAvailableSeats()
        );
    }
}
