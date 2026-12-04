package com.mokui.buplife.agenda;

import java.time.LocalDate;

public final class Event {
    public long id;
    public String title = "";
    public LocalDate date;
    public String start = "";
    public String end = "";
    public String place = "";
    public String note = "";
    public int remindMinutes;
}
