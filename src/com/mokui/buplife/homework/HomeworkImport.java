package com.mokui.buplife.homework;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class HomeworkImport {
    private static final String UCLOUD = "ucloud";

    private HomeworkImport() {
    }

    static int merge(Context context, List<Homework> incoming) {
        try (HomeworkStore store = new HomeworkStore(context)) {
            SQLiteDatabase database = store.getWritableDatabase();
            database.beginTransaction();
            try {
                int inserted = mergeLocked(store, incoming);
                database.setTransactionSuccessful();
                return inserted;
            } finally {
                database.endTransaction();
            }
        }
    }

    private static int mergeLocked(HomeworkStore store, List<Homework> incoming) {
        Map<String, Homework> byId = new HashMap<>();
        Map<List<String>, Homework> byTitleAndCourse = new HashMap<>();
        Set<List<String>> seenTitles = new HashSet<>();
        Set<List<String>> ambiguousTitles = new HashSet<>();
        for (Homework item : incoming) {
            List<String> key = titleAndCourse(item);
            if (!seenTitles.add(key)) {
                ambiguousTitles.add(key);
            }
        }
        for (Homework item : store.all()) {
            if (!UCLOUD.equals(item.source)) {
                continue;
            }
            List<String> key = titleAndCourse(item);
            if (isEmpty(item.ext)) {
                if (byTitleAndCourse.putIfAbsent(key, item) != null) {
                    ambiguousTitles.add(key);
                }
            } else {
                byId.putIfAbsent(item.ext, item);
                ambiguousTitles.add(key);
            }
        }

        int inserted = 0;
        for (Homework remote : incoming) {
            boolean hasId = !isEmpty(remote.ext);
            List<String> title = titleAndCourse(remote);
            Homework legacy = byTitleAndCourse.get(title);
            Homework existing = hasId ? byId.get(remote.ext) : legacy;
            boolean promoted = hasId && existing == null && legacy != null
                    && !ambiguousTitles.contains(title)
                    && (legacy.due == null || remote.due == null || legacy.due.equals(remote.due));
            if (promoted) {
                existing = legacy;
                existing.ext = remote.ext;
                byId.put(remote.ext, existing);
                byTitleAndCourse.remove(title);
            }
            if (existing == null) {
                save(store, remote);
                if (hasId) {
                    byId.put(remote.ext, remote);
                } else {
                    byTitleAndCourse.put(title, remote);
                }
                inserted++;
            } else {
                boolean deadlineChanged = updateDeadline(existing, remote);
                if (promoted || deadlineChanged) {
                    save(store, existing);
                }
            }
        }
        return inserted;
    }

    private static List<String> titleAndCourse(Homework item) {
        return Arrays.asList(item.title, item.course);
    }

    private static boolean updateDeadline(Homework existing, Homework remote) {
        if (remote.due == null) {
            return false;
        }
        boolean changed = !remote.due.equals(existing.due);
        existing.due = remote.due;
        if (!isEmpty(remote.dueTime) && !remote.dueTime.equals(existing.dueTime)) {
            existing.dueTime = remote.dueTime;
            changed = true;
        }
        return changed;
    }

    private static void save(HomeworkStore store, Homework item) {
        long id = store.save(item);
        if (id < 0) {
            throw new IllegalStateException("写入作业失败");
        }
        item.id = id;
    }

    private static boolean isEmpty(String value) {
        return value == null || value.isEmpty();
    }
}
