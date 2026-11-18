package com.example.whyopen.data;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

import android.database.Cursor;

@Database(
        entities = {TrackedApp.class, Reason.class, UsageSession.class},
        version = 2,
        exportSchema = false)
public abstract class AppDatabase extends RoomDatabase {

    public abstract AppDao appDao();

    private static volatile AppDatabase INSTANCE;

    /** 앱 전체에서 DB 객체는 하나만 (싱글턴) */
    public static AppDatabase getInstance(Context context) {
        if (INSTANCE == null) {
            synchronized (AppDatabase.class) {
                if (INSTANCE == null) {
                    INSTANCE = Room.databaseBuilder(
                                    context.getApplicationContext(),
                                    AppDatabase.class,
                                    "whyopen.db")
                            .addCallback(SEED_DEFAULT_REASONS)
                            .addMigrations(MIGRATION_1_2)   // 기존 기록을 지우지 않고 구조만 바꾼다
                            // 개발 중 테이블 구조를 바꾸면 DB를 지우고 새로 만듦 (출시 전 마이그레이션으로 교체)
                            .fallbackToDestructiveMigration()
                            .build();
                }
            }
        }
        return INSTANCE;
    }

    /** DB가 처음 만들어질 때 기본 이유 5개를 넣는다 */
    private static final Callback SEED_DEFAULT_REASONS = new Callback() {
        @Override
        public void onCreate(@NonNull SupportSQLiteDatabase db) {
            super.onCreate(db);
            String[] defaults = {"연락", "공부·정보", "휴식", "심심해서", "습관적으로"};
            for (int i = 0; i < defaults.length; i++) {
                db.execSQL("INSERT INTO reason (label, sortOrder, isDefault, hidden, color) VALUES (?, ?, 1, 0, ?)",
                        new Object[]{defaults[i], i, ReasonPalette.COLORS[i % ReasonPalette.COLORS.length]});
            }
        }
    };

    /**
     * 버전 1 → 2: 이유 선택지에 숨김(hidden)과 색(color) 칸을 추가한다.
     * 이미 있던 이유는 숨기지 않은 상태로 두고, 지금 순서대로 색을 하나씩 고정해 준다.
     * (지금까지 화면에 보이던 색과 같다)
     */
    static final Migration MIGRATION_1_2 = new Migration(1, 2) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL("ALTER TABLE reason ADD COLUMN hidden INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE reason ADD COLUMN color INTEGER NOT NULL DEFAULT 0");
            Cursor cursor = db.query("SELECT id FROM reason ORDER BY sortOrder");
            try {
                int i = 0;
                while (cursor.moveToNext()) {
                    db.execSQL("UPDATE reason SET color = ? WHERE id = ?",
                            new Object[]{ReasonPalette.COLORS[i % ReasonPalette.COLORS.length], cursor.getLong(0)});
                    i++;
                }
            } finally {
                cursor.close();
            }
        }
    };
}
