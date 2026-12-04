package com.mokui.buplife.timetable.model;

import java.util.ArrayList;
import java.util.List;

public final class Course {
    public String name = "";
    public String room = "";
    public String teacher = "";
    public String note = "";
    public int day;
    public int startSection;
    public int endSection;
    public final List<Integer> weeks = new ArrayList<>();
    public final List<Integer> sections = new ArrayList<>();
    public boolean activeIn(int week) {
        return weeks.isEmpty() || weeks.contains(week);
    }
}
