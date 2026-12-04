package com.mokui.buplife.timetable.model;

import java.util.ArrayList;
import java.util.List;

public final class Timetable {
    public String school = "";
    public String student = "";
    public String className = "";
    public String major = "";
    public String college = "";
    public String sourceName = "";
    public String term = "";
    public String startDate = "";
    public int weekCount;
    public final List<Course> courses = new ArrayList<>();
    public final List<Section> sections = new ArrayList<>();
    public Section section(int number) {
        for (Section section : sections) {
            if (section.num == number) {
                return section;
            }
        }
        return null;
    }
}
