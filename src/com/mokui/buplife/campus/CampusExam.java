package com.mokui.buplife.campus;

import java.time.LocalDate;
import java.time.LocalTime;

public final class CampusExam {
    public final String key;
    public final String title;
    public final LocalDate date;
    public final LocalTime start;
    public final LocalTime end;
    public final String location;
    public final String seat;
    public final String timeLabel;

    CampusExam(String key, String title, LocalDate date, LocalTime start, LocalTime end,
               String location, String seat, String timeLabel) {
        this.key = key;
        this.title = title;
        this.date = date;
        this.start = start;
        this.end = end;
        this.location = location;
        this.seat = seat;
        this.timeLabel = timeLabel;
    }
}
