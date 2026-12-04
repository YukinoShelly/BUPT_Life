package com.mokui.buplife.personal;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;

public final class PersonalRulesCheck {
    private PersonalRulesCheck() { }

    public static void main(String[] args) {
        require(PersonalRules.cents("0.10", false) == 10, "cent conversion");
        require(PersonalRules.cents("125", false) == 12500, "integer conversion");
        require(PersonalRules.cents("0", true) == 0, "clear budget");
        rejects(() -> PersonalRules.cents("0.001", false));
        rejects(() -> PersonalRules.cents("0", false));
        require(PersonalRules.amount(-1005).equals("-10.05"), "over-budget remainder");
        LocalDate today = LocalDate.parse("2026-12-04");
        require(PersonalRules.averageDaily(1001, YearMonth.parse("2026-12"), today) == 250,
                "current-month elapsed days");
        require(PersonalRules.averageDaily(25000, YearMonth.parse("2026-11"), today) == 833,
                "completed-month average");
        require(PersonalRules.averageDaily(123, YearMonth.parse("2027-01"), today) == 0,
                "future month");
        System.out.println("PASS monthly budget cents and average daily spending");

        require(PersonalRules.occurrence(YearMonth.parse("2026-02"), 31)
                .equals(LocalDate.parse("2026-02-28")), "non-leap February clamp");
        require(PersonalRules.occurrence(YearMonth.parse("2028-02"), 31)
                .equals(LocalDate.parse("2028-02-29")), "leap February clamp");
        require(PersonalRules.occurrence(YearMonth.parse("2026-05"), 31)
                .equals(LocalDate.parse("2026-05-31")), "unclamped May");
        rejects(() -> PersonalRules.wholeNumber("32", 1, 31, "Day"));
        LocalDate later = today.plusDays(2);
        LocalDate earlier = today.minusDays(2);
        require(PersonalRules.expenseChange(later, today, false, null, false)
                == PersonalRules.RecurrenceChange.RESCHEDULE, "new occurrence");
        require(PersonalRules.expenseChange(later, today, true, null, false)
                == PersonalRules.RecurrenceChange.KEEP, "refresh keeps an existing link or manual deletion");
        require(PersonalRules.expenseChange(later, today, true, earlier, true)
                == PersonalRules.RecurrenceChange.KEEP, "editing preserves past agenda history");
        require(PersonalRules.expenseChange(earlier, today, true, later, true)
                == PersonalRules.RecurrenceChange.REMOVE, "editing removes a now-past future reminder");
        require(PersonalRules.expenseChange(later, today, true, later, true)
                == PersonalRules.RecurrenceChange.RESCHEDULE, "explicit editing reschedules future reminder");
        System.out.println("PASS fixed-expense calendar recurrence");

        require(PersonalRules.weekStart(today).equals(LocalDate.parse("2026-11-30")),
                "Monday start across month boundary");
        require(PersonalRules.weekStart(LocalDate.parse("2026-12-06"))
                .equals(LocalDate.parse("2026-11-30")), "Sunday membership");
        require(PersonalRules.weekStart(LocalDate.parse("2026-12-07"))
                .equals(LocalDate.parse("2026-12-07")), "next-week start");
        require(PersonalRules.workoutEnd(LocalTime.parse("18:45"), 45).equals(LocalTime.parse("19:30")),
                "workout duration");
        rejects(() -> PersonalRules.workoutEnd(LocalTime.parse("23:45"), 30));
        rejects(() -> PersonalRules.wholeNumber("0", 1, 1440, "Duration"));
        System.out.println("PASS weekly exercise boundaries and workout event times");
    }

    private static void require(boolean success, String name) {
        if (!success) throw new AssertionError(name);
    }

    private static void rejects(Runnable work) {
        try {
            work.run();
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("Expected invalid input to be rejected");
    }
}
