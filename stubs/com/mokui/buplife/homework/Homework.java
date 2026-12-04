package com.mokui.buplife.homework;

import java.time.LocalDate;

public final class Homework {
    public static final int TODO = 0;
    public static final int DONE = 1;
    public static final int REVIEWED = 2;
    public long id;
    public String course = "";
    public String title = "";
    public LocalDate due;
    public String dueTime = "";
    public String note = "";
    public String source = "";
    public String ext = "";
    public int status;
    public long updatedAt;
}
