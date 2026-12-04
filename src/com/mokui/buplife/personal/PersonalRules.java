package com.mokui.buplife.personal;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.Locale;

final class PersonalRules {
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT);

    enum RecurrenceChange { KEEP, REMOVE, RESCHEDULE }

    private PersonalRules() { }

    static long cents(String amount, boolean allowZero) {
        String clean = amount.trim();
        if (!clean.matches("[0-9]{1,10}(\\.[0-9]{1,2})?")) {
            throw new IllegalArgumentException("金额需为最多两位小数的数字");
        }
        long value = new BigDecimal(clean).movePointRight(2).longValueExact();
        if (!allowZero && value == 0) {
            throw new IllegalArgumentException("金额需大于零");
        }
        return value;
    }

    static String amount(long cents) {
        return BigDecimal.valueOf(cents, 2).toPlainString();
    }

    static int wholeNumber(String input, int min, int max, String label) {
        try {
            int value = Integer.parseInt(input.trim());
            if (value >= min && value <= max) return value;
        } catch (NumberFormatException ignored) { }
        throw new IllegalArgumentException(label + "需为 " + min + "–" + max + " 之间的整数");
    }

    static LocalDate occurrence(YearMonth month, int day) {
        return month.atDay(Math.min(day, month.lengthOfMonth()));
    }

    static RecurrenceChange expenseChange(LocalDate due, LocalDate today, boolean linked,
                                          LocalDate previous, boolean editing) {
        if ((linked && !editing) || (previous != null && previous.isBefore(today))) {
            return RecurrenceChange.KEEP;
        }
        if (due.isBefore(today)) {
            return previous == null ? RecurrenceChange.KEEP : RecurrenceChange.REMOVE;
        }
        return RecurrenceChange.RESCHEDULE;
    }

    static LocalDate weekStart(LocalDate date) {
        return date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    static long averageDaily(long bookedCents, YearMonth month, LocalDate today) {
        if (bookedCents == 0 || month.isAfter(YearMonth.from(today))) return 0;
        int days = month.equals(YearMonth.from(today)) ? today.getDayOfMonth() : month.lengthOfMonth();
        return bookedCents / days + ((bookedCents % days) * 2 >= days ? 1 : 0);
    }

    static String time(LocalTime value) {
        return value.format(CLOCK);
    }

    static LocalTime workoutEnd(LocalTime start, int minutes) {
        LocalTime end = start.plusMinutes(minutes);
        if (!end.isAfter(start)) {
            throw new IllegalArgumentException("训练计划需在当天结束");
        }
        return end;
    }
}
