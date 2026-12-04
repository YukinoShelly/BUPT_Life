package com.mokui.buplife.campus;

public final class PersonalSyncCheck {
    public static void main(String[] args) {
        long minute = 60_000;
        long now = 2000 * minute;
        require(CampusTimetableSync.due(now, 0, 0));
        require(!CampusTimetableSync.due(now, now - 719 * minute, 0));
        require(CampusTimetableSync.due(now, now - 720 * minute, 0));
        require(!CampusTimetableSync.due(now, 0, now - 29 * minute));
        require(CampusTimetableSync.due(now, 0, now - 30 * minute));
        require(CampusTimetableSync.due(now, now + minute, now + minute));
        require(CampusTimetableSync.shouldAutoRead(true, false, now, 0, 0));
        require(!CampusTimetableSync.shouldAutoRead(false, false, now, 0, 0));
        require(!CampusTimetableSync.shouldAutoRead(true, true, now, 0, 0));
        require(!CampusTimetableSync.shouldAutoRead(true, false, now, now - 719 * minute, 0));
        require(CampusTimetableSync.shouldAutoRead(true, false, now, now - 720 * minute, 0));
        require(!CampusTimetableSync.shouldAutoRead(true, false, now, 0, now - 29 * minute));
        require(CampusTimetableSync.shouldAutoRead(true, false, now, 0, now - 30 * minute));
        require(CampusTimetableSync.canApply(0, false));
        require(CampusTimetableSync.canApply(0, true));
        require(CampusTimetableSync.canApply(1, false));
        require(!CampusTimetableSync.canApply(1, true));
        System.out.println("Personal timetable first sync, retry timing and incomplete-result checks passed");
    }

    private static void require(boolean condition) {
        if (!condition) {
            throw new AssertionError("Unexpected personal timetable refresh timing");
        }
    }
}
