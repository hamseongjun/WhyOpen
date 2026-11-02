package com.example.whyopen.data;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.sqlite.db.SupportSQLiteDatabase;

@Database(
        entities = {TrackedApp.class, Reason.class, UsageSession.class},
        version = 1,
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
                db.execSQL("INSERT INTO reason (label, sortOrder, isDefault) VALUES (?, ?, 1)",
                        new Object[]{defaults[i], i});
            }
        }
    };
}
