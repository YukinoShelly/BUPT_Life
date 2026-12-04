package com.mokui.buplife.personal;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

final class SportStore extends SQLiteOpenHelper {
    private static final String TABLE = "workout";

    static final class Record {
        final long id;
        final LocalDate date;
        final String kind;
        final int minutes;
        final String note;

        Record(long id, LocalDate date, String kind, int minutes, String note) {
            this.id = id;
            this.date = date;
            this.kind = kind;
            this.minutes = minutes;
            this.note = note;
        }
    }

    SportStore(Context context) {
        super(context, "life_sport.db", null, 1);
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE " + TABLE + " (_id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "day TEXT NOT NULL,kind TEXT NOT NULL,minutes INTEGER NOT NULL,note TEXT NOT NULL)");
        db.execSQL("CREATE INDEX workout_day ON " + TABLE + "(day)");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        throw new IllegalStateException("Unsupported workout database upgrade");
    }

    List<Record> week(LocalDate start) {
        List<Record> results = new ArrayList<>();
        String[] columns = {"_id", "day", "kind", "minutes", "note"};
        String[] dates = {start.toString(), start.plusWeeks(1).toString()};
        try (Cursor rows = getReadableDatabase().query(TABLE, columns, "day>=? AND day<?", dates,
                null, null, "day DESC,_id DESC")) {
            while (rows.moveToNext()) {
                results.add(new Record(rows.getLong(0), LocalDate.parse(rows.getString(1)),
                        rows.getString(2), rows.getInt(3), rows.getString(4)));
            }
        }
        return results;
    }

    void save(Record record) {
        ContentValues data = new ContentValues();
        data.put("day", record.date.toString());
        data.put("kind", record.kind);
        data.put("minutes", record.minutes);
        data.put("note", record.note);
        SQLiteDatabase db = getWritableDatabase();
        if (record.id <= 0) {
            db.insertOrThrow(TABLE, null, data);
        } else if (db.update(TABLE, data, "_id=?", new String[]{Long.toString(record.id)}) != 1) {
            throw new IllegalStateException("Workout record is missing");
        }
    }

    void delete(long id) {
        getWritableDatabase().delete(TABLE, "_id=?", new String[]{Long.toString(id)});
    }
}
